package com.preber.erpcommon.kafka.producer;

import com.preber.erpcommon.kafka.event.EventEnvelope;
import com.preber.erpcommon.kafka.event.EventHeaders;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import tools.jackson.databind.json.JsonMapper;

public class ErpKafkaPublisher {

    private final KafkaTemplate<String, byte[]> kafkaTemplate;
    private final JsonMapper jsonMapper;

    public ErpKafkaPublisher(KafkaTemplate<String, byte[]> kafkaTemplate, JsonMapper jsonMapper) {
        this.kafkaTemplate = kafkaTemplate;
        this.jsonMapper = jsonMapper;
    }

    // Kafka 트랜잭션을 켜서 트랜잭션 밖에서는 발행할 수 없으면 true를 돌려준다.
    public boolean requiresTransaction() {
        return kafkaTemplate.isTransactional() && !kafkaTemplate.isAllowNonTransactional();
    }

    public CompletableFuture<SendResult<String, byte[]>> publish(String topic, String key, Object event) {
        // 이벤트를 JSON 바이트로 변환하고, 브로커 발행 결과를 호출자에게 반환한다.
        byte[] payload = jsonMapper.writeValueAsBytes(event);
        return kafkaTemplate.send(topic, key, payload);
    }

    public CompletableFuture<SendResult<String, byte[]>> publish(String topic, EventEnvelope<?> envelope) {
        // 키는 aggregateId라 같은 대상의 메시지가 같은 파티션에 순서대로 쌓인다.
        ProducerRecord<String, byte[]> record =
                new ProducerRecord<>(topic, envelope.key(), jsonMapper.writeValueAsBytes(envelope));
        record.headers().add(EventHeaders.EVENT_ID, envelope.eventId().toString().getBytes(StandardCharsets.UTF_8));
        record.headers().add(EventHeaders.EVENT_TYPE, envelope.eventType().getBytes(StandardCharsets.UTF_8));
        return kafkaTemplate.send(record);
    }
}
