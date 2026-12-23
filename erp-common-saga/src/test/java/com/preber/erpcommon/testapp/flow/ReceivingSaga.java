package com.preber.erpcommon.testapp.flow;

import com.preber.erpcommon.inbox.InboxProcessor;
import com.preber.erpcommon.kafka.event.EventEnvelope;
import com.preber.erpcommon.outbox.OutboxEventWriter;
import com.preber.erpcommon.saga.SagaInstance;
import com.preber.erpcommon.saga.SagaManager;
import com.preber.erpcommon.saga.SagaStart;
import com.preber.erpcommon.testapp.flow.ReceivingFlowApplication.InboundRequested;
import com.preber.erpcommon.testapp.flow.ReceivingFlowApplication.InboundResult;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class ReceivingSaga {

    private final AtomicInteger handledResults = new AtomicInteger();
    private final AtomicInteger failuresLeft = new AtomicInteger();

    private final SagaManager sagas;
    private final OutboxEventWriter outbox;
    private final InboxProcessor inbox;
    private final JdbcTemplate jdbc;

    ReceivingSaga(SagaManager sagas, OutboxEventWriter outbox, InboxProcessor inbox, JdbcTemplate jdbc) {
        this.sagas = sagas;
        this.outbox = outbox;
        this.inbox = inbox;
        this.jdbc = jdbc;
    }

    // @Transactional 프록시를 거쳐도 값을 읽을 수 있도록 필드 대신 메서드로 연다.
    public int handledResults() {
        return handledResults.get();
    }

    public int failuresLeft() {
        return failuresLeft.get();
    }

    // 다음 결과 처리를 이 횟수만큼 실패시킨다.
    public void failNextResults(int count) {
        failuresLeft.set(count);
    }

    @Transactional
    public UUID start(long purchaseOrderId, long warehouseId, int quantity) {
        jdbc.update("INSERT INTO test_purchase_orders VALUES (?, ?, ?, 'RECEIVING')", purchaseOrderId, warehouseId,
                quantity);
        SagaInstance saga = sagas.start(new SagaStart("PURCHASE_ORDER_RECEIVING", "PURCHASE_ORDER", purchaseOrderId,
                "WAITING_INVENTORY_INBOUND", null, Duration.ofMinutes(5)));
        outbox.write(ReceivingFlowApplication.COMMANDS, EventEnvelope.command("INBOUND_REQUESTED", 1,
                "PURCHASE_ORDER", purchaseOrderId, new InboundRequested(purchaseOrderId, warehouseId, quantity),
                Instant.now(), saga.getSagaId(), null));
        return saga.getSagaId();
    }

    @KafkaListener(topics = ReceivingFlowApplication.REPLIES, groupId = "erp-procurement.receiving")
    void onResult(EventEnvelope<InboundResult> result) {
        inbox.process("erp-procurement.receiving", result, () -> sagas.find(result.correlationId())
                .filter(SagaInstance::isActive)
                .ifPresent(saga -> finish(saga, result)));
        handledResults.incrementAndGet();
    }

    private void finish(SagaInstance saga, EventEnvelope<InboundResult> result) {
        boolean completed = result.eventType().equals("INBOUND_COMPLETED");
        jdbc.update("UPDATE test_purchase_orders SET status = ? WHERE id = ?",
                completed ? "RECEIVED" : "CONFIRMED", saga.getAggregateId());
        if (completed) {
            sagas.complete(saga);
        } else {
            sagas.fail(saga, result.payload().reason());
        }
        if (failuresLeft.getAndUpdate(left -> Math.max(0, left - 1)) > 0) {
            throw new IllegalStateException("Procurement DB 일시 장애");
        }
    }
}
