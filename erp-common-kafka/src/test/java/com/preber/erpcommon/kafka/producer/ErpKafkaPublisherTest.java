package com.preber.erpcommon.kafka.producer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.preber.erpcommon.kafka.event.EventEnvelope;
import com.preber.erpcommon.kafka.event.EventHeaders;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

class ErpKafkaPublisherTest {

    @Test
    @DisplayName("이벤트를 JSON 바이트로 발행하고 브로커 발행 Future를 그대로 반환한다")
    @SuppressWarnings("unchecked")
    void publishesJsonBytes() {
        KafkaTemplate<String, byte[]> template = mock(KafkaTemplate.class);
        JsonMapper mapper = JsonMapper.builder().build();
        CompletableFuture<SendResult<String, byte[]>> future = new CompletableFuture<>();
        when(template.send(eq("item.updated"), eq("1"), any(byte[].class))).thenReturn(future);
        ErpKafkaPublisher publisher = new ErpKafkaPublisher(template, mapper);
        ItemEvent event = new ItemEvent(1L, "필터");

        assertThat(publisher.publish("item.updated", "1", event)).isSameAs(future);
        ArgumentCaptor<byte[]> captor = ArgumentCaptor.forClass(byte[].class);
        verify(template).send(eq("item.updated"), eq("1"), captor.capture());
        assertThat(mapper.readValue(captor.getValue(), ItemEvent.class)).isEqualTo(event);
    }

    @Test
    @DisplayName("Envelope는 aggregateType과 aggregateId를 합쳐 키로, eventId와 eventType을 헤더로 발행한다")
    @SuppressWarnings("unchecked")
    void usesAggregateIdAsKeyAndAddsHeaders() {
        KafkaTemplate<String, byte[]> template = mock(KafkaTemplate.class);
        JsonMapper mapper = JsonMapper.builder().build();
        CompletableFuture<SendResult<String, byte[]>> future = new CompletableFuture<>();
        when(template.send(any(ProducerRecord.class))).thenReturn(future);
        ErpKafkaPublisher publisher = new ErpKafkaPublisher(template, mapper);
        EventEnvelope<ItemEvent> envelope = EventEnvelope.event(
                "ItemUpdated", 1, "Item", 1001L, 3L, new ItemEvent(1001L, "필터"),
                Instant.parse("2026-12-22T02:00:00Z"));

        assertThat(publisher.publish("erp.item.events", envelope)).isSameAs(future);

        ArgumentCaptor<ProducerRecord<String, byte[]>> captor = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(template).send(captor.capture());
        ProducerRecord<String, byte[]> record = captor.getValue();
        assertThat(record.topic()).isEqualTo("erp.item.events");
        assertThat(record.partition()).isNull();
        assertThat(record.key()).isEqualTo("Item:1001");
        assertThat(new String(record.headers().lastHeader(EventHeaders.EVENT_ID).value(), StandardCharsets.UTF_8))
                .isEqualTo(envelope.eventId().toString());
        assertThat(new String(record.headers().lastHeader(EventHeaders.EVENT_TYPE).value(), StandardCharsets.UTF_8))
                .isEqualTo("ItemUpdated");
        assertThat(mapper.readValue(record.value(), new TypeReference<EventEnvelope<ItemEvent>>() {
        })).isEqualTo(envelope);
    }

    record ItemEvent(Long itemId, String name) {
    }
}
