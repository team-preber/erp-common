package com.preber.erpcommon.kafka.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.preber.erpcommon.kafka.producer.ErpKafkaPublisher;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.ContainerProperties.AckMode;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.converter.ByteArrayJacksonJsonMessageConverter;
import org.springframework.kafka.support.converter.ConversionException;
import org.springframework.kafka.support.converter.RecordMessageConverter;
import tools.jackson.databind.json.JsonMapper;

class ErpKafkaAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    JacksonAutoConfiguration.class, KafkaAutoConfiguration.class, ErpKafkaAutoConfiguration.class));

    @Test
    @DisplayName("Boot의 기본 팩토리와 템플릿을 유지하면서 공통 정책을 적용한다")
    void registersDefaultKafkaInfrastructure() {
        runner.run(context -> {
            assertThat(context).hasSingleBean(KafkaTemplate.class);
            assertThat(context).hasSingleBean(ProducerFactory.class);
            assertThat(context).hasSingleBean(ConsumerFactory.class);
            assertThat(context).hasSingleBean(ConcurrentKafkaListenerContainerFactory.class);
            assertThat(context).hasSingleBean(ErpKafkaPublisher.class);
            assertThat(context).getBean(RecordMessageConverter.class)
                    .isInstanceOf(ByteArrayJacksonJsonMessageConverter.class);
            assertThat(context).getBean(CommonErrorHandler.class).isInstanceOf(DefaultErrorHandler.class);

            assertThat(context.getBean(ProducerFactory.class).getConfigurationProperties())
                    .containsEntry(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class)
                    .containsEntry(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class)
                    .containsEntry(ProducerConfig.ACKS_CONFIG, "all")
                    .containsEntry(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, "true");
            assertThat(context.getBean(ConsumerFactory.class).getConfigurationProperties())
                    .containsEntry(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class)
                    .containsEntry(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class)
                    .containsEntry(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false)
                    .containsEntry(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
            ConcurrentKafkaListenerContainerFactory<?, ?> factory =
                    context.getBean(ConcurrentKafkaListenerContainerFactory.class);
            assertThat(factory.getContainerProperties().getAckMode()).isEqualTo(AckMode.RECORD);
            assertThat(factory.createContainer("test-topic").getCommonErrorHandler())
                    .isSameAs(context.getBean(CommonErrorHandler.class));
            assertThat(context.getBean(KafkaTemplate.class).getMessageConverter())
                    .isSameAs(context.getBean(RecordMessageConverter.class));
        });
    }

    @Test
    @DisplayName("서로 다른 이벤트 타입을 추론하고 Kafka 레코드의 원본 바이트를 유지한다")
    void convertsPayloadBasedOnListenerType() {
        runner.run(context -> {
            RecordMessageConverter converter = context.getBean(RecordMessageConverter.class);
            JsonMapper mapper = context.getBean(JsonMapper.class);
            ItemEvent item = new ItemEvent(1L, "필터");
            OrderEvent order = new OrderEvent(2L, 5L);
            byte[] itemBytes = mapper.writeValueAsBytes(item);
            byte[] orderBytes = mapper.writeValueAsBytes(order);
            ConsumerRecord<String, byte[]> itemRecord = new ConsumerRecord<>("item.updated", 0, 1L, "1", itemBytes);
            ConsumerRecord<String, byte[]> orderRecord = new ConsumerRecord<>("order.created", 0, 1L, "2", orderBytes);

            assertThat(converter.toMessage(itemRecord, null, null, ItemEvent.class).getPayload()).isEqualTo(item);
            assertThat(converter.toMessage(orderRecord, null, null, OrderEvent.class).getPayload()).isEqualTo(order);
            assertThat(itemRecord.value()).isSameAs(itemBytes);
            assertThat(orderRecord.value()).isSameAs(orderBytes);
        });
    }

    @Test
    @DisplayName("잘못된 JSON 변환에 실패해도 원본 바이트는 그대로 보존된다")
    void preservesMalformedPayload() {
        runner.run(context -> {
            RecordMessageConverter converter = context.getBean(RecordMessageConverter.class);
            byte[] malformed = {(byte) 0xff, 0, 1};
            ConsumerRecord<String, byte[]> record = new ConsumerRecord<>("item.updated", 0, 1L, "1", malformed);

            assertThatThrownBy(() -> converter.toMessage(record, null, null, ItemEvent.class))
                    .isInstanceOf(ConversionException.class);
            assertThat(record.value()).isSameAs(malformed);
        });
    }

    @Test
    @DisplayName("AutoConfiguration.imports를 통해 공통 설정이 자동 등록된다")
    void discoversCommonConfiguration() {
        new ApplicationContextRunner()
                .withUserConfiguration(AutoConfigurationTestApplication.class)
                .run(context -> assertThat(context).hasSingleBean(ErpKafkaPublisher.class));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"erp.kafka.retry.interval-ms=-1", "erp.kafka.retry.max-retries=-1",
            "erp.kafka.retry.max-interval-ms=999"})
    @DisplayName("음수이거나 최대 간격이 첫 간격보다 짧은 재시도 설정으로는 시작할 수 없다")
    void rejectsInvalidRetrySettings(String property) {
        runner.withPropertyValues(property).run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("서비스 설정은 공통 기본값보다 우선한다")
    void allowsServiceOverrides() {
        runner.withPropertyValues("spring.kafka.consumer.auto-offset-reset=latest",
                        "spring.kafka.listener.ack-mode=batch",
                        "erp.kafka.retry.interval-ms=2000", "erp.kafka.retry.max-retries=5")
                .run(context -> {
                    assertThat(context.getBean(ConsumerFactory.class).getConfigurationProperties())
                            .containsEntry(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "latest");
                    assertThat(context.getBean(ConcurrentKafkaListenerContainerFactory.class)
                            .getContainerProperties().getAckMode()).isEqualTo(AckMode.BATCH);
                    assertThat(context.getEnvironment().getProperty("erp.kafka.retry.interval-ms"))
                            .isEqualTo("2000");
                    assertThat(context.getEnvironment().getProperty("erp.kafka.retry.max-retries"))
                            .isEqualTo("5");
                });
    }

    @Test
    @DisplayName("공통 자동설정을 비활성화해도 Boot Kafka 빈은 유지된다")
    void disablesOnlyCommonConfiguration() {
        runner.withPropertyValues("erp.kafka.enabled=false")
                .run(context -> {
                    assertThat(context).hasSingleBean(KafkaTemplate.class);
                    assertThat(context).doesNotHaveBean(ErpKafkaPublisher.class);
                    assertThat(context).doesNotHaveBean(RecordMessageConverter.class);
                    assertThat(context).doesNotHaveBean(CommonErrorHandler.class);
                    assertThat(context.getEnvironment().getProperty("erp.kafka.retry.interval-ms")).isNull();
                });
    }

    @Test
    @DisplayName("서비스에서 직접 정의한 에러 핸들러와 메시지 변환기를 우선한다")
    void backOffForCustomBeans() {
        CommonErrorHandler handler = mock(CommonErrorHandler.class);
        RecordMessageConverter converter = mock(RecordMessageConverter.class);

        runner.withBean(CommonErrorHandler.class, () -> handler)
                .withBean(RecordMessageConverter.class, () -> converter)
                .run(context -> {
                    assertThat(context.getBean(CommonErrorHandler.class)).isSameAs(handler);
                    assertThat(context.getBean(RecordMessageConverter.class)).isSameAs(converter);
                });
    }

    @Test
    @DisplayName("Kafka 트랜잭션을 사용하면 공통 실패 처리를 적용하지 않는다")
    void leavesTransactionalRecoveryToService() {
        runner.withPropertyValues("spring.kafka.producer.transaction-id-prefix=test-")
                .run(context -> assertThat(context).doesNotHaveBean(CommonErrorHandler.class));
    }

    @Test
    @DisplayName("Boot Kafka 구성이 없으면 공통 빈도 등록하지 않는다")
    void notAppliedWithoutKafka() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class, ErpKafkaAutoConfiguration.class))
                .run(context -> {
                    assertThat(context).doesNotHaveBean(ErpKafkaPublisher.class);
                    assertThat(context).doesNotHaveBean(RecordMessageConverter.class);
                    assertThat(context).doesNotHaveBean(CommonErrorHandler.class);
                });
    }
    record ItemEvent(Long itemId, String name) {
    }

    record OrderEvent(Long orderId, Long quantity) {
    }

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration
    static class AutoConfigurationTestApplication {
    }
}
