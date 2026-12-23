package com.preber.erpcommon.redis.autoconfigure;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.context.annotation.PropertySource;

@AutoConfiguration(before = DataRedisAutoConfiguration.class)
@PropertySource("classpath:erp-redis-defaults.properties")
public class ErpRedisConnectionAutoConfiguration {
}
