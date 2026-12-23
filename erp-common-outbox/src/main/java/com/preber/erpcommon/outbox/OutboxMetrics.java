package com.preber.erpcommon.outbox;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;

/**
 * Outbox 메트릭. 현황은 수집할 때마다 DB를 조회하지 않고 refresh로 갱신한 마지막 값을 보여 준다.
 */
public class OutboxMetrics implements OutboxRelayObserver {

    private final OutboxStore store;
    private final Counter published;
    private final Counter retried;
    private final Counter failed;
    private final Counter leaseExpired;

    private volatile OutboxBacklog backlog = new OutboxBacklog(0, 0, Duration.ZERO);

    public OutboxMetrics(OutboxStore store, MeterRegistry registry) {
        this.store = store;
        this.published = publishCounter(registry, "published");
        this.retried = publishCounter(registry, "retry");
        this.failed = publishCounter(registry, "failed");
        this.leaseExpired = registry.counter("erp.outbox.lease.expired");
        Gauge.builder("erp.outbox.pending", this, metrics -> metrics.backlog.pending())
                .description("발행 대기 중인 메시지 수").register(registry);
        Gauge.builder("erp.outbox.failed", this, metrics -> metrics.backlog.failed())
                .description("발행을 포기해 확인이 필요한 메시지 수").register(registry);
        Gauge.builder("erp.outbox.oldest.pending.age", this, metrics -> metrics.backlog.oldestPendingAge().toSeconds())
                .description("가장 오래된 대기 메시지의 경과 시간").baseUnit("seconds").register(registry);
    }

    public void refresh() {
        backlog = store.backlog();
    }

    @Override
    public void published() {
        published.increment();
    }

    @Override
    public void retried() {
        retried.increment();
    }

    @Override
    public void failed() {
        failed.increment();
    }

    @Override
    public void leaseExpired(int count) {
        leaseExpired.increment(count);
    }

    private static Counter publishCounter(MeterRegistry registry, String result) {
        return registry.counter("erp.outbox.publish", "result", result);
    }
}
