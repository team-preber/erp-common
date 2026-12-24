package com.preber.erpcommon.kafka.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

class EventEnvelopeTest {

    private static final Instant OCCURRED_AT = Instant.parse("2026-12-22T02:00:00Z");
    private static final OffsetDateTime SEOUL_OCCURRED_AT = OffsetDateTime.parse("2026-12-22T11:00:00+09:00");
    private static final ItemPayload PAYLOAD = new ItemPayload(1001L, "엔진 오일 필터");
    private static final TypeReference<EventEnvelope<ItemPayload>> ITEM_ENVELOPE = new TypeReference<>() {
    };

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    private static EventEnvelope<ItemPayload> itemUpdated(Long aggregateVersion) {
        return EventEnvelope.event("ItemUpdated", 1, "Item", 1001L, aggregateVersion, PAYLOAD, OCCURRED_AT);
    }

    @Test
    @DisplayName("이벤트를 만들면 새 eventId와 EVENT 유형을 갖고 키는 aggregateType과 aggregateId를 합친 값이다")
    void createsEvent() {
        EventEnvelope<ItemPayload> envelope = itemUpdated(3L);

        assertThat(envelope.eventId()).isNotNull();
        assertThat(envelope.eventId()).isNotEqualTo(itemUpdated(3L).eventId());
        assertThat(envelope.messageType()).isEqualTo(MessageType.EVENT);
        assertThat(envelope.key()).isEqualTo("Item:1001");
        assertThat(envelope.aggregateVersion()).isEqualTo(3L);
        assertThat(envelope.correlationId()).isNull();
        assertThat(envelope.causationId()).isNull();
    }

    @Test
    @DisplayName("명령은 COMMAND 유형이고 aggregateVersion 없이 correlationId와 causationId를 담는다")
    void createsCommand() {
        UUID correlationId = UUID.randomUUID();
        UUID causationId = UUID.randomUUID();

        EventEnvelope<ItemPayload> command = EventEnvelope.command(
                "InboundRequested", 1, "PurchaseOrder", 2001L, PAYLOAD, OCCURRED_AT, correlationId, causationId);

        assertThat(command.messageType()).isEqualTo(MessageType.COMMAND);
        assertThat(command.aggregateVersion()).isNull();
        assertThat(command.correlationId()).isEqualTo(correlationId);
        assertThat(command.causationId()).isEqualTo(causationId);
        assertThat(command.key()).isEqualTo("PurchaseOrder:2001");
    }

