package com.preber.erpcommon.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpcommon.kafka.event.EventEnvelope;
import com.preber.erpcommon.kafka.event.EventHeaders;
import com.preber.erpcommon.kafka.producer.ErpKafkaPublisher;
import com.preber.erpcommon.testapp.OutboxTestApplication;
import com.preber.erpcommon.testsupport.container.EnableKafkaTestContainer;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.errors.TimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.KafkaException;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.support.SendResult;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(classes = OutboxTestApplication.class)
@EnablePostgresTestContainer
@EnableKafkaTestContainer
class OutboxRelayTest {

    @Autowired
    private OutboxRelay relay;
    @Autowired
    private OutboxStore store;
    @Autowired
    private OutboxBackoff backoff;
    @Autowired
    private OutboxProperties properties;
    @Autowired
    private OutboxEventWriter writer;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private JsonMapper jsonMapper;
    @Autowired
    private KafkaAdmin kafkaAdmin;
    @Autowired
    private ConsumerFactory<String, byte[]> consumerFactory;

    @Autowired
    private ProducerFactory<?, ?> producerFactory;

    private OutboxTestData data;
    private String topic;

    @BeforeEach
    void setUp() {
        data = new OutboxTestData(writer, transaction, jdbc);
        data.clear();
        topic = "erp-test.outbox-" + UUID.randomUUID();
        kafkaAdmin.createOrModifyTopics(new NewTopic(topic, 1, (short) 1));
    }

    @Test
    @DisplayName("저장한 Envelope를 그대로 발행하고 발행 완료로 기록한다")
    void publishesAndMarksPublished() {
        EventEnvelope<Object> envelope = data.save(topic, 1001L);

        assertThat(relay.publishBatch()).isEqualTo(1);

        ConsumerRecord<String, byte[]> record = consume(topic, 1).getFirst();
        assertThat(record.key()).isEqualTo("Item:1001");
        assertThat(new String(record.headers().lastHeader(EventHeaders.EVENT_ID).value(), StandardCharsets.UTF_8))
                .isEqualTo(envelope.eventId().toString());
        JsonNode expected = jsonMapper.readTree(jsonMapper.writeValueAsBytes(envelope));
        assertThat(jsonMapper.readTree(record.value())).isEqualTo(expected);
        assertThat(data.status(envelope)).isEqualTo("PUBLISHED");
        assertThat(data.row(envelope).get("published_at")).isNotNull();
        assertThat(relay.publishBatch()).isZero();
    }

    @Test
    @DisplayName("같은 대상의 메시지는 저장한 순서로 발행한다")
    void publishesInSavedOrder() {
        List<String> expected = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            expected.add(data.save(topic, 1001L).eventId().toString());
        }

        assertThat(relay.publishBatch()).isEqualTo(20);

