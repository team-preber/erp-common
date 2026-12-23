package com.preber.erpcommon.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class OutboxBackoffTest {

    private static final Duration INITIAL = Duration.ofSeconds(5);
    private static final Duration MAX = Duration.ofMinutes(5);

    @ParameterizedTest(name = "{0}번째 시도 실패, 지터 {1} → {2}ms")
    @CsvSource({"1,1.0,5000", "2,1.0,10000", "3,1.0,20000", "6,1.0,160000", "7,1.0,300000", "9,1.0,300000",
            "1,0.8,4000", "1,1.2,6000", "9,1.2,300000", "1000,1.0,300000"})
    @DisplayName("실패할 때마다 두 배로 늘고 최대 간격을 넘지 않는다")
    void doublesUntilMax(int attempt, double jitter, long expectedMillis) {
        OutboxBackoff backoff = new OutboxBackoff(INITIAL, MAX, () -> jitter);

        assertThat(backoff.delay(attempt)).isEqualTo(Duration.ofMillis(expectedMillis));
    }

    @RepeatedTest(20)
    @DisplayName("기본 지터는 간격의 20% 안에서 흔든다")
    void defaultJitterStaysInRange() {
        assertThat(new OutboxBackoff(INITIAL, MAX).delay(1))
                .isBetween(Duration.ofSeconds(4), Duration.ofSeconds(6));
    }
}
