package com.preber.erpcommon.kafka.producer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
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

    record ItemEvent(Long itemId, String name) {
    }
}
