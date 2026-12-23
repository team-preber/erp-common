package com.preber.erpcommon.kafka.autoconfigure;

import com.preber.erpcommon.kafka.producer.ErpKafkaPublisher;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.PropertySource;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.converter.ByteArrayJacksonJsonMessageConverter;
import org.springframework.kafka.support.converter.RecordMessageConverter;
import org.springframework.kafka.transaction.KafkaAwareTransactionManager;
import org.springframework.util.Assert;
import org.springframework.util.backoff.FixedBackOff;
import tools.jackson.databind.json.JsonMapper;

@AutoConfiguration(after = KafkaAutoConfiguration.class)
@ConditionalOnClass({KafkaTemplate.class, JsonMapper.class})
@ConditionalOnBean(KafkaTemplate.class)
@ConditionalOnProperty(prefix = "erp.kafka", name = "enabled", havingValue = "true", matchIfMissing = true)
@PropertySource("classpath:erp-kafka-defaults.properties")
public class ErpKafkaAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(RecordMessageConverter.class)
    RecordMessageConverter kafkaMessageConverter(JsonMapper jsonMapper) {
        // 리스너 파라미터 타입으로 JSON을 변환하고 Kafka 레코드에는 원본 바이트를 유지한다.
        return new ByteArrayJacksonJsonMessageConverter(jsonMapper);
    }

    @Bean
    @ConditionalOnMissingBean
    ErpKafkaPublisher erpKafkaPublisher(KafkaTemplate<String, byte[]> kafkaTemplate, JsonMapper jsonMapper) {
        return new ErpKafkaPublisher(kafkaTemplate, jsonMapper);
    }

    @Bean
    @ConditionalOnMissingBean({CommonErrorHandler.class, KafkaAwareTransactionManager.class})
    CommonErrorHandler kafkaErrorHandler(
            KafkaTemplate<String, byte[]> kafkaTemplate,
            @Value("${erp.kafka.retry.interval-ms}") long interval,
            @Value("${erp.kafka.retry.max-retries}") long maxRetries) {
        Assert.isTrue(interval >= 0, "erp.kafka.retry.interval-ms는 0 이상이어야 합니다.");
        Assert.isTrue(maxRetries >= 0, "erp.kafka.retry.max-retries는 0 이상이어야 합니다.");

        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate);

        // 원본 파티션 번호를 유지하고 DLT 발행 실패는 복구 성공으로 처리하지 않는다.
        recoverer.setVerifyPartition(false);
        recoverer.setFailIfSendResultIsError(true);

        return new DefaultErrorHandler(recoverer, new FixedBackOff(interval, maxRetries));
    }
}
