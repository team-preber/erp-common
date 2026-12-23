package com.preber.erpcommon.redis.autoconfigure;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.config.Config;
import org.redisson.config.SingleServerConfig;
import org.springframework.boot.data.redis.autoconfigure.DataRedisConnectionDetails;
import org.springframework.boot.data.redis.autoconfigure.DataRedisProperties;
import org.springframework.boot.ssl.SslBundle;
import org.springframework.boot.ssl.SslManagerBundle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ErpLockAutoConfigurationTest {

    private final ErpLockAutoConfiguration configuration = new ErpLockAutoConfiguration();

    @Test
    @DisplayName("Lettuce 연결 정보와 TLS, 타임아웃을 Redisson에 적용한다")
    void reusesConnectionDetails() {
        DataRedisProperties properties = new DataRedisProperties();
        properties.getSsl().setEnabled(true);
        properties.setConnectTimeout(Duration.ofSeconds(5));
        DataRedisConnectionDetails details = mock(DataRedisConnectionDetails.class);
        when(details.getStandalone()).thenReturn(DataRedisConnectionDetails.Standalone.of("redis.internal", 6380, 0));
        when(details.getSslBundle()).thenReturn(SslBundle.systemDefault());
        when(details.getUsername()).thenReturn(" ");
        when(details.getPassword()).thenReturn("secret");

        Config config = configuration.createConfig(properties, details);
        SingleServerConfig server = config.useSingleServer();

        assertThat(server.getAddress()).isEqualTo("rediss://redis.internal:6380");
        assertThat(server.getDatabase()).isZero();
        assertThat(server.getUsername()).isNull();
        assertThat(server.getPassword()).isEqualTo("secret");
        assertThat(server.getConnectTimeout()).isEqualTo(5000);
        assertThat(server.getTimeout()).isEqualTo(2000);
        assertThat(config.getLockWatchdogTimeout()).isEqualTo(30_000);
    }

    @Test
    @DisplayName("TLS를 켜도 연결 정보에 SSL Bundle이 없으면 Lettuce와 같이 평문으로 연결한다")
    void followsConnectionDetailsForTls() {
        DataRedisProperties properties = new DataRedisProperties();
        properties.getSsl().setEnabled(true);
        DataRedisConnectionDetails details = mock(DataRedisConnectionDetails.class);
        when(details.getStandalone()).thenReturn(DataRedisConnectionDetails.Standalone.of("localhost", 6379, 0));

        Config config = configuration.createConfig(properties, details);

        assertThat(config.useSingleServer().getAddress()).isEqualTo("redis://localhost:6379");
    }

    @Test
    @DisplayName("연결 정보가 제공한 커스텀 SSL Bundle은 무시하지 않고 거절한다")
    void rejectsCustomSslBundle() {
        DataRedisProperties properties = new DataRedisProperties();
        properties.getSsl().setEnabled(true);
        DataRedisConnectionDetails details = mock(DataRedisConnectionDetails.class);
        when(details.getStandalone()).thenReturn(DataRedisConnectionDetails.Standalone.of("redis.internal", 6380, 0));
        SslManagerBundle managers = SslManagerBundle.from(null, null);
        when(details.getSslBundle()).thenReturn(SslBundle.of(null, null, null, null, managers));

        assertThatThrownBy(() -> configuration.createConfig(properties, details))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("지원하지 않는 URL 기반 연결은 허용하지 않는다")
    void rejectsUnsupportedTopology() {
        DataRedisProperties properties = new DataRedisProperties();
        properties.setUrl("redis://localhost:6379");
        DataRedisConnectionDetails details = mock(DataRedisConnectionDetails.class);

        assertThatThrownBy(() -> configuration.createConfig(properties, details))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