        assertThat(consume(topic, 20)).extracting(this::eventId).containsExactlyElementsOf(expected);
    }

    @Test
    @DisplayName("소수의 자릿수를 바꾸지 않는다")
    void keepsDecimalDigits() {
        data.save(topic, 1001L, Map.of("price", new BigDecimal("1234567890.12345678901234567890")));

        relay.publishBatch();

        assertThat(new String(consume(topic, 1).getFirst().value(), StandardCharsets.UTF_8))
                .contains("1234567890.12345678901234567890");
    }

    @Test
    @DisplayName("보낼 수 없는 메시지 하나가 같은 배치의 다른 메시지를 막지 않는다")
    void oneBadMessageDoesNotBlockOthers() {
        EventEnvelope<Object> first = data.save(topic, 1);
        EventEnvelope<Object> tooLarge = data.save(topic, 2, Map.of("memo", "x".repeat(1_100_000)));
        EventEnvelope<Object> last = data.save(topic, 3);

        assertThat(relay.publishBatch()).isEqualTo(2);

        assertThat(data.status(first)).isEqualTo("PUBLISHED");
        assertThat(data.status(last)).isEqualTo("PUBLISHED");
        assertThat(data.row(tooLarge)).containsEntry("status", "PENDING").containsEntry("attempt_count", 1);
        assertThat((String) data.row(tooLarge).get("last_error")).contains("RecordTooLargeException");
    }

    @Test
    @DisplayName("연결할 수 없는 토픽은 배치에서 한 번만 시도하고 다른 토픽은 발행한다")
    void unreachableTopicIsTriedOncePerBatch() {
        List<String> attempts = new ArrayList<>();
        ErpKafkaPublisher publisher = new ErpKafkaPublisher(null, jsonMapper) {
            @Override
            public CompletableFuture<SendResult<String, byte[]>> publish(String topic, EventEnvelope<?> envelope) {
                attempts.add(topic);
                if (topic.equals("a")) {
                    throw new KafkaException("Send failed", new TimeoutException("Topic a not present in metadata"));
                }
                return CompletableFuture.completedFuture(null);
            }
        };
        List<EventEnvelope<Object>> unreachable =
                List.of(data.save("a", 1), data.save("a", 2), data.save("a", 3));
        EventEnvelope<Object> reachable = data.save("b", 4);

        assertThat(new OutboxRelay(store, publisher, backoff, properties, List.of())
                .publishBatch()).isEqualTo(1);

        assertThat(attempts).containsExactly("a", "b");
        assertThat(data.status(reachable)).isEqualTo("PUBLISHED");
        assertThat(unreachable).allSatisfy(envelope -> {
            assertThat(data.row(envelope)).containsEntry("status", "PENDING").containsEntry("attempt_count", 1);
            assertThat((String) data.row(envelope).get("last_error")).contains("TimeoutException");
        });
    }

    @Test
    @DisplayName("브로커가 제때 응답하지 않으면 재시도 대기로 돌린다")
    void retriesWhenBrokerDoesNotAnswer() {
        ErpKafkaPublisher publisher = new ErpKafkaPublisher(null, jsonMapper) {
            @Override
            public CompletableFuture<SendResult<String, byte[]>> publish(String topic, EventEnvelope<?> envelope) {
                return new CompletableFuture<>();
            }
        };
        OutboxProperties shortTimeout = properties(100, Duration.ofMillis(200));
        EventEnvelope<Object> envelope = data.save("a", 1);

        assertThat(new OutboxRelay(store, publisher, backoff, shortTimeout, List.of())
                .publishBatch()).isZero();

        assertThat(data.status(envelope)).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("최대 시도 횟수를 다 쓰면 지우지 않고 실패로 남긴다")
    void failsAfterMaxAttempts() {
        EventEnvelope<Object> tooLarge = data.save(topic, 1, Map.of("memo", "x".repeat(1_100_000)));
        data.update(tooLarge, "attempt_count = 9");

        relay.publishBatch();

        assertThat(data.row(tooLarge)).containsEntry("status", "FAILED").containsEntry("attempt_count", 10);
        assertThat(data.row(tooLarge).get("last_error")).isNotNull();
    }

    @Test
    @DisplayName("브로커 응답 뒤 기록 전에 종료되면 같은 eventId로 다시 발행한다")
    void republishesWithSameEventId() {
        EventEnvelope<Object> envelope = data.save(topic, 1);
        relay.run(() -> false);
        data.update(envelope, "status = 'PROCESSING', processing_token = gen_random_uuid(), published_at = NULL");
        data.expireLease(envelope);

        relay.run(() -> false);

        assertThat(consume(topic, 2)).extracting(this::eventId)
                .containsExactly(envelope.eventId().toString(), envelope.eventId().toString());
        assertThat(data.status(envelope)).isEqualTo("PUBLISHED");
    }

    @Test
    @DisplayName("프로듀서는 발행 결과를 기다리는 시간 안에 전송을 끝내거나 포기한다")
    void producerGivesUpBeforeRelay() {
        Object deliveryTimeout = producerFactory.getConfigurationProperties().get("delivery.timeout.ms");

        assertThat(deliveryTimeout).isNotNull();
        assertThat(Long.parseLong(deliveryTimeout.toString())).isLessThan(properties.sendTimeout().toMillis());
    }

    @Test
    @DisplayName("앞 메시지가 늦어져도 나중에 보낸 메시지의 응답을 정해진 시간만큼 기다린다")
    void waitsFullTimeoutAfterLastSend() {
        ErpKafkaPublisher publisher = blockingTopicA(700, () -> CompletableFuture.supplyAsync(() -> null,
                CompletableFuture.delayedExecutor(600, TimeUnit.MILLISECONDS)));
        data.save("a", 1);
        EventEnvelope<Object> late = data.save("b", 2);

        relay(publisher, properties(100, Duration.ofSeconds(1))).publishBatch();

        assertThat(data.status(late)).isEqualTo("PUBLISHED");
    }

    @Test
    @DisplayName("시간이 모자라 보내지 못한 메시지는 시도 횟수를 쓰지 않고 바로 다시 발행할 수 있다")
    void unsentMessageKeepsAttempts() {
        ErpKafkaPublisher publisher = blockingTopicA(300, () -> CompletableFuture.completedFuture(null));
        EventEnvelope<Object> blocked = data.save("a", 1);
        EventEnvelope<Object> unsent = data.save("b", 2);
        OutboxRelay slowRelay = relay(publisher, properties(100, Duration.ofMillis(200)));

        slowRelay.publishBatch();

        assertThat(data.row(blocked)).containsEntry("status", "PENDING").containsEntry("attempt_count", 1);
        assertThat(data.row(unsent)).containsEntry("status", "PENDING").containsEntry("attempt_count", 0)
                .containsEntry("processing_token", null).containsEntry("last_error", null);
        assertThat(slowRelay.publishBatch()).isEqualTo(1);
        assertThat(data.status(unsent)).isEqualTo("PUBLISHED");
    }

    @Test
    @DisplayName("종료 중이면 밀린 메시지가 있어도 현재 배치만 끝내고 멈춘다")
    void stopsBetweenBatches() {
        ErpKafkaPublisher publisher = blockingTopicA(0, () -> CompletableFuture.completedFuture(null));
        List<EventEnvelope<Object>> envelopes = List.of(data.save("b", 1), data.save("b", 2), data.save("b", 3));

        relay(publisher, properties(1, properties.sendTimeout())).run(() -> true);

        assertThat(envelopes).extracting(data::status).containsExactly("PUBLISHED", "PENDING", "PENDING");
    }

    @Test
    @DisplayName("밀린 메시지를 이어서 보내는 동안에도 선점이 만료된 메시지를 복구한다")
    void recoversExpiredBetweenBatches() {
        EventEnvelope<Object> stuck = data.save("b", 1);
        store.claim(1, properties.lease());
        data.save("b", 2);
        data.save("b", 3);
        ErpKafkaPublisher publisher = blockingTopicA(0, () -> {
            data.expireLease(stuck);
            return CompletableFuture.completedFuture(null);
        });

        relay(publisher, properties(1, properties.sendTimeout())).run(() -> false);

        assertThat(data.status(stuck)).isEqualTo("PUBLISHED");
    }

    @Test
    @DisplayName("관찰자가 실패해도 발행 결과를 기록하고 나머지 메시지를 처리한다")
    void observerFailureDoesNotStopRelay() {
        ErpKafkaPublisher publisher = blockingTopicA(0, () -> CompletableFuture.completedFuture(null));
        OutboxRelayObserver failing = new OutboxRelayObserver() {
            @Override
            public void published() {
                throw new IllegalStateException("알림 실패");
            }
        };
        List<EventEnvelope<Object>> envelopes = List.of(data.save("b", 1), data.save("b", 2));

        new OutboxRelay(store, publisher, backoff, properties, List.of(failing)).publishBatch();

        assertThat(envelopes).extracting(data::status).containsOnly("PUBLISHED");
    }

    private OutboxRelay relay(ErpKafkaPublisher publisher, OutboxProperties properties) {
        return new OutboxRelay(store, publisher, backoff, properties, List.of());
    }

    private OutboxProperties properties(int batchSize, Duration sendTimeout) {
        return new OutboxProperties(properties.relay(), properties.pollInterval(), batchSize, 10,
                properties.initialBackoff(), properties.maxBackoff(), sendTimeout, properties.lease(),
                properties.retention());
    }

    // 토픽 a는 blockMillis만큼 막힌 뒤 연결 실패로 끝나고, 나머지는 result를 돌려준다.
    private ErpKafkaPublisher blockingTopicA(long blockMillis,
                                             Supplier<CompletableFuture<SendResult<String, byte[]>>> result) {
        return new ErpKafkaPublisher(null, jsonMapper) {
            @Override
            public CompletableFuture<SendResult<String, byte[]>> publish(String topic, EventEnvelope<?> envelope) {
                if (!topic.equals("a")) {
                    return result.get();
                }
                try {
                    Thread.sleep(blockMillis);
                } catch (InterruptedException exception) {
                    Thread.currentThread().interrupt();
                }
                throw new KafkaException("Send failed", new TimeoutException("Topic a not present in metadata"));
            }
        };
    }

    private String eventId(ConsumerRecord<String, byte[]> record) {
        return jsonMapper.readTree(record.value()).get("eventId").asString();
    }

    private List<ConsumerRecord<String, byte[]>> consume(String topic, int count) {
        List<ConsumerRecord<String, byte[]>> records = new ArrayList<>();
        try (Consumer<String, byte[]> consumer =
                     consumerFactory.createConsumer("outbox-test-" + UUID.randomUUID(), "test")) {
            consumer.subscribe(List.of(topic));
            long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
            while (records.size() < count && System.nanoTime() < deadline) {
                consumer.poll(Duration.ofMillis(200)).forEach(records::add);
            }
        }
        assertThat(records).hasSize(count);
        return records;
    }
}
