package com.preber.erpcommon.kafka.autoconfigure;

import com.preber.erpcommon.kafka.producer.ErpKafkaPublisher;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.PropertySource;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.converter.ByteArrayJacksonJsonMessageConverter;
import org.springframework.kafka.support.converter.RecordMessageConverter;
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
}
