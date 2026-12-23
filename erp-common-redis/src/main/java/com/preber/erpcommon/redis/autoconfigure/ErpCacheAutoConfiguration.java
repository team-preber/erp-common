package com.preber.erpcommon.redis.autoconfigure;

import com.preber.erpcommon.redis.cache.ErpCacheConfigurationFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.cache.autoconfigure.CacheAutoConfiguration;
import org.springframework.boot.cache.autoconfigure.RedisCacheManagerBuilderCustomizer;
import org.springframework.context.annotation.Bean;

@AutoConfiguration(before = CacheAutoConfiguration.class)
@ConditionalOnProperty(prefix = "spring.cache", name = "type", havingValue = "redis")
public class ErpCacheAutoConfiguration {

    @Bean
    RedisCacheManagerBuilderCustomizer erpCacheManagerCustomizer() {
        return builder -> builder
                .transactionAware()
                .disableCreateOnMissingCache();
    }

    @Bean
    @ConditionalOnMissingBean
    ErpCacheConfigurationFactory erpCacheConfigurationFactory(@Value("${spring.application.name}") String serviceName) {
        return new ErpCacheConfigurationFactory(serviceName);
    }
}
