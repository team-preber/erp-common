package com.preber.erpcommon.outbox;

import com.preber.erpcommon.kafka.event.EventEnvelope;
import java.time.Instant;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

// Outbox 행을 준비하고 상태를 직접 바꾸는 테스트 도구
final class OutboxTestData {

    private final OutboxEventWriter writer;
    private final TransactionTemplate transaction;
    private final JdbcTemplate jdbc;

    OutboxTestData(OutboxEventWriter writer, TransactionTemplate transaction, JdbcTemplate jdbc) {
        this.writer = writer;
        this.transaction = transaction;
        this.jdbc = jdbc;
    }

    void clear() {
        jdbc.execute("TRUNCATE outbox_events");
    }

    EventEnvelope<Object> save(String topic, long aggregateId) {
        return save(topic, aggregateId, Map.of("itemId", aggregateId));
    }

    EventEnvelope<Object> save(String topic, long aggregateId, Object payload) {
        EventEnvelope<Object> envelope = EventEnvelope.event(
                "ITEM_UPDATED", 1, "ITEM", aggregateId, 3L, payload, Instant.parse("2026-12-22T02:00:00Z"));
        transaction.executeWithoutResult(status -> writer.write(topic, envelope));
        return envelope;
    }

    // set 예: "attempt_count = 9"
    void update(EventEnvelope<?> envelope, String set) {
        jdbc.update("UPDATE outbox_events SET " + set + " WHERE event_id = ?", envelope.eventId());
    }

    void expireLease(EventEnvelope<?> envelope) {
        update(envelope, "locked_until = NOW() - INTERVAL '1 second'");
    }

    Map<String, Object> row(EventEnvelope<?> envelope) {
        return jdbc.queryForMap("SELECT * FROM outbox_events WHERE event_id = ?", envelope.eventId());
    }

    String status(EventEnvelope<?> envelope) {
        return (String) row(envelope).get("status");
    }
}
