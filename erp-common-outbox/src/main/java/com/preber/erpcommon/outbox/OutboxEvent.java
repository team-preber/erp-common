package com.preber.erpcommon.outbox;

import com.preber.erpcommon.kafka.event.EventEnvelope;
import com.preber.erpcommon.kafka.event.MessageType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import tools.jackson.databind.util.RawValue;

/**
 * 발행할 메시지 한 건. 도메인 변경과 같은 트랜잭션에서 저장하고, 발행 상태는 이 클래스의 메서드로만 바꾼다.
 */
@Entity
@Table(name = "outbox_events")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OutboxEvent {

    private static final int MAX_ERROR_LENGTH = 2000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(updatable = false)
    private UUID eventId;

    @Column(updatable = false)
    private String aggregateType;

    @Column(updatable = false)
    private Long aggregateId;

    @Column(updatable = false)
    private Long aggregateVersion;

    @Column(updatable = false)
    private String eventType;

    @Column(updatable = false)
    private int eventVersion;

    @Column(updatable = false)
    private String topic;

    @Enumerated(EnumType.STRING)
    @Column(updatable = false)
    private MessageType messageType;

    @Column(updatable = false)
    private UUID correlationId;

    @Column(updatable = false)
    private UUID causationId;

    // 업무 데이터의 JSON 문자열. 객체로 바꾸지 않아 숫자의 자릿수가 그대로 남는다.
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(updatable = false)
    private String payload;

    @Enumerated(EnumType.STRING)
    private OutboxStatus status;

    private int attemptCount;

    private Instant nextRetryAt;

    private UUID processingToken;

    private Instant lockedUntil;

    private String lastError;

    // Envelope의 occurredAt
    @Column(updatable = false)
    private Instant createdAt;

    private Instant publishedAt;

    static OutboxEvent pending(String topic, EventEnvelope<?> envelope, String payload, Instant now) {
        OutboxEvent event = new OutboxEvent();
        event.eventId = envelope.eventId();
        event.aggregateType = envelope.aggregateType();
        event.aggregateId = envelope.aggregateId();
        event.aggregateVersion = envelope.aggregateVersion();
        event.eventType = envelope.eventType();
        event.eventVersion = envelope.eventVersion();
        event.topic = topic;
        event.messageType = envelope.messageType();
        event.correlationId = envelope.correlationId();
        event.causationId = envelope.causationId();
        event.payload = payload;
        event.status = OutboxStatus.PENDING;
        event.nextRetryAt = now;
        event.createdAt = envelope.occurredAt().toInstant();
        return event;
    }

    void claim(UUID token, Instant leaseUntil) {
        requireStatus(OutboxStatus.PENDING);
        status = OutboxStatus.PROCESSING;
        attemptCount++;
        processingToken = token;
        lockedUntil = leaseUntil;
    }

    void markPublished(Instant now) {
        release(OutboxStatus.PUBLISHED);
        publishedAt = now;
    }

    void scheduleRetry(Instant retryAt, String error) {
        release(OutboxStatus.PENDING);
        nextRetryAt = retryAt;
        lastError = truncate(error);
    }

    // 보내지 않은 메시지를 선점하기 전 상태로 되돌린다.
    void releaseUnsent() {
        release(OutboxStatus.PENDING);
        attemptCount--;
    }

    void markFailed(String error) {
        release(OutboxStatus.FAILED);
        lastError = truncate(error);
    }

    // 선점한 인스턴스가 결과를 남기지 못하고 멈췄을 때. 이미 발행됐을 수도 있어 중복은 소비자가 거른다.
    void recover(int maxAttempts, Instant now) {
        String error = "선점 시간이 지나도록 발행 결과가 기록되지 않았습니다.";
        if (attemptCount >= maxAttempts) {
            markFailed(error);
        } else {
            scheduleRetry(now, error);
        }
    }

    void requeue(Instant now) {
        requireStatus(OutboxStatus.FAILED);
        status = OutboxStatus.PENDING;
        attemptCount = 0;
        nextRetryAt = now;
    }

    // payload는 저장된 JSON을 그대로 넣는다.
    EventEnvelope<RawValue> toEnvelope() {
        return new EventEnvelope<>(eventId, eventType, eventVersion, messageType, aggregateType, aggregateId,
                aggregateVersion, createdAt.atZone(EventEnvelope.BUSINESS_ZONE).toOffsetDateTime(), correlationId,
                causationId, new RawValue(payload));
    }

    private void release(OutboxStatus next) {
        requireStatus(OutboxStatus.PROCESSING);
        status = next;
        processingToken = null;
        lockedUntil = null;
    }

    private void requireStatus(OutboxStatus expected) {
        if (status != expected) {
            throw new IllegalStateException("Outbox 상태가 " + expected + "가 아닙니다: " + status);
        }
    }

    private static String truncate(String error) {
        return error.length() <= MAX_ERROR_LENGTH ? error : error.substring(0, MAX_ERROR_LENGTH);
    }
}
