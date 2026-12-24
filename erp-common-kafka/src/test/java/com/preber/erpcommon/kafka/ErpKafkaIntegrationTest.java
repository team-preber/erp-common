package com.preber.erpcommon.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.preber.erpcommon.kafka.event.EventEnvelope;
import com.preber.erpcommon.kafka.producer.ErpKafkaPublisher;
import com.preber.erpcommon.kafka.support.KafkaTestApplication;
import com.preber.erpcommon.kafka.support.KafkaTestApplication.ItemEvent;
import com.preber.erpcommon.kafka.support.KafkaTestApplication.OrderEvent;
import com.preber.erpcommon.kafka.support.KafkaTestApplication.TestListeners;
import com.preber.erpcommon.testsupport.container.EnableKafkaTestContainer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.kafka.support.SendResult;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(classes = KafkaTestApplication.class)
@EnableKafkaTestContainer
class ErpKafkaIntegrationTest {

    private static final ItemEvent EVENT = new ItemEvent(
            1L, "엔진오일", List.of("엔진", "오일"), Instant.parse("2026-12-20T00:00:00Z"));

    @Autowired
    private ErpKafkaPublisher publisher;

    @Autowired
    private KafkaTemplate<String, byte[]> kafkaTemplate;

    @Autowired
    private ConsumerFactory<String, byte[]> consumerFactory;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private TestListeners listeners;

    @Test
    @DisplayName("서로 다른 이벤트를 각각의 리스너 파라미터 타입으로 변환하고 오프셋을 커밋한다")
    void roundTripsDifferentEventTypes() throws Exception {
        OrderEvent order = new OrderEvent(1L, 5L);
        SendResult<String, byte[]> itemResult = publisher.publish(KafkaTestApplication.ITEM_TOPIC, "1", EVENT)
                .get(10, TimeUnit.SECONDS);
        publisher.publish(KafkaTestApplication.ORDER_TOPIC, "1", order).get(10, TimeUnit.SECONDS);

        assertThat(itemResult.getProducerRecord().headers().lastHeader("__TypeId__")).isNull();
        assertThat(listeners.received.poll(30, TimeUnit.SECONDS)).isEqualTo(EVENT);
        assertThat(listeners.orders.poll(30, TimeUnit.SECONDS)).isEqualTo(order);

        TopicPartition partition = new TopicPartition(KafkaTestApplication.ITEM_TOPIC, 0);
        assertCommitted("erp-test-item", partition, itemResult.getRecordMetadata().offset() + 1);
    }

    @Test
    @DisplayName("세 번 재시도해도 실패하면 같은 파티션의 DLT로 원본 바이트를 보낸다")
    void sendsFailedMessageToDeadLetterTopic() throws Exception {
        byte[] payload = jsonMapper.writeValueAsBytes(EVENT);
        SendResult<String, byte[]> result = kafkaTemplate.send(KafkaTestApplication.FAILING_TOPIC, 2, "1", payload)
                .get(10, TimeUnit.SECONDS);

        ConsumerRecord<String, byte[]> deadLetter = pollOne(KafkaTestApplication.FAILING_TOPIC + "-dlt", 2);

        assertThat(deadLetter.key()).isEqualTo("1");
        assertThat(deadLetter.partition()).isEqualTo(2);
        assertThat(deadLetter.value()).isEqualTo(payload);
        assertThat(deadLetter.headers().lastHeader(KafkaHeaders.DLT_EXCEPTION_MESSAGE)).isNotNull();
        assertThat(listeners.failedAttempts).containsExactly(EVENT, EVENT, EVENT, EVENT);
        assertCommitted("erp-test-failing", new TopicPartition(KafkaTestApplication.FAILING_TOPIC, 2),
                result.getRecordMetadata().offset() + 1);
    }

    @Test
    @DisplayName("DLT의 파티션이 원본보다 적어도 실패한 메시지를 보내고 다음 메시지를 처리한다")
    void sendsToDeadLetterTopicWithFewerPartitions() throws Exception {
        byte[] payload = jsonMapper.writeValueAsBytes(EVENT);
        kafkaTemplate.send(KafkaTestApplication.FEWER_DLT_TOPIC, 2, "1", payload).get(10, TimeUnit.SECONDS);
        SendResult<String, byte[]> next = kafkaTemplate
                .send(KafkaTestApplication.FEWER_DLT_TOPIC, 2, "2", payload).get(10, TimeUnit.SECONDS);

        assertThat(pollOne(KafkaTestApplication.FEWER_DLT_TOPIC + "-dlt", 0).key()).isEqualTo("1");
        assertCommitted("erp-test-fewer-dlt", new TopicPartition(KafkaTestApplication.FEWER_DLT_TOPIC, 2),
                next.getRecordMetadata().offset() + 1);
    }

