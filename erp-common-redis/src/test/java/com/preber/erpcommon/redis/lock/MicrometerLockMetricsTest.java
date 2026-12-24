package com.preber.erpcommon.redis.lock;

import com.preber.erpcommon.redis.lock.LockMetrics.WaitOutcome;
import io.micrometer.core.instrument.LongTaskTimer;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MicrometerLockMetricsTest {

    private static final String METHOD = "WarehouseService.deactivateHqWarehouse";
    private static final String KEY = "erp-inventory:lock:warehouse:1";
    private static final Duration WAIT = Duration.ofSeconds(3);

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final RedissonClient client = mock(RedissonClient.class);
    private final RLock lock = mock(RLock.class);
    private final DistributedLockExecutor executor =
            new DistributedLockExecutor(client, new MicrometerLockMetrics(registry));

    @BeforeEach
    void setUp() throws InterruptedException {
        when(client.getLock(anyString())).thenReturn(lock);
        when(lock.tryLock(anyLong(), any())).thenReturn(true);
    }

    @Test
    @DisplayName("락을 잡은 동안 active에 보이고, 풀면 active에서 빠지고 hold에 기록된다")
    void recordsActiveAndHold() {
        executor.execute(METHOD, KEY, WAIT, () -> {
            assertThat(active().activeTasks()).isOne();
            assertThat(hold().count()).isZero();
            return null;
        });

        assertThat(active().activeTasks()).isZero();
        assertThat(hold().count()).isOne();
        assertWaits(1, 0, 0);
    }

    @Test
    @DisplayName("업무가 실패하거나 락 해제가 실패해도 active에 남지 않는다")
    void stopsActiveOnFailure() {
        IllegalStateException failure = new IllegalStateException("업무 실패");
        doThrow(new IllegalStateException("락 해제 실패")).when(lock).unlock();

        assertThatThrownBy(() -> executor.execute(METHOD, KEY, WAIT, () -> { throw failure; })).isSameAs(failure);

        assertThat(active().activeTasks()).isZero();
        assertThat(hold().count()).isOne();
    }

    @Test
    @DisplayName("대기 시간 초과는 timeout, Redis 오류와 대기 중단은 error로 기록하고 hold는 기록하지 않는다")
    void recordsFailureOutcomes() throws InterruptedException {
        when(lock.tryLock(3000, TimeUnit.MILLISECONDS))
                .thenReturn(false)
                .thenThrow(new IllegalStateException("Redis 연결 실패"))
                .thenThrow(new InterruptedException());
        try {
            assertThatThrownBy(() -> executor.execute(METHOD, KEY, WAIT, () -> null))
                    .isExactlyInstanceOf(LockTimeoutException.class);
            assertThatThrownBy(() -> executor.execute(METHOD, KEY, WAIT, () -> null))
                    .isExactlyInstanceOf(LockAcquisitionException.class);
            assertThatThrownBy(() -> executor.execute(METHOD, KEY, WAIT, () -> null))
                    .isExactlyInstanceOf(LockAcquisitionException.class);
        } finally {
            Thread.interrupted();
        }

        assertWaits(0, 1, 2);
        assertThat(hold().count()).isZero();
        assertThat(active().activeTasks()).isZero();
    }

    @Test
    @DisplayName("리소스가 달라도 메서드가 같으면 지표가 늘어나지 않는다")
    void doesNotTagLockKey() {
        executor.execute(METHOD, "erp-inventory:lock:warehouse:1", WAIT, () -> null);
        int metersAfterFirstCall = registry.getMeters().size();

        for (int id = 2; id <= 20; id++) {
            executor.execute(METHOD, "erp-inventory:lock:warehouse:" + id, WAIT, () -> null);
        }

        assertThat(registry.getMeters()).hasSize(metersAfterFirstCall);
        assertWaits(20, 0, 0);
    }

    @Test
    @DisplayName("지표 기록이 실패해도 업무를 실행하고 락을 푼다")
    void ignoresMetricsFailure() {
        LockMetrics broken = mock(LockMetrics.class);
        doThrow(new IllegalStateException("지표 실패")).when(broken).recordWait(any(), any(), any());
        when(broken.startHold(any())).thenThrow(new IllegalStateException("지표 실패"));

        assertThat(new DistributedLockExecutor(client, broken).execute(METHOD, KEY, WAIT, () -> "ok")).isEqualTo("ok");
        verify(lock).unlock();
    }

    private void assertWaits(long acquired, long timeout, long error) {
        assertThat(waits(WaitOutcome.ACQUIRED)).isEqualTo(acquired);
        assertThat(waits(WaitOutcome.TIMEOUT)).isEqualTo(timeout);
        assertThat(waits(WaitOutcome.ERROR)).isEqualTo(error);
    }

    private long waits(WaitOutcome outcome) {
        return registry.get("erp.lock.wait").tag("method", METHOD).tag("outcome", outcome.name().toLowerCase())
                .timer().count();
    }

    private Timer hold() {
        return registry.get("erp.lock.hold").tag("method", METHOD).timer();
    }

    private LongTaskTimer active() {
        return registry.get("erp.lock.active").tag("method", METHOD).longTaskTimer();
    }
}
