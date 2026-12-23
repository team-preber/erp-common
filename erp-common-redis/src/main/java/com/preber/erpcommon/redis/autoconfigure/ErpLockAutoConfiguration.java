package com.preber.erpcommon.redis.autoconfigure;

import com.preber.erpcommon.redis.lock.DistributedLockAspect;
import com.preber.erpcommon.redis.lock.DistributedLockExecutor;
import java.time.Duration;
import java.util.Objects;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.data.redis.autoconfigure.DataRedisConnectionDetails;
import org.springframework.boot.data.redis.autoconfigure.DataRedisProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.util.StringUtils;

@AutoConfiguration(after = DataRedisAutoConfiguration.class)
@ConditionalOnProperty(prefix = "erp.redis.lock", name = "enabled", havingValue = "true")
public class ErpLockAutoConfiguration {

    @Bean(destroyMethod = "shutdown")
    @ConditionalOnMissingBean
    RedissonClient redissonClient(DataRedisProperties properties, DataRedisConnectionDetails connectionDetails) {
        return Redisson.create(createConfig(properties, connectionDetails));
    }

    @Bean
    @ConditionalOnMissingBean
    DistributedLockExecutor distributedLockExecutor(RedissonClient redissonClient) {
        return new DistributedLockExecutor(redissonClient);
    }

    @Bean
    @ConditionalOnMissingBean
    DistributedLockAspect distributedLockAspect(DistributedLockExecutor distributedLockExecutor) {
        return new DistributedLockAspect(distributedLockExecutor);
    }

    Config createConfig(DataRedisProperties properties, DataRedisConnectionDetails connectionDetails) {
        // Lettuce와 동일한 연결 정보를 사용한다. ServiceConnection도 같은 Redis를 가리켜야 한다.
        DataRedisConnectionDetails.Standalone standalone = connectionDetails.getStandalone();
        if (StringUtils.hasText(properties.getUrl())
                || properties.getCluster() != null
                || properties.getSentinel() != null
                || properties.getMasterreplica() != null
                || standalone == null
                || StringUtils.hasText(properties.getSsl().getBundle())
                || (!properties.getSsl().isEnabled() && connectionDetails.getSslBundle() != null)) {
            throw new IllegalArgumentException("분산 락은 host/port 기반 단일 Redis 연결만 지원합니다.");
        }

        String scheme = properties.getSsl().isEnabled() ? "rediss://" : "redis://";
        Config config = new Config();
        config.useSingleServer()
                .setAddress(scheme + standalone.getHost() + ":" + standalone.getPort())
                .setDatabase(standalone.getDatabase())
                .setUsername(emptyToNull(connectionDetails.getUsername()))
                .setPassword(emptyToNull(connectionDetails.getPassword()))
                .setConnectTimeout(toMillis(properties.getConnectTimeout()))
                .setTimeout(toMillis(properties.getTimeout()));
        config.setLockWatchdogTimeout(30_000);
        return config;
    }

    private String emptyToNull(String value) {
        return StringUtils.hasText(value) ? value : null;
    }

    private int toMillis(Duration value) {
        return Math.toIntExact(Objects.requireNonNullElse(value, Duration.ofSeconds(2)).toMillis());
    }
}
