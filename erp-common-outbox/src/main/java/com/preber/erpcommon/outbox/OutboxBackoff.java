package com.preber.erpcommon.outbox;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoubleSupplier;

/**
 * 재시도 간격. 실패할 때마다 두 배로 늘리고, 여러 메시지가 한꺼번에 재시도하지 않도록 20% 안에서 흔든다.
 */
public class OutboxBackoff {

    // 2의 거듭제곱이 long 범위를 넘지 않게 한다. 실제 간격은 그 전에 최대값에 닿는다.
    private static final int MAX_EXPONENT = 30;

    private final Duration initial;
    private final Duration max;
    private final DoubleSupplier jitter;

    public OutboxBackoff(Duration initial, Duration max) {
        this(initial, max, () -> ThreadLocalRandom.current().nextDouble(0.8, 1.2));
    }

    OutboxBackoff(Duration initial, Duration max, DoubleSupplier jitter) {
        this.initial = initial;
        this.max = max;
        this.jitter = jitter;
    }

    // attempt는 지금까지 시도한 횟수(1부터)다.
    public Duration delay(int attempt) {
        long multiplier = 1L << Math.min(attempt - 1, MAX_EXPONENT);
        double millis = initial.toMillis() * (double) multiplier * jitter.getAsDouble();
        return Duration.ofMillis((long) Math.min(millis, max.toMillis()));
    }
}