    @Test
    @DisplayName("명령은 correlationId가 필수다")
    void commandRequiresCorrelationId() {
        assertThatThrownBy(() -> EventEnvelope.command(
                "InboundRequested", 1, "PurchaseOrder", 2001L, PAYLOAD, OCCURRED_AT, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    static Stream<Arguments> invalidValues() {
        UUID id = UUID.randomUUID();
        return Stream.of(
                Arguments.of("eventId null", (Supplier<Object>) () -> new EventEnvelope<>(
                        null, "ItemUpdated", 1, MessageType.EVENT, "Item", 1L, null, SEOUL_OCCURRED_AT, null, null,
                        PAYLOAD)),
                Arguments.of("eventType null", (Supplier<Object>) () -> new EventEnvelope<>(
                        id, null, 1, MessageType.EVENT, "Item", 1L, null, SEOUL_OCCURRED_AT, null, null, PAYLOAD)),
                Arguments.of("eventVersion 0", (Supplier<Object>) () -> new EventEnvelope<>(
                        id, "ItemUpdated", 0, MessageType.EVENT, "Item", 1L, null, SEOUL_OCCURRED_AT, null, null,
                        PAYLOAD)),
                Arguments.of("messageType null", (Supplier<Object>) () -> new EventEnvelope<>(
                        id, "ItemUpdated", 1, null, "Item", 1L, null, SEOUL_OCCURRED_AT, null, null, PAYLOAD)),
                Arguments.of("aggregateType 빈 문자열", (Supplier<Object>) () -> new EventEnvelope<>(
                        id, "ItemUpdated", 1, MessageType.EVENT, "", 1L, null, SEOUL_OCCURRED_AT, null, null, PAYLOAD)),
                Arguments.of("aggregateId null", (Supplier<Object>) () -> new EventEnvelope<>(
                        id, "ItemUpdated", 1, MessageType.EVENT, "Item", null, null, SEOUL_OCCURRED_AT, null, null,
                        PAYLOAD)),
                Arguments.of("occurredAt null", (Supplier<Object>) () -> new EventEnvelope<>(
                        id, "ItemUpdated", 1, MessageType.EVENT, "Item", 1L, null, null, null, null, PAYLOAD)),
                Arguments.of("payload null", (Supplier<Object>) () -> new EventEnvelope<>(
                        id, "ItemUpdated", 1, MessageType.EVENT, "Item", 1L, null, SEOUL_OCCURRED_AT, null, null, null)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidValues")
    @DisplayName("필수 값이 비었거나 eventVersion이 1 미만이면 만들 수 없다")
    void rejectsInvalidValues(String name, Supplier<Object> creation) {
        assertThatThrownBy(creation::get).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Item", "ITEM", "ITEM_UPDATED", "itemUpdated", "Item_Updated", "item-updated", "ITEMUpdated",
            "1ItemUpdated", " ItemUpdated", "Item Updated"})
    @DisplayName("eventType이 두 단어 이상의 파스칼 케이스가 아니면 만들 수 없다")
    void rejectsInvalidEventTypeFormat(String eventType) {
        assertThatThrownBy(() -> EventEnvelope.event(eventType, 1, "Item", 1L, null, PAYLOAD, OCCURRED_AT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("이름 오류 메시지는 eventType에만 두 단어 이상이어야 한다고 알려 준다")
    void explainsNameRule() {
        assertThatThrownBy(() -> EventEnvelope.event("Item", 1, "Item", 1L, null, PAYLOAD, OCCURRED_AT))
                .hasMessage("eventType은 두 단어 이상의 파스칼 케이스, 100자 이하여야 합니다: Item");
        assertThatThrownBy(() -> EventEnvelope.event("ItemUpdated", 1, "item", 1L, null, PAYLOAD, OCCURRED_AT))
                .hasMessage("aggregateType은 파스칼 케이스, 100자 이하여야 합니다: item");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"item", "ITEM", "purchaseOrder", "Purchase_Order", "purchase-order", "PURCHASE_ORDER"})
    @DisplayName("aggregateType이 파스칼 케이스가 아니면 만들 수 없다")
    void rejectsInvalidAggregateTypeFormat(String aggregateType) {
        assertThatThrownBy(() -> EventEnvelope.event("ItemUpdated", 1, aggregateType, 1L, null, PAYLOAD,
                OCCURRED_AT)).isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Item", "PurchaseOrder", "SalesOrder2"})
    @DisplayName("aggregateType은 한 단어 이상의 파스칼 케이스면 된다")
    void acceptsAggregateTypes(String aggregateType) {
        assertThatCode(() -> EventEnvelope.event("ItemUpdated", 1, aggregateType, 1L, null, PAYLOAD, OCCURRED_AT))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("eventType과 aggregateType은 100자까지 허용한다")
    void limitsNameLength() {
        String maxName = "AaB" + "b".repeat(97);
        String tooLongName = "AaB" + "b".repeat(98);

        assertThat(maxName).hasSize(EventEnvelope.MAX_NAME_LENGTH);
        assertThatCode(() -> EventEnvelope.event(maxName, 1, maxName, 1L, null, PAYLOAD, OCCURRED_AT))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> EventEnvelope.event(tooLongName, 1, "Item", 1L, null, PAYLOAD, OCCURRED_AT))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> EventEnvelope.event("ItemUpdated", 1, tooLongName, 1L, null, PAYLOAD,
                OCCURRED_AT)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("JSON은 설계안 필드 이름을 쓰고 occurredAt은 서울 시각 ISO 문자열이며 key는 쓰지 않는다")
    void serializesWithSpecFieldNames() {
        JsonNode json = jsonMapper.readTree(jsonMapper.writeValueAsBytes(itemUpdated(3L)));

        assertThat(Set.copyOf(json.propertyNames())).containsExactlyInAnyOrder(
                "eventId", "eventType", "eventVersion", "messageType", "aggregateType", "aggregateId",
                "aggregateVersion", "occurredAt", "payload");
        assertThat(json.get("occurredAt").asString()).isEqualTo("2026-12-22T11:00:00+09:00");
        assertThat(json.get("messageType").asString()).isEqualTo("EVENT");
        assertThat(json.get("aggregateId").asLong()).isEqualTo(1001L);
    }

    @Test
    @DisplayName("값이 없는 선택 필드는 JSON에 쓰지 않는다")
    void omitsNullOptionalFields() {
        JsonNode json = jsonMapper.readTree(jsonMapper.writeValueAsBytes(itemUpdated(null)));

        assertThat(json.has("aggregateVersion")).isFalse();
        assertThat(json.has("correlationId")).isFalse();
        assertThat(json.has("causationId")).isFalse();
        assertThat(json.get("messageType").asString()).isEqualTo("EVENT");
    }

    @Test
    @DisplayName("선택 필드가 null인 이벤트도 서울 시각까지 같은 값으로 되읽는다")
    void roundTripsWithNullOptionalFields() {
        EventEnvelope<ItemPayload> envelope = itemUpdated(null);

        EventEnvelope<ItemPayload> read = jsonMapper.readValue(jsonMapper.writeValueAsBytes(envelope), ITEM_ENVELOPE);

        assertThat(read).isEqualTo(envelope);
        assertThat(read.occurredAt()).isEqualTo(SEOUL_OCCURRED_AT);
        assertThat(read.payload()).isInstanceOf(ItemPayload.class);
    }

    @Test
    @DisplayName("모르는 필드가 있어도 읽는다")
    void ignoresUnknownFields() {
        ObjectNode json = (ObjectNode) jsonMapper.readTree(jsonMapper.writeValueAsBytes(itemUpdated(3L)));
        json.put("tenantId", "x");
        ((ObjectNode) json.get("payload")).put("newField", 1);

        EventEnvelope<ItemPayload> read = jsonMapper.readValue(jsonMapper.writeValueAsBytes(json), ITEM_ENVELOPE);

        assertThat(read.payload().itemId()).isEqualTo(1001L);
    }

    @Test
    @DisplayName("payload를 JsonNode로 받아도 JSON null은 거부하고 빈 객체는 읽는다")
    void rejectsJsonNullPayload() {
        TypeReference<EventEnvelope<JsonNode>> jsonEnvelope = new TypeReference<>() {
        };
        ObjectNode json = (ObjectNode) jsonMapper.readTree(jsonMapper.writeValueAsBytes(itemUpdated(3L)));

        byte[] emptyPayload = jsonMapper.writeValueAsBytes(json.set("payload", jsonMapper.createObjectNode()));
        assertThat(jsonMapper.readValue(emptyPayload, jsonEnvelope).payload().isEmpty()).isTrue();

        byte[] nullPayload = jsonMapper.writeValueAsBytes(json.putNull("payload"));
        assertThatThrownBy(() -> jsonMapper.readValue(nullPayload, jsonEnvelope))
                .hasMessageContaining("payload는 필수입니다.");
    }

    @Test
    @DisplayName("발생 시각은 서울 시각(+09:00)으로 담는다")
    void storesOccurredAtInSeoulOffset() {
        EventEnvelope<ItemPayload> envelope = itemUpdated(3L);

        assertThat(envelope.occurredAt()).isEqualTo(SEOUL_OCCURRED_AT);
        assertThat(envelope.occurredAt().getOffset()).isEqualTo(ZoneOffset.ofHours(9));
    }

    @Test
    @DisplayName("명령에 대한 결과 이벤트는 correlationId와 대상을 이어받고 causationId는 명령의 eventId다")
    void repliesToCommand() {
        UUID sagaId = UUID.randomUUID();
        EventEnvelope<ItemPayload> command = EventEnvelope.command(
                "OutboundRequested", 1, "SalesOrder", 3001L, PAYLOAD, OCCURRED_AT, sagaId, null);

        EventEnvelope<String> reply = EventEnvelope.replyTo(
                command, "OutboundCompleted", 1, "출고 완료", Instant.parse("2026-12-22T02:00:05Z"));

        assertThat(reply.eventId()).isNotEqualTo(command.eventId());
        assertThat(reply.messageType()).isEqualTo(MessageType.EVENT);
        assertThat(reply.eventType()).isEqualTo("OutboundCompleted");
        assertThat(reply.aggregateType()).isEqualTo("SalesOrder");
        assertThat(reply.aggregateId()).isEqualTo(3001L);
        assertThat(reply.aggregateVersion()).isNull();
        assertThat(reply.correlationId()).isEqualTo(sagaId);
        assertThat(reply.causationId()).isEqualTo(command.eventId());
        assertThat(reply.key()).isEqualTo(command.key());
        assertThat(reply.payload()).isEqualTo("출고 완료");
    }

    @Test
    @DisplayName("명령이 아닌 메시지에는 결과 이벤트를 만들 수 없다")
    void repliesOnlyToCommand() {
        assertThatThrownBy(() -> EventEnvelope.replyTo(itemUpdated(3L), "ItemSynced", 1, PAYLOAD, OCCURRED_AT))
                .isInstanceOf(IllegalArgumentException.class);
    }

    record ItemPayload(Long itemId, String itemName) {
    }
}
