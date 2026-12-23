package com.preber.erpcommon.kafka.producer;

import java.util.concurrent.CompletableFuture;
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

    public CompletableFuture<SendResult<String, byte[]>> publish(String topic, String key, Object event) {
        // 이벤트를 JSON 바이트로 변환하고, 브로커 발행 결과를 호출자에게 반환한다.
        byte[] payload = jsonMapper.writeValueAsBytes(event);
        return kafkaTemplate.send(topic, key, payload);
    }
}
