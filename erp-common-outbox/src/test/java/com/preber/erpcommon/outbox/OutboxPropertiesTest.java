package com.preber.erpcommon.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class OutboxPropertiesTest {

    private static OutboxProperties bind(Map<String, String> values) {
        return new Binder(new MapConfigurationPropertySource(values)).bindOrCreate("erp.outbox", OutboxProperties.class);
    }

    @Test
    @DisplayName("설정이 없으면 설계안의 초기값을 쓴다")
    void usesSpecDefaults() {
        OutboxProperties properties = bind(Map.of());

        assertThat(properties.relay().enabled()).isTrue();
        assertThat(properties.pollInterval()).isEqualTo(Duration.ofSeconds(1));
        assertThat(properties.batchSize()).isEqualTo(100);
        assertThat(properties.maxAttempts()).isEqualTo(10);
        assertThat(properties.initialBackoff()).isEqualTo(Duration.ofSeconds(5));
        assertThat(properties.maxBackoff()).isEqualTo(Duration.ofMinutes(5));
        assertThat(properties.sendTimeout()).isEqualTo(Duration.ofSeconds(30));
        assertThat(properties.lease()).isEqualTo(Duration.ofSeconds(60));
        assertThat(properties.retention()).isEqualTo(Duration.ofDays(7));
    }

    @Test
    @DisplayName("선점 시간이 발행 대기 시간보다 15초 넘게 길지 않으면 만들 수 없다")
    void rejectsLeaseShorterThanSend() {
        assertThatThrownBy(() -> bind(Map.of("erp.outbox.send-timeout", "30s", "erp.outbox.lease", "45s")))
                .hasRootCauseInstanceOf(IllegalArgumentException.class);
        assertThat(bind(Map.of("erp.outbox.send-timeout", "30s", "erp.outbox.lease", "46s")).lease())
                .isEqualTo(Duration.ofSeconds(46));
    }

    @Test
    @DisplayName("배치 크기와 최대 시도 횟수는 1 이상이어야 한다")
    void rejectsNonPositiveCounts() {
        assertThatThrownBy(() -> bind(Map.of("erp.outbox.batch-size", "0")))
                .hasRootCauseInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> bind(Map.of("erp.outbox.max-attempts", "0")))
                .hasRootCauseInstanceOf(IllegalArgumentException.class);
    }
}
