package com.preber.erpcommon.kafka.event;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.UUID;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;

/**
 * 서비스 간 Kafka 메시지의 공통 형식. 업무 데이터는 payload에, 추적과 중복 처리용 정보는 바깥에 둔다.
 * 소비자는 eventId로 같은 메시지를 거르고(Inbox), aggregateVersion으로 오래된 상태 이벤트를 버린다.
 * 모르는 필드는 무시해, 필드를 더한 새 버전을 옛 소비자도 읽을 수 있게 한다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record EventEnvelope<T>(
        UUID eventId,
        String eventType,
        int eventVersion,
        MessageType messageType,
        String aggregateType,
        Long aggregateId,
        Long aggregateVersion,
        // 읽을 때 UTC로 바꾸지 않아 보낸 쪽의 +09:00이 그대로 남는다.
        @JsonFormat(without = JsonFormat.Feature.ADJUST_DATES_TO_CONTEXT_TIME_ZONE)
        OffsetDateTime occurredAt,
        UUID correlationId,
        UUID causationId,
        T payload
) {

    // Outbox의 event_type, aggregate_type 컬럼(VARCHAR(100))에 들어가야 한다.
    public static final int MAX_NAME_LENGTH = 100;

    // ERP 업무 시간대. 발생 시각을 설계안 예시처럼 서울 시각(+09:00)으로 담는다.
    public static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Seoul");

    // eventType은 {대상}{동작}처럼 두 단어 이상, aggregateType은 한 단어도 된다.
    private static final Pattern EVENT_TYPE = Pattern.compile("([A-Z][a-z0-9]+){2,}");
    private static final Pattern AGGREGATE_TYPE = Pattern.compile("([A-Z][a-z0-9]+)+");

    public EventEnvelope {
        require(eventId != null, "eventId는 필수입니다.");
        requireName(eventType, EVENT_TYPE, "eventType은 두 단어 이상의");
        require(eventVersion >= 1, "eventVersion은 1 이상이어야 합니다.");
        require(messageType != null, "messageType은 필수입니다.");
        requireName(aggregateType, AGGREGATE_TYPE, "aggregateType은");
        require(aggregateId != null, "aggregateId는 필수입니다.");
        require(occurredAt != null, "occurredAt은 필수입니다.");
        require(messageType != MessageType.COMMAND || correlationId != null, "명령은 correlationId가 필수입니다.");
        // payload를 JsonNode로 읽으면 JSON null이 Java null이 아닌 NullNode로 들어온다.
        require(payload != null && !(payload instanceof JsonNode node && node.isNull()), "payload는 필수입니다.");
    }

    public static <T> EventEnvelope<T> event(String eventType, int eventVersion, String aggregateType,
                                             Long aggregateId, Long aggregateVersion, T payload,
                                             Instant occurredAt) {
        return new EventEnvelope<>(UUID.randomUUID(), eventType, eventVersion, MessageType.EVENT, aggregateType,
                aggregateId, aggregateVersion, seoul(occurredAt), null, null, payload);
    }

    public static <T> EventEnvelope<T> command(String eventType, int eventVersion, String aggregateType,
                                               Long aggregateId, T payload, Instant occurredAt,
                                               UUID correlationId, UUID causationId) {
        return new EventEnvelope<>(UUID.randomUUID(), eventType, eventVersion, MessageType.COMMAND, aggregateType,
                aggregateId, null, seoul(occurredAt), correlationId, causationId, payload);
    }

    // 명령을 처리한 결과 이벤트. 명령의 대상과 correlationId를 이어받아 Orchestrator가 자기 Saga를 찾게 한다.
    public static <T> EventEnvelope<T> replyTo(EventEnvelope<?> command, String eventType, int eventVersion,
                                               T payload, Instant occurredAt) {
        require(command != null && command.messageType() == MessageType.COMMAND, "명령에만 결과 이벤트를 만들 수 있습니다.");
        return new EventEnvelope<>(UUID.randomUUID(), eventType, eventVersion, MessageType.EVENT,
                command.aggregateType(), command.aggregateId(), null, seoul(occurredAt),
                command.correlationId(), command.eventId(), payload);
    }

    // 같은 대상의 메시지는 같은 파티션에 들어간다. 종류가 다른 대상은 ID가 같아도 키가 겹치지 않는다.
    @JsonIgnore
    public String key() {
        return aggregateType + ":" + aggregateId;
    }

    private static OffsetDateTime seoul(Instant instant) {
        require(instant != null, "occurredAt은 필수입니다.");
        return instant.atZone(BUSINESS_ZONE).toOffsetDateTime();
    }

    private static void requireName(String value, Pattern pattern, String subject) {
        require(value != null && value.length() <= MAX_NAME_LENGTH && pattern.matcher(value).matches(),
                subject + " 파스칼 케이스, " + MAX_NAME_LENGTH + "자 이하여야 합니다: " + value);
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalArgumentException(message);
        }
    }
}
