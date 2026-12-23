package com.preber.erpcommon.testapp.flow;

import com.preber.erpcommon.inbox.InboxProcessor;
import com.preber.erpcommon.kafka.event.EventEnvelope;
import com.preber.erpcommon.outbox.OutboxEventWriter;
import com.preber.erpcommon.testapp.flow.ReceivingFlowApplication.InboundRequested;
import com.preber.erpcommon.testapp.flow.ReceivingFlowApplication.InboundResult;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class InventoryParticipant {

    public static final long UNKNOWN_WAREHOUSE = 999L;

    public final AtomicInteger handledCommands = new AtomicInteger();

    private final InboxProcessor inbox;
    private final OutboxEventWriter outbox;
    private final JdbcTemplate jdbc;

    InventoryParticipant(InboxProcessor inbox, OutboxEventWriter outbox, JdbcTemplate jdbc) {
        this.inbox = inbox;
        this.outbox = outbox;
        this.jdbc = jdbc;
    }

    @KafkaListener(topics = ReceivingFlowApplication.COMMANDS, groupId = "erp-inventory.inbound")
    void onCommand(EventEnvelope<InboundRequested> command) {
        InboundRequested request = command.payload();
        inbox.process("erp-inventory.inbound", command, () -> {
            jdbc.update("INSERT INTO test_stock_movements VALUES (?, ?, ?)", request.purchaseOrderId(),
                    request.warehouseId(), request.quantity());
            if (request.warehouseId() == UNKNOWN_WAREHOUSE) {
                throw new InboundRejectedException("창고가 없습니다.");
            }
            reply(command, "INBOUND_COMPLETED", null);
        }, InboundRejectedException.class, rejection -> reply(command, "INBOUND_FAILED", rejection.getMessage()));
        handledCommands.incrementAndGet();
    }

    private void reply(EventEnvelope<InboundRequested> command, String eventType, String reason) {
        outbox.write(ReceivingFlowApplication.REPLIES, EventEnvelope.replyTo(command, eventType, 1,
                new InboundResult(command.payload().purchaseOrderId(), reason), Instant.now()));
    }

    static class InboundRejectedException extends RuntimeException {
        InboundRejectedException(String message) {
            super(message);
        }
    }
}