    @Test
    @DisplayName("JSON 변환 실패 시 리스너를 실행하지 않고 원본 바이트를 DLT로 보낸다")
    void preservesRawBytesOnConversionFailure() throws Exception {
        byte[] malformed = {(byte) 0xff, 0, 1};
        kafkaTemplate.send(KafkaTestApplication.MALFORMED_TOPIC, "3", malformed).get(10, TimeUnit.SECONDS);

        ConsumerRecord<String, byte[]> deadLetter = pollOne(KafkaTestApplication.MALFORMED_TOPIC + "-dlt", 0);

        assertThat(deadLetter.key()).isEqualTo("3");
        assertThat(deadLetter.value()).isEqualTo(malformed);
        assertThat(deadLetter.headers().lastHeader(KafkaHeaders.DLT_EXCEPTION_MESSAGE)).isNotNull();
        assertThat(listeners.malformedAttempts).isEmpty();
    }

    @Test
    @DisplayName("리스너는 Envelope의 payload를 선언한 타입으로 받고 헤더도 읽는다")
    void deliversTypedPayloadToListener() throws Exception {
        EventEnvelope<ItemEvent> envelope = EventEnvelope.event(
                "ItemUpdated", 1, "Item", 1L, 1L, EVENT, Instant.parse("2026-12-22T02:00:00Z"));

        publisher.publish(KafkaTestApplication.ENVELOPE_TOPIC, envelope).get(10, TimeUnit.SECONDS);

        EventEnvelope<ItemEvent> received = listeners.envelopes.poll(30, TimeUnit.SECONDS);
        assertThat(received).isEqualTo(envelope);
        assertThat(received.payload()).isInstanceOf(ItemEvent.class);
        assertThat(listeners.envelopeEventTypes.poll(5, TimeUnit.SECONDS)).isEqualTo("ItemUpdated");
    }

    @Test
    @DisplayName("같은 aggregateId의 이벤트는 같은 파티션에 기록된다")
    void samePartitionForSameAggregate() throws Exception {
        Instant now = Instant.parse("2026-12-22T02:00:00Z");
        SendResult<String, byte[]> first = publisher.publish(KafkaTestApplication.PARTITION_TOPIC,
                EventEnvelope.event("ItemUpdated", 1, "Item", 7L, 1L, EVENT, now)).get(10, TimeUnit.SECONDS);
        SendResult<String, byte[]> second = publisher.publish(KafkaTestApplication.PARTITION_TOPIC,
                EventEnvelope.event("ItemUpdated", 1, "Item", 7L, 2L, EVENT, now)).get(10, TimeUnit.SECONDS);

        assertThat(first.getProducerRecord().key()).isEqualTo("Item:7");
        assertThat(second.getRecordMetadata().partition()).isEqualTo(first.getRecordMetadata().partition());
    }

    @Test
    @DisplayName("필수 필드가 없는 Envelope JSON은 리스너를 실행하지 않고 DLT로 원본 바이트를 보낸다")
    void sendsEnvelopeWithoutRequiredFieldsToDeadLetterTopic() throws Exception {
        byte[] invalid = "{\"payload\":{\"itemId\":1}}".getBytes(StandardCharsets.UTF_8);
        kafkaTemplate.send(KafkaTestApplication.INVALID_ENVELOPE_TOPIC, "1", invalid).get(10, TimeUnit.SECONDS);

        ConsumerRecord<String, byte[]> deadLetter = pollOne(KafkaTestApplication.INVALID_ENVELOPE_TOPIC + "-dlt", 0);

        assertThat(deadLetter.key()).isEqualTo("1");
        assertThat(deadLetter.value()).isEqualTo(invalid);
        assertThat(deadLetter.headers().lastHeader(KafkaHeaders.DLT_EXCEPTION_MESSAGE)).isNotNull();
        assertThat(listeners.invalidEnvelopeAttempts).isEmpty();
    }

    private void assertCommitted(String group, TopicPartition partition, long offset) {
        try (Consumer<String, byte[]> consumer = consumerFactory.createConsumer(group, null)) {
            await().pollInSameThread().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                    assertThat(consumer.committed(Set.of(partition)).get(partition))
                            .isNotNull().satisfies(metadata -> assertThat(metadata.offset()).isEqualTo(offset)));
        }
    }

    private ConsumerRecord<String, byte[]> pollOne(String topic, int partitionNumber) {
        try (Consumer<String, byte[]> consumer = consumerFactory.createConsumer("dlt-reader-" + UUID.randomUUID(), null)) {
            TopicPartition partition = new TopicPartition(topic, partitionNumber);
            consumer.assign(List.of(partition));
            consumer.seekToBeginning(List.of(partition));
            long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
            while (System.nanoTime() < deadline) {
                ConsumerRecords<String, byte[]> records = consumer.poll(Duration.ofMillis(500));
                if (!records.isEmpty()) {
                    return records.iterator().next();
                }
            }
        }
        throw new AssertionError(topic + "에서 메시지를 받지 못했습니다.");
    }
}
