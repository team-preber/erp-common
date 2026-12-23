package com.preber.erpcommon.redis;

import com.preber.erpcommon.redis.autoconfigure.ErpLockAutoConfiguration;
import com.preber.erpcommon.redis.autoconfigure.ErpRedisConnectionAutoConfiguration;
import com.preber.erpcommon.redis.support.IsolatedEnvironmentInitializer;
import com.preber.erpcommon.testsupport.container.EnableRedisTestContainer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.data.redis.autoconfigure.DataRedisConnectionDetails;
import org.springframework.boot.data.redis.autoconfigure.DataRedisProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.testcontainers.lifecycle.TestcontainersLifecycleApplicationContextInitializer;
import org.springframework.boot.testcontainers.service.connection.ServiceConnectionAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;

import static org.assertj.core.api.Assertions.assertThat;

class RedisServiceConnectionTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(new IsolatedEnvironmentInitializer())
            .withInitializer(new TestcontainersLifecycleApplicationContextInitializer())
            .withConfiguration(AutoConfigurations.of(
                    ServiceConnectionAutoConfiguration.class,
                    ErpRedisConnectionAutoConfiguration.class,
                    DataRedisAutoConfiguration.class,
                    ErpLockAutoConfiguration.class))
            .withUserConfiguration(TestConfig.class)
            .withPropertyValues(
                    "REDIS_HOST=localhost",
                    "REDIS_PORT=1",
                    // 컨테이너 연결 정보에는 SSL이 없으므로 이 값도 쓰이지 않아야 한다.
                    "REDIS_SSL=true",
                    "erp.redis.lock.enabled=true");

    @Test
    @DisplayName("ServiceConnection으로 Lettuce와 Redisson이 동일한 Redis 컨테이너에 연결된다")
    void connectsBothClientsToSameContainer() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            GenericContainer<?> container = context.getBean("redisContainer", GenericContainer.class);
            DataRedisProperties properties = context.getBean(DataRedisProperties.class);
            DataRedisConnectionDetails details = context.getBean(DataRedisConnectionDetails.class);
            StringRedisTemplate redisTemplate = context.getBean(StringRedisTemplate.class);
            RedissonClient redissonClient = context.getBean(RedissonClient.class);

            // 잘못된 프로퍼티는 그대로 남아 있지만 실제 연결에는 컨테이너의 동적 포트를 사용한다.
            assertThat(properties.getPort()).isEqualTo(1);
            assertThat(container.isRunning()).isTrue();
            assertThat(details.getStandalone()).isNotNull();
            assertThat(details.getStandalone().getHost()).isEqualTo(container.getHost());
            assertThat(details.getStandalone().getPort()).isEqualTo(container.getMappedPort(6379));
            assertThat(details.getStandalone().getPort()).isNotEqualTo(properties.getPort());

            redisTemplate.opsForValue().set("test:service-connection:lettuce", "hello");
            RBucket<String> lettuceValue = redissonClient.getBucket(
                    "test:service-connection:lettuce", StringCodec.INSTANCE);
            assertThat(lettuceValue.get()).isEqualTo("hello");

            RBucket<String> redissonValue = redissonClient.getBucket(
                    "test:service-connection:redisson", StringCodec.INSTANCE);
            redissonValue.set("world");
            assertThat(redisTemplate.opsForValue().get("test:service-connection:redisson")).isEqualTo("world");
        });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableRedisTestContainer
    static class TestConfig {
    }
}
