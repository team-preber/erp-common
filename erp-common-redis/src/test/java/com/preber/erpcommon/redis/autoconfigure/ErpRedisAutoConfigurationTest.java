package com.preber.erpcommon.redis.autoconfigure;

import com.preber.erpcommon.redis.cache.ErpCacheConfigurationFactory;
import com.preber.erpcommon.redis.lock.DistributedLockAspect;
import com.preber.erpcommon.redis.support.IsolatedEnvironmentInitializer;
import io.lettuce.core.ClientOptions.DisconnectedBehavior;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.cache.autoconfigure.CacheAutoConfiguration;
import org.springframework.boot.cache.autoconfigure.RedisCacheManagerBuilderCustomizer;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.data.redis.autoconfigure.DataRedisProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.interceptor.SimpleCacheErrorHandler;
import org.springframework.cache.transaction.TransactionAwareCacheDecorator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

@ExtendWith(OutputCaptureExtension.class)
class ErpRedisAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new IsolatedEnvironmentInitializer())
            .withConfiguration(AutoConfigurations.of(ErpRedisConnectionAutoConfiguration.class, DataRedisAutoConfiguration.class,
                    CacheAutoConfiguration.class, ErpCacheAutoConfiguration.class, ErpLockAutoConfiguration.class))
            .withPropertyValues("spring.application.name=erp-item");

    @Test
    @DisplayName("기본 Redis 연결만 등록하고 캐시와 분산 락은 자동 활성화하지 않는다")
    void usesOnlyBootRedisByDefault() {
        new ApplicationContextRunner().withInitializer(new IsolatedEnvironmentInitializer())
                .withUserConfiguration(AutoConfigurationTestApplication.class).run(context -> {
            assertThat(context).hasSingleBean(LettuceConnectionFactory.class);
            assertThat(context).hasSingleBean(StringRedisTemplate.class);
            assertThat(context).doesNotHaveBean(ErpCacheConfigurationFactory.class);
            assertThat(context).doesNotHaveBean(RedissonClient.class);
            assertThat(context).doesNotHaveBean(DistributedLockAspect.class);

            DataRedisProperties properties = context.getBean(DataRedisProperties.class);
            assertThat(properties.getHost()).isEqualTo("localhost");
            assertThat(properties.getPort()).isEqualTo(6379);
            assertThat(properties.getUsername()).isNullOrEmpty();
            assertThat(properties.getPassword()).isNullOrEmpty();
            assertThat(properties.getDatabase()).isZero();
            assertThat(properties.getConnectTimeout()).isEqualTo(Duration.ofSeconds(2));
            assertThat(properties.getTimeout()).isEqualTo(Duration.ofSeconds(2));
            assertThat(properties.getSsl().isEnabled()).isFalse();
        });
    }

    @Test
    @DisplayName("기존 REDIS 환경변수의 연결 설정을 적용한다")
    void mapsRedisEnvironmentProperties() {
        runner.withPropertyValues("REDIS_HOST=redis.internal", "REDIS_PORT=6380",
                        "REDIS_USERNAME=test-user", "REDIS_PASSWORD=test-password", "REDIS_SSL=true")
                .run(context -> {
                    DataRedisProperties properties = context.getBean(DataRedisProperties.class);
                    assertThat(properties.getHost()).isEqualTo("redis.internal");
                    assertThat(properties.getPort()).isEqualTo(6380);
                    assertThat(properties.getUsername()).isEqualTo("test-user");
                    assertThat(properties.getPassword()).isEqualTo("test-password");
                    assertThat(properties.getSsl().isEnabled()).isTrue();
                });
    }

    @Test
    @DisplayName("서비스의 Redis 연결 설정은 공통 기본값보다 우선한다")
    void allowsServiceOverrides() {
        runner.withPropertyValues("REDIS_HOST=redis.internal", "REDIS_PORT=6380",
                        "spring.data.redis.host=service-redis", "spring.data.redis.port=6381",
                        "spring.data.redis.database=1", "spring.data.redis.timeout=5s")
                .run(context -> {
                    DataRedisProperties properties = context.getBean(DataRedisProperties.class);
                    assertThat(properties.getHost()).isEqualTo("service-redis");
                    assertThat(properties.getPort()).isEqualTo(6381);
                    assertThat(properties.getDatabase()).isEqualTo(1);
                    assertThat(properties.getTimeout()).isEqualTo(Duration.ofSeconds(5));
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
    @DisplayName("Redis 연결이 끊겨 있으면 명령을 쌓아 두지 않고 바로 실패시킨다")
    void rejectsCommandsWhileDisconnected() {
        runner.run(context -> assertThat(context.getBean(LettuceConnectionFactory.class).getClientConfiguration()
                .getClientOptions()).hasValueSatisfying(options ->
                assertThat(options.getDisconnectedBehavior()).isEqualTo(DisconnectedBehavior.REJECT_COMMANDS)));
    }

    @Test
    @DisplayName("Redis에 연결할 수 없어도 캐시 애너테이션을 쓴 메서드는 실행되고 결과를 반환한다")
    void runsCachedMethodsWithoutRedis() {
        withoutRedis().run(context -> {
            CachedService service = context.getBean(CachedService.class);

            assertThat(service.find("1")).isEqualTo("value-1");
            assertThat(service.find("1")).isEqualTo("value-2");
            assertThatCode(() -> service.evictNow("1")).doesNotThrowAnyException();
        });
    }

    @Test
    @DisplayName("캐시 오류는 스택 없이 원인과 함께 한 줄로 남긴다")
    void logsCacheErrorInOneLine(CapturedOutput output) {
        withoutRedis().run(context -> {
            context.getBean(CachedService.class).find("1");

            assertThat(output.getAll().lines().filter(line -> line.contains("item-detail")))
                    .singleElement().asString().contains("ConnectException");
            assertThat(output).doesNotContain("\tat ");
        });
    }

    @Test
    @DisplayName("서비스가 CachingConfigurer를 등록하면 공통 오류 처리기 대신 그 설정을 쓴다")
    void backsOffForCustomCachingConfigurer() {
        CachingConfigurer configurer = new CachingConfigurer() {
            @Override
            public CacheErrorHandler errorHandler() {
                return new SimpleCacheErrorHandler();
            }
        };
        withoutRedis().withBean(CachingConfigurer.class, () -> configurer).run(context -> {
            assertThat(context.getBean(CachingConfigurer.class)).isSameAs(configurer);
            assertThatThrownBy(() -> context.getBean(CachedService.class).find("1"))
                    .isInstanceOf(RedisConnectionFailureException.class);
        });
    }

    private ApplicationContextRunner withoutRedis() {
        return runner.withPropertyValues("spring.cache.type=redis", "REDIS_HOST=localhost", "REDIS_PORT=1")
                .withUserConfiguration(TestCacheConfig.class)
                .withBean(CachedService.class);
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
                    assertThat(context).hasSingleBean(DistributedLockAspect.class);
                    assertThat(context).hasSingleBean(LettuceConnectionFactory.class);
                });
    }

    static class CachedService {

        private int calls;

        @Cacheable(cacheNames = "item-detail", key = "#id")
        public String find(String id) {
            return "value-" + ++calls;
        }

        // beforeInvocation이면 Redis 응답을 기다리므로 연결 오류가 예외로 드러난다.
        @CacheEvict(cacheNames = "item-detail", key = "#id", beforeInvocation = true)
        public void evictNow(String id) {
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class AutoConfigurationTestApplication {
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
