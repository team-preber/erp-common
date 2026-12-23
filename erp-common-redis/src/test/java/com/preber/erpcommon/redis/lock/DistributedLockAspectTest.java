package com.preber.erpcommon.redis.lock;

import java.io.IOException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringJUnitConfig(DistributedLockAspectTest.TestConfig.class)
class DistributedLockAspectTest {

    @Autowired
    private LockedService service;

    @MockitoBean
    private RedissonClient redissonClient;

    @MockitoBean
    private RLock lock;

    @MockitoBean
    private PlatformTransactionManager transactionManager;

    @BeforeEach
    void setUp() throws InterruptedException {
        when(redissonClient.getLock(anyString())).thenReturn(lock);
        when(lock.tryLock(anyLong(), any())).thenReturn(true);
        when(transactionManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
    }

    @Test
    @DisplayName("파라미터로 만든 키로 락을 얻은 뒤 트랜잭션을 시작하고, 커밋한 뒤 락을 푼다")
    void commitsInsideLock() throws InterruptedException {
        assertThat(service.change(new Command(7L))).isEqualTo("changed");

        verify(redissonClient).getLock("erp-test:lock:resource:7");
        InOrder order = inOrder(lock, transactionManager);
        order.verify(lock).tryLock(500, TimeUnit.MILLISECONDS);
        order.verify(transactionManager).getTransaction(any());
        order.verify(transactionManager).commit(any());
        order.verify(lock).unlock();
    }

    @Test
    @DisplayName("JDK 프록시에서도 구현 메서드의 파라미터 이름으로 락 키를 만든다")
    void resolvesKeyWithImplementationParameterNames() {
        AspectJProxyFactory factory = new AspectJProxyFactory(new InterfaceLockedService());
        factory.setInterfaces(LockedOperation.class);
        factory.addAspect(new DistributedLockAspect(new DistributedLockExecutor(redissonClient)));
        LockedOperation operation = factory.getProxy();

        assertThat(AopUtils.isJdkDynamicProxy(operation)).isTrue();
        assertThat(operation.change(new Command(7L))).isEqualTo("changed");
        verify(redissonClient).getLock("erp-test:lock:resource:7");
    }

    @Test
    @DisplayName("대기 시간 안에 락을 얻지 못하면 메서드를 실행하지 않고 LockTimeoutException을 던진다")
    void doesNotInvokeWithoutLock() throws InterruptedException {
        when(lock.tryLock(anyLong(), any())).thenReturn(false);

        assertThatThrownBy(() -> service.change(new Command(7L))).isInstanceOf(LockTimeoutException.class);
        verify(transactionManager, never()).getTransaction(any());
    }

    @Test
    @DisplayName("메서드가 던진 검사 예외를 감싸지 않고 그대로 던지고 락을 푼다")
    void keepsCheckedException() {
        assertThatThrownBy(() -> service.fail(7L)).isExactlyInstanceOf(IOException.class).hasMessage("실패");
        verify(lock).unlock();
    }

    @Test
    @DisplayName("이미 열린 트랜잭션 안에서 호출하면 락을 잡지 않고 거절한다")
    void rejectsActiveTransaction() throws InterruptedException {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThatThrownBy(() -> service.change(new Command(7L))).isInstanceOf(IllegalStateException.class);
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
        verify(lock, never()).tryLock(anyLong(), any());
    }

    record Command(Long id) {
    }

    interface LockedOperation {

        String change(Command request);
    }

    static class InterfaceLockedService implements LockedOperation {

        @Override
        @DistributedLock(key = "'erp-test:lock:resource:' + #command.id()")
        public String change(Command command) {
            return "changed";
        }
    }

    static class LockedService {

        @DistributedLock(key = "'erp-test:lock:resource:' + #command.id()", waitTime = 500,
                timeUnit = TimeUnit.MILLISECONDS)
        @Transactional
        public String change(Command command) {
            return "changed";
        }

        @DistributedLock(key = "'erp-test:lock:resource:' + #id")
        public void fail(Long id) throws IOException {
            throw new IOException("실패");
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAspectJAutoProxy(proxyTargetClass = true)
    @EnableTransactionManagement(proxyTargetClass = true)
    static class TestConfig {

        @Bean
        DistributedLockAspect distributedLockAspect(RedissonClient redissonClient) {
            return new DistributedLockAspect(new DistributedLockExecutor(redissonClient));
        }

        @Bean
        LockedService lockedService() {
            return new LockedService();
        }
    }
}
