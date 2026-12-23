package com.preber.erpcommon.redis.cache;

import java.nio.ByteBuffer;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ErpCacheConfigurationFactoryTest {

    private final ErpCacheConfigurationFactory factory = new ErpCacheConfigurationFactory("erp-item");

    @Test
    @DisplayName("서비스별 키 접두사, TTL 및 DTO JSON 왕복 직렬화를 적용한다")
    void configuresTypedCache() {
        Duration ttl = Duration.ofMinutes(10);
        RedisCacheConfiguration configuration = factory.create(ItemResponse.class, ttl);
        ItemResponse item = new ItemResponse(1L, "부품", Instant.parse("2026-12-21T00:00:00Z"));

        assertThat(configuration.getKeyPrefixFor("item-detail")).isEqualTo("erp-item:cache:item-detail::");
        assertThat(configuration.getTtlFunction().getTimeToLive("1", item)).isEqualTo(ttl);
        assertThat(configuration.getAllowCacheNullValues()).isFalse();
        ByteBuffer serialized = configuration.getValueSerializationPair().write(item);
        assertThat(configuration.getValueSerializationPair().read(serialized)).isEqualTo(item);
    }

    @Test
    @DisplayName("제네릭 목록도 지정한 DTO 타입으로 복원한다")
    void supportsGenericTypes() {
        JavaType type = JsonMapper.builder().build().getTypeFactory().constructCollectionType(List.class, ItemResponse.class);
        RedisCacheConfiguration configuration = factory.create(type, Duration.ofMinutes(30));
        List<ItemResponse> items = List.of(new ItemResponse(1L, "부품", Instant.EPOCH));
        assertThat(configuration.getValueSerializationPair()
                .read(configuration.getValueSerializationPair().write(items))).isEqualTo(items);
    }

    @Test
    @DisplayName("TTL이 0이면 무기한 캐시가 되므로 허용하지 않는다")
    void requiresPositiveTtl() {
        assertThatThrownBy(() -> factory.create(ItemResponse.class, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }

    record ItemResponse(Long id, String name, Instant createdAt) {
    }
}
