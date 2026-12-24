package com.preber.erpcommon.redis.lock;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class DistributedLockExecutorTest {

    private static final String KEY = "erp-inventory:lock:stock:1:2";
    private static final String METHOD = "StockService.adjust";
    private static final Duration WAIT = Duration.ofSeconds(3);
    private final RedissonClient client = mock(RedissonClient.class);
    private final RLock lock = mock(RLock.class);
    private final DistributedLockExecutor executor = new DistributedLockExecutor(client, LockMetrics.NOOP);

    @BeforeEach
    void setUp() {
        when(client.getLock(KEY)).thenReturn(lock);
    }

    @Test
    @DisplayName("Watchdog 락을 획득하고 작업 완료 후 해제한다")
    void releasesAfterSuccess() throws InterruptedException {
        when(lock.tryLock(3000, TimeUnit.MILLISECONDS)).thenReturn(true);
        assertThat(executor.execute(METHOD, KEY, WAIT, () -> {
            verify(lock, never()).unlock();
            return "ok";
        })).isEqualTo("ok");
        verify(lock).unlock();
    }

    @Test
    @DisplayName("대기 시간 안에 락을 얻지 못하면 LockTimeoutException을 던지고 업무를 실행하거나 락을 해제하지 않는다")
    void doesNotRunWithoutLock() throws InterruptedException {
        when(lock.tryLock(3000, TimeUnit.MILLISECONDS)).thenReturn(false);
        Supplier<?> action = mock(Supplier.class);
        assertThatThrownBy(() -> executor.execute(METHOD, KEY, WAIT, action))
                .isExactlyInstanceOf(LockTimeoutException.class);
        verifyNoInteractions(action);
        verify(lock, never()).unlock();
    }

    @Test
    @DisplayName("인터럽트 상태를 복원하고 업무 실행을 막는다")
    void preservesInterrupt() throws InterruptedException {
        when(lock.tryLock(3000, TimeUnit.MILLISECONDS)).thenThrow(new InterruptedException());
        Supplier<?> action = mock(Supplier.class);
        try {
            assertThatThrownBy(() -> executor.execute(METHOD, KEY, WAIT, action))
                    .isExactlyInstanceOf(LockAcquisitionException.class);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
            verifyNoInteractions(action);
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    @DisplayName("업무 실패 후에도 락을 해제하고 원래 예외를 유지한다")
    void releasesAfterFailure() throws InterruptedException {
        when(lock.tryLock(3000, TimeUnit.MILLISECONDS)).thenReturn(true);
        IllegalStateException failure = new IllegalStateException("업무 실패");
        doThrow(new IllegalStateException("락 해제 실패")).when(lock).unlock();

        assertThatThrownBy(() -> executor.execute(METHOD, KEY, WAIT, () -> { throw failure; })).isSameAs(failure);
        verify(lock).unlock();
    }

    @Test
    @DisplayName("락 해제 실패가 업무 성공 결과를 덮지 않는다")
    void keepsSuccessfulResultOnUnlockFailure() throws InterruptedException {
        when(lock.tryLock(3000, TimeUnit.MILLISECONDS)).thenReturn(true);
        doThrow(new IllegalStateException("락 해제 실패")).when(lock).unlock();

        assertThat(executor.execute(METHOD, KEY, WAIT, () -> "ok")).isEqualTo("ok");
    }

    @Test
    @DisplayName("Redis 연결 실패 시 업무를 실행하지 않는다")
    void doesNotRunOnConnectionFailure() throws InterruptedException {
        when(lock.tryLock(3000, TimeUnit.MILLISECONDS)).thenThrow(new IllegalStateException("Redis 연결 실패"));
        Supplier<?> action = mock(Supplier.class);
        assertThatThrownBy(() -> executor.execute(METHOD, KEY, WAIT, action))
                .isExactlyInstanceOf(LockAcquisitionException.class);
        verifyNoInteractions(action);
    }
}
