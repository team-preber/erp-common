package com.preber.erpcommon.redis.cache;

import java.time.Duration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import org.springframework.util.Assert;
import tools.jackson.databind.JavaType;

public class ErpCacheConfigurationFactory {

    private final String serviceName;

    public ErpCacheConfigurationFactory(String serviceName) {
        Assert.hasText(serviceName, "서비스명은 비어 있을 수 없습니다.");
        this.serviceName = serviceName;
    }

    public <T> RedisCacheConfiguration create(Class<T> valueType, Duration ttl) {
        return createConfiguration(new JacksonJsonRedisSerializer<>(valueType), ttl);
    }

    public RedisCacheConfiguration create(JavaType valueType, Duration ttl) {
        return createConfiguration(new JacksonJsonRedisSerializer<>(valueType), ttl);
    }

    private RedisCacheConfiguration createConfiguration(JacksonJsonRedisSerializer<?> serializer, Duration ttl) {
        Assert.notNull(ttl, "캐시 TTL은 필수입니다.");
        Assert.isTrue(ttl.toMillis() > 0, "캐시 TTL은 1ms 이상이어야 합니다.");

        return RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(ttl)
                .disableCachingNullValues()
                .prefixCacheNameWith(serviceName + ":cache:")
                .serializeKeysWith(SerializationPair.fromSerializer(new StringRedisSerializer()))
                .serializeValuesWith(SerializationPair.fromSerializer(serializer));
    }
}
