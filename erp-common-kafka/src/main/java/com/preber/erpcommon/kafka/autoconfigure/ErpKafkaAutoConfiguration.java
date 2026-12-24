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
import org.springframework.util.backoff.BackOff;
import org.springframework.util.backoff.ExponentialBackOff;
import tools.jackson.core.JacksonException;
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
            @Value("${erp.kafka.retry.max-interval-ms}") long maxInterval,
            @Value("${erp.kafka.retry.max-retries}") long maxRetries) {
        Assert.isTrue(interval >= 0, "erp.kafka.retry.interval-ms는 0 이상이어야 합니다.");
        Assert.isTrue(maxInterval >= interval, "erp.kafka.retry.max-interval-ms는 interval-ms 이상이어야 합니다.");
        Assert.isTrue(maxRetries >= 0, "erp.kafka.retry.max-retries는 0 이상이어야 합니다.");

        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate);

        // 원본과 같은 번호의 파티션이 DLT에 없으면 Kafka가 고른다. DLT 발행 실패는 복구 성공으로 처리하지 않는다.
        recoverer.setFailIfSendResultIsError(true);

        DefaultErrorHandler errorHandler =
                new DefaultErrorHandler(recoverer, retryBackOff(interval, maxInterval, maxRetries));
        // 리스너에서 payload를 변환하다 실패한 메시지는 다시 시도해도 같으므로 바로 DLT로 보낸다.
        errorHandler.addNotRetryableExceptions(JacksonException.class);
        return errorHandler;
    }

    // 여러 서버가 같은 시각에 다시 시도하지 않도록 간격을 20% 안에서 흔든다.
    static BackOff retryBackOff(long interval, long maxInterval, long maxRetries) {
        ExponentialBackOff backOff = new ExponentialBackOff(interval, 2);
        backOff.setMaxInterval(maxInterval);
        backOff.setMaxAttempts(maxRetries);
        backOff.setJitter(interval / 5);
        return backOff;
    }
}
