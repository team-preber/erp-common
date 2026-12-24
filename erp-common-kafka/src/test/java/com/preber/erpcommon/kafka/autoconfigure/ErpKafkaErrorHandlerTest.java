package com.preber.erpcommon.kafka.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.PartitionInfo;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.ListenerExecutionFailedException;
import org.springframework.kafka.listener.MessageListenerContainer;
import org.springframework.kafka.support.SendResult;
import org.springframework.kafka.support.converter.ConversionException;
import org.springframework.util.backoff.BackOff;
import org.springframework.util.backoff.BackOffExecution;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

class ErpKafkaErrorHandlerTest {

    @Test
    @DisplayName("세 번 재시도한 뒤 DLT 발행에 성공하면 복구 성공으로 처리한다")
    @SuppressWarnings({"unchecked", "rawtypes"})
    void retriesBeforeRecovery() {
        KafkaTemplate<String, byte[]> template = mock(KafkaTemplate.class);
        ProducerRecord<String, byte[]> sent = new ProducerRecord<>("item.updated-dlt", 2, "1", new byte[]{1});
        when(template.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.completedFuture(new SendResult<>(sent, null)));

        CommonErrorHandler handler = new ErpKafkaAutoConfiguration().kafkaErrorHandler(template, 0, 0, 3);
        ConsumerRecord<String, byte[]> record = new ConsumerRecord<>("item.updated", 2, 7L, "1", new byte[]{1});
        Consumer<?, ?> consumer = mock(Consumer.class);
        MessageListenerContainer container = mock(MessageListenerContainer.class);
        IllegalStateException failure = new IllegalStateException("처리 실패");

        for (int attempt = 0; attempt < 3; attempt++) {
            assertThat(handler.handleOne(failure, record, consumer, container)).isFalse();
        }
        assertThat(handler.handleOne(failure, record, consumer, container)).isTrue();
        verify(template).send(any(ProducerRecord.class));
    }

    @Test
    @DisplayName("DLT 발행 실패 시 원본 레코드를 복구 성공으로 처리하지 않는다")
    @SuppressWarnings({"unchecked", "rawtypes"})
    void doesNotRecoverWhenDltSendFails() {
        KafkaTemplate<String, byte[]> template = mock(KafkaTemplate.class);
        when(template.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("DLT 발행 실패")));

        CommonErrorHandler handler = new ErpKafkaAutoConfiguration().kafkaErrorHandler(template, 0, 0, 3);
        byte[] payload = {1, 2, 3};
        ConsumerRecord<String, byte[]> record = new ConsumerRecord<>("item.updated", 2, 7L, "1", payload);

        Consumer<?, ?> consumer = mock(Consumer.class);
        when(consumer.partitionsFor(eq("item.updated-dlt"), any())).thenReturn(IntStream.range(0, 3)
                .mapToObj(partition -> new PartitionInfo("item.updated-dlt", partition, null, null, null)).toList());

        boolean recovered = handler.handleOne(new ConversionException("JSON 변환 실패", new IllegalArgumentException()),
                record, consumer, mock(MessageListenerContainer.class));

        assertThat(recovered).isFalse();
        ArgumentCaptor<ProducerRecord> captor = ArgumentCaptor.forClass(ProducerRecord.class);
        verify(template).send(captor.capture());
        ProducerRecord<?, ?> sent = captor.getValue();
        assertThat(sent.topic()).isEqualTo("item.updated-dlt");
        assertThat(sent.partition()).isEqualTo(2);
        assertThat(sent.key()).isEqualTo("1");
        assertThat(sent.value()).isEqualTo(payload);
    }

    @Test
    @DisplayName("리스너에서 payload 변환에 실패하면 재시도하지 않고 바로 DLT로 보낸다")
    @SuppressWarnings({"unchecked", "rawtypes"})
    void doesNotRetryPayloadConversionFailure() {
        KafkaTemplate<String, byte[]> template = mock(KafkaTemplate.class);
        ProducerRecord<String, byte[]> sent = new ProducerRecord<>("item.updated-dlt", 2, "1", new byte[]{1});
        when(template.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.completedFuture(new SendResult<>(sent, null)));
        CommonErrorHandler handler = new ErpKafkaAutoConfiguration().kafkaErrorHandler(template, 0, 0, 3);
        ConsumerRecord<String, byte[]> record = new ConsumerRecord<>("item.updated", 2, 7L, "1", new byte[]{1});
        JsonMapper jsonMapper = JsonMapper.builder().build();
        JacksonException failure = catchThrowableOfType(JacksonException.class,
                () -> jsonMapper.treeToValue(jsonMapper.readTree("{\"id\":\"문자\"}"), Payload.class));

        boolean recovered = handler.handleOne(new ListenerExecutionFailedException("리스너 실패", failure),
                record, mock(Consumer.class), mock(MessageListenerContainer.class));

        assertThat(recovered).isTrue();
        verify(template).send(any(ProducerRecord.class));
    }

    @RepeatedTest(20)
    @DisplayName("재시도 간격은 최대 간격까지 두 배씩 늘고 정한 횟수에서 멈춘다")
    void increasesRetryInterval() {
        BackOffExecution execution = ErpKafkaAutoConfiguration.retryBackOff(1_000, 10_000, 5).start();

        assertThat(execution.nextBackOff()).isBetween(800L, 1_200L);
        assertThat(execution.nextBackOff()).isBetween(1_600L, 2_400L);
        assertThat(execution.nextBackOff()).isBetween(3_200L, 4_800L);
        assertThat(execution.nextBackOff()).isBetween(6_400L, 9_600L);
        assertThat(execution.nextBackOff()).isBetween(8_000L, 10_000L);
        assertThat(execution.nextBackOff()).isEqualTo(BackOffExecution.STOP);
    }

    @Test
    @DisplayName("같은 차례의 재시도 간격도 매번 조금씩 다르다")
    void appliesJitter() {
        BackOff backOff = ErpKafkaAutoConfiguration.retryBackOff(1_000, 10_000, 5);

        assertThat(IntStream.range(0, 50).mapToObj(attempt -> backOff.start().nextBackOff()).distinct().count())
                .isGreaterThan(1);
    }

    private record Payload(Long id) {
    }
}
