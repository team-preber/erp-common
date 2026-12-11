package com.preber.erpcommon.web.autoconfigure;

import com.preber.erpcommon.web.jackson.SeoulInstantSerializer;
import java.time.Instant;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import tools.jackson.databind.module.SimpleModule;

/**
 * 모든 서비스의 JSON 응답에서 일시(Instant)를 서울 현지 시각과 해당 시점의 오프셋으로 내보낸다.
 * 요청의 일시는 Jackson 기본 동작대로 Z, +09:00 등 어떤 오프셋이든 같은 순간으로 읽는다.
 */
@AutoConfiguration
@ConditionalOnClass(JsonMapperBuilderCustomizer.class)
    public class ErpJacksonAutoConfiguration {

    @Bean
    JsonMapperBuilderCustomizer erpSeoulInstantCustomizer() {
        SimpleModule module = new SimpleModule("ErpSeoulInstantModule")
                .addSerializer(Instant.class, new SeoulInstantSerializer()); // Instant 타입을 커스텀 Serializer에 연결
        return builder -> builder.addModule(module);
    }
}
