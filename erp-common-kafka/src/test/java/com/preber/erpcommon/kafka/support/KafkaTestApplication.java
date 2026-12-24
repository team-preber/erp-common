package com.preber.erpcommon.kafka.support;

import com.preber.erpcommon.kafka.event.EventEnvelope;
import com.preber.erpcommon.kafka.event.EventHeaders;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.messaging.handler.annotation.Header;

@SpringBootConfiguration
@EnableAutoConfiguration
public class KafkaTestApplication {

    public static final String ITEM_TOPIC = "erp-test.item";
    public static final String ORDER_TOPIC = "erp-test.order";
    public static final String FAILING_TOPIC = "erp-test.failing";
    public static final String FEWER_DLT_TOPIC = "erp-test.fewer-dlt";
    public static final String MALFORMED_TOPIC = "erp-test.malformed";
    public static final String ENVELOPE_TOPIC = "erp-test.envelope";
    public static final String INVALID_ENVELOPE_TOPIC = "erp-test.envelope-invalid";
    public static final String PARTITION_TOPIC = "erp-test.envelope-partition";

    @Bean
    public NewTopic itemTopic() {
        return new NewTopic(ITEM_TOPIC, 1, (short) 1);
    }

    @Bean
    public NewTopic orderTopic() {
        return new NewTopic(ORDER_TOPIC, 1, (short) 1);
    }

    @Bean
    public NewTopic failingTopic() {
        return new NewTopic(FAILING_TOPIC, 3, (short) 1);
    }

    @Bean
    public NewTopic failingDeadLetterTopic() {
        return new NewTopic(FAILING_TOPIC + "-dlt", 3, (short) 1);
    }

    @Bean
    public NewTopic malformedTopic() {
        return new NewTopic(MALFORMED_TOPIC, 1, (short) 1);
    }

    @Bean
    public NewTopic malformedDeadLetterTopic() {
        return new NewTopic(MALFORMED_TOPIC + "-dlt", 1, (short) 1);
    }

    @Bean
    public NewTopic envelopeTopic() {
        return new NewTopic(ENVELOPE_TOPIC, 3, (short) 1);
    }

    // 리스너 없이 파티션 배치만 확인한다. 다른 테스트의 수신 큐에 섞이지 않게 토픽을 나눈다.
    @Bean
    public NewTopic partitionTopic() {
        return new NewTopic(PARTITION_TOPIC, 3, (short) 1);
    }

    @Bean
    public NewTopic invalidEnvelopeTopic() {
        return new NewTopic(INVALID_ENVELOPE_TOPIC, 1, (short) 1);
    }

    @Bean
    public NewTopic invalidEnvelopeDeadLetterTopic() {
        return new NewTopic(INVALID_ENVELOPE_TOPIC + "-dlt", 1, (short) 1);
    }

    @Bean
    public NewTopic fewerDltTopic() {
        return new NewTopic(FEWER_DLT_TOPIC, 3, (short) 1);
    }

    @Bean
    public NewTopic fewerDltDeadLetterTopic() {
        return new NewTopic(FEWER_DLT_TOPIC + "-dlt", 1, (short) 1);
    }

    @Bean
    TestListeners testListeners() {
        return new TestListeners();
    }

    public record ItemEvent(Long itemId, String name, List<String> tags, Instant occurredAt) {
    }

    public record OrderEvent(Long orderId, Long quantity) {
    }

    public static class TestListeners {

        public final BlockingQueue<ItemEvent> received = new LinkedBlockingQueue<>();
        public final BlockingQueue<OrderEvent> orders = new LinkedBlockingQueue<>();
        public final BlockingQueue<ItemEvent> failedAttempts = new LinkedBlockingQueue<>();
        public final BlockingQueue<ItemEvent> malformedAttempts = new LinkedBlockingQueue<>();
        public final BlockingQueue<EventEnvelope<ItemEvent>> envelopes = new LinkedBlockingQueue<>();
        public final BlockingQueue<String> envelopeEventTypes = new LinkedBlockingQueue<>();
        public final BlockingQueue<EventEnvelope<ItemEvent>> invalidEnvelopeAttempts = new LinkedBlockingQueue<>();

        @KafkaListener(topics = ITEM_TOPIC, groupId = "erp-test-item")
        void onItem(ItemEvent event) {
            received.add(event);
        }

        @KafkaListener(topics = ORDER_TOPIC, groupId = "erp-test-order")
        void onOrder(OrderEvent event) {
            orders.add(event);
        }

        @KafkaListener(topics = FAILING_TOPIC, groupId = "erp-test-failing")
        void onFailing(ItemEvent event) {
            failedAttempts.add(event);
            throw new IllegalStateException("처리 실패");
        }

        @KafkaListener(topics = FEWER_DLT_TOPIC, groupId = "erp-test-fewer-dlt")
        void onFewerDlt(ItemEvent event) {
            throw new IllegalStateException("처리 실패");
        }

        @KafkaListener(topics = MALFORMED_TOPIC, groupId = "erp-test-malformed")
        void onMalformed(ItemEvent event) {
            malformedAttempts.add(event);
        }

        @KafkaListener(topics = ENVELOPE_TOPIC, groupId = "erp-test-envelope")
        void onEnvelope(EventEnvelope<ItemEvent> envelope, @Header(EventHeaders.EVENT_TYPE) String eventType) {
            envelopes.add(envelope);
            envelopeEventTypes.add(eventType);
        }

        @KafkaListener(topics = INVALID_ENVELOPE_TOPIC, groupId = "erp-test-envelope-invalid")
        void onInvalidEnvelope(EventEnvelope<ItemEvent> envelope) {
            invalidEnvelopeAttempts.add(envelope);
        }
    }
}
