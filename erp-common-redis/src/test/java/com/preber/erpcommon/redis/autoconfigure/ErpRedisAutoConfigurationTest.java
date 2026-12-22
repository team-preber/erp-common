package com.preber.erpcommon.redis.autoconfigure;

import com.preber.erpcommon.redis.cache.ErpCacheConfigurationFactory;
import com.preber.erpcommon.redis.lock.DistributedLockExecutor;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.cache.autoconfigure.CacheAutoConfiguration;
import org.springframework.boot.cache.autoconfigure.RedisCacheManagerBuilderCustomizer;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.transaction.TransactionAwareCacheDecorator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class ErpRedisAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DataRedisAutoConfiguration.class,
                    CacheAutoConfiguration.class, ErpCacheAutoConfiguration.class, ErpLockAutoConfiguration.class))
            .withPropertyValues("spring.application.name=erp-item");

    @Test
    @DisplayName("기본 Redis 연결만 등록하고 캐시와 분산 락은 자동 활성화하지 않는다")
    void usesOnlyBootRedisByDefault() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(LettuceConnectionFactory.class);
            assertThat(context).hasSingleBean(StringRedisTemplate.class);
            assertThat(context).doesNotHaveBean(ErpCacheConfigurationFactory.class);
            assertThat(context).doesNotHaveBean(RedissonClient.class);
            assertThat(context).doesNotHaveBean(DistributedLockExecutor.class);
        });
    }

    @Test
    @DisplayName("캐시를 활성화하면 등록한 캐시만 쓰고 트랜잭션을 인식한다")
    void configuresRegisteredRedisCache() {
        runner.withPropertyValues("spring.cache.type=redis")
                .withUserConfiguration(TestCacheConfig.class)
                .run(context -> {
                    assertThat(context).hasSingleBean(ErpCacheConfigurationFactory.class);
                    RedisCacheManager cacheManager = context.getBean(RedisCacheManager.class);
                    assertThat(cacheManager.getCacheNames()).containsExactly("item-detail");
                    assertThat(cacheManager.getCache("item-detail")).isInstanceOf(TransactionAwareCacheDecorator.class);
                    assertThat(cacheManager.getCache("unknown")).isNull();
                    assertThat(context).doesNotHaveBean(RedissonClient.class);
                });
    }

    @Test
    @DisplayName("사용자 정의 캐시 Factory와 RedissonClient를 우선한다")
    void backsOffForCustomBeans() {
        ErpCacheConfigurationFactory factory = new ErpCacheConfigurationFactory("custom");
        RedissonClient client = mock(RedissonClient.class);
        runner.withPropertyValues("spring.cache.type=redis", "erp.redis.lock.enabled=true")
                .withBean(ErpCacheConfigurationFactory.class, () -> factory)
                .withBean(RedissonClient.class, () -> client)
                .run(context -> {
                    assertThat(context.getBean(ErpCacheConfigurationFactory.class)).isSameAs(factory);
                    assertThat(context.getBean(RedissonClient.class)).isSameAs(client);
                    assertThat(context).hasSingleBean(DistributedLockExecutor.class);
                    assertThat(context).hasSingleBean(LettuceConnectionFactory.class);
                });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableCaching
    static class TestCacheConfig {

        @Bean
        RedisCacheManagerBuilderCustomizer itemCacheCustomizer(ErpCacheConfigurationFactory factory) {
            return builder -> builder.withCacheConfiguration("item-detail",
                    factory.create(String.class, Duration.ofMinutes(10)));
        }
    }
}
