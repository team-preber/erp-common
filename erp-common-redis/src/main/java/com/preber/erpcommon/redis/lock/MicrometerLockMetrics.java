package com.preber.erpcommon.redis.lock;

import io.micrometer.core.instrument.LongTaskTimer;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 분산 락 지표를 Micrometer로 기록한다.
 * erp.lock.wait: 락을 기다린 시간(outcome: acquired, timeout, error)
 * erp.lock.hold: 락을 잡고 있던 시간. 락을 푼 뒤에 기록된다.
 * erp.lock.active: 지금 잡고 있는 락의 수와 경과 시간. 끝나지 않는 작업은 여기에서만 보인다.
 */
public class MicrometerLockMetrics implements LockMetrics {

    private static final Duration[] WAIT_BUCKETS = millis(5, 10, 25, 50, 100, 250, 500, 1_000, 2_000, 3_000, 5_000, 10_000);
    private static final Duration[] HOLD_BUCKETS = millis(10, 25, 50, 100, 250, 500, 1_000, 2_000, 5_000, 10_000, 30_000, 60_000);

    private final MeterRegistry registry;
    private final Map<String, Meters> metersByMethod = new ConcurrentHashMap<>();

    public MicrometerLockMetrics(MeterRegistry registry) {
        this.registry = registry;
    }

    @Override
    public void recordWait(String method, WaitOutcome outcome, Duration waited) {
        metersOf(method).waits().get(outcome).record(waited);
    }

    @Override
    public Runnable startHold(String method) {
        Meters meters = metersOf(method);
        LongTaskTimer.Sample active = meters.active().start();
        Timer.Sample hold = Timer.start(registry);
        return () -> {
            active.stop();
            hold.stop(meters.hold());
        };
    }

    private Meters metersOf(String method) {
        return metersByMethod.computeIfAbsent(method, this::register);
    }

    // 처음 쓸 때 모든 결과를 0으로 등록한다. 실패할 때 등록하면 Prometheus의 increase가 첫 실패를 세지 못한다.
    private Meters register(String method) {
        Map<WaitOutcome, Timer> waits = new EnumMap<>(WaitOutcome.class);
        for (WaitOutcome outcome : WaitOutcome.values()) {
            waits.put(outcome, Timer.builder("erp.lock.wait")
                    .description("분산 락을 기다린 시간")
                    .tag("method", method)
                    .tag("outcome", outcome.name().toLowerCase(Locale.ROOT))
                    .serviceLevelObjectives(WAIT_BUCKETS)
                    .register(registry));
        }
        Timer hold = Timer.builder("erp.lock.hold")
                .description("분산 락을 잡고 있던 시간")
                .tag("method", method)
                .serviceLevelObjectives(HOLD_BUCKETS)
                .register(registry);
        LongTaskTimer active = LongTaskTimer.builder("erp.lock.active")
                .description("지금 잡고 있는 분산 락")
                .tag("method", method)
                .register(registry);
        return new Meters(waits, hold, active);
    }

    private static Duration[] millis(long... values) {
        Duration[] durations = new Duration[values.length];
        for (int i = 0; i < values.length; i++) {
            durations[i] = Duration.ofMillis(values[i]);
        }
        return durations;
    }

    private record Meters(Map<WaitOutcome, Timer> waits, Timer hold, LongTaskTimer active) {
    }
}
