package com.preber.erpcommon.redis.autoconfigure;

import io.lettuce.core.ClientOptions.DisconnectedBehavior;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.data.redis.autoconfigure.LettuceClientOptionsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.PropertySource;

@AutoConfiguration(before = DataRedisAutoConfiguration.class)
@PropertySource("classpath:erp-redis-defaults.properties")
public class ErpRedisConnectionAutoConfiguration {

    // 연결이 끊긴 동안 명령마다 timeout까지 기다리면 호출한 쪽이 잡고 있는 DB 연결까지 막힌다. 바로 실패시킨다.
    @Bean
    LettuceClientOptionsBuilderCustomizer erpLettuceClientOptionsCustomizer() {
        return builder -> builder.disconnectedBehavior(DisconnectedBehavior.REJECT_COMMANDS);
    }
}
