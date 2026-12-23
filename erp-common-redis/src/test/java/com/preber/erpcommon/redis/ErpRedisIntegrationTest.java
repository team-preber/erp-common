package com.preber.erpcommon.redis;

import com.preber.erpcommon.redis.autoconfigure.ErpCacheAutoConfiguration;
import com.preber.erpcommon.redis.autoconfigure.ErpLockAutoConfiguration;
import com.preber.erpcommon.redis.autoconfigure.ErpRedisConnectionAutoConfiguration;
import com.preber.erpcommon.redis.cache.ErpCacheConfigurationFactory;
import com.preber.erpcommon.redis.lock.DistributedLock;
import com.preber.erpcommon.redis.lock.LockTimeoutException;
import com.preber.erpcommon.redis.support.IsolatedEnvironmentInitializer;
import com.preber.erpcommon.testsupport.container.RedisContainerConfig;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.cache.autoconfigure.CacheAutoConfiguration;
import org.springframework.boot.cache.autoconfigure.RedisCacheManagerBuilderCustomizer;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

@Testcontainers
class ErpRedisIntegrationTest {

    @Container
    private static final GenericContainer<?> redis = new RedisContainerConfig().redisContainer();

    private static final String CACHE_KEY = "erp-item:cache:item-detail::1";
    private static final String LOCK_KEY = "erp-inventory:lock:stock:1:2";

    private ApplicationContextRunner runner() {
        return new ApplicationContextRunner()
                .withInitializer(new IsolatedEnvironmentInitializer())
                .withConfiguration(AutoConfigurations.of(ErpRedisConnectionAutoConfiguration.class, DataRedisAutoConfiguration.class,
                        CacheAutoConfiguration.class, ErpCacheAutoConfiguration.class, ErpLockAutoConfiguration.class))
                .withPropertyValues("spring.application.name=erp-item",
                        "REDIS_HOST=" + redis.getHost(),
                        "REDIS_PORT=" + redis.getMappedPort(6379));
    }

    @Test
    @DisplayName("실제 Redis에 DTO JSON과 TTL을 저장하고 커밋 이후 캐시를 무효화한다")
    void cachesAndEvictsAfterCommit() {
        runner().withPropertyValues("spring.cache.type=redis")
                .withUserConfiguration(TestCacheConfig.class)
                .run(context -> {
                    Cache cache = context.getBean(CacheManager.class).getCache("item-detail");
                    StringRedisTemplate redisTemplate = context.getBean(StringRedisTemplate.class);
                    ItemResponse item = new ItemResponse(1L, "부품", Instant.EPOCH);

                    cache.put("1", item);
                    await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                            assertThat(cache.get("1", ItemResponse.class)).isEqualTo(item));
                    assertThat(redisTemplate.opsForValue().get(CACHE_KEY)).contains("부품");
                    assertThat(redisTemplate.getExpire(CACHE_KEY, TimeUnit.SECONDS)).isBetween(1L, 600L);

                    TransactionSynchronizationManager.initSynchronization();
                    try {
                        cache.evict("1");
                        assertThat(cache.get("1", ItemResponse.class)).isEqualTo(item);
                        for (TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
                            synchronization.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
                        }
                    } finally {
                        TransactionSynchronizationManager.clearSynchronization();
                    }
                    assertThat(cache.get("1", ItemResponse.class)).isEqualTo(item);

                    TransactionSynchronizationManager.initSynchronization();
                    try {
                        cache.evict("1");
                        assertThat(redisTemplate.hasKey(CACHE_KEY)).isTrue();
                        for (TransactionSynchronization synchronization : TransactionSynchronizationManager.getSynchronizations()) {
                            synchronization.afterCommit();
                            synchronization.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
                        }
                    } finally {
                        TransactionSynchronizationManager.clearSynchronization();
                    }
                    await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                            assertThat(redisTemplate.hasKey(CACHE_KEY)).isFalse());
                });
    }

    @Test
    @DisplayName("서로 다른 RedissonClient는 같은 키에서 경합하고 다른 키에서는 실행한다")
    void locksAcrossClients() {
        ApplicationContextRunner lockRunner = runner().withPropertyValues("erp.redis.lock.enabled=true")
                .withUserConfiguration(TestLockConfig.class);
        lockRunner.run(first -> lockRunner.run(second -> {
            RLock held = first.getBean(RedissonClient.class).getLock(LOCK_KEY);
            LockedService other = second.getBean(LockedService.class);
            held.lock();
            try {
                assertThatThrownBy(() -> other.run(LOCK_KEY))
                        .isInstanceOf(LockTimeoutException.class);
                assertThat(other.run(LOCK_KEY + ":other")).isEqualTo("ok");
            } finally {
                held.unlock();
            }
            assertThat(other.run(LOCK_KEY)).isEqualTo("ok");
        }));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableCaching
    static class TestCacheConfig {

        @Bean
        RedisCacheManagerBuilderCustomizer itemCacheCustomizer(ErpCacheConfigurationFactory factory) {
            return builder -> builder.withCacheConfiguration("item-detail",
                    factory.create(ItemResponse.class, Duration.ofMinutes(10)));
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAspectJAutoProxy(proxyTargetClass = true)
    static class TestLockConfig {

        @Bean
        LockedService lockedService() {
            return new LockedService();
        }
    }

    static class LockedService {

        @DistributedLock(key = "#key", waitTime = 500, timeUnit = TimeUnit.MILLISECONDS)
        public String run(String key) {
            return "ok";
        }
    }

    record ItemResponse(Long id, String name, Instant createdAt) {
    }
}
