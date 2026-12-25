package com.preber.erpcommon.redis.autoconfigure;

import com.preber.erpcommon.redis.cache.ErpCacheConfigurationFactory;
import com.preber.erpcommon.redis.cache.RootCauseLoggingCacheErrorHandler;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.cache.autoconfigure.CacheAutoConfiguration;
import org.springframework.boot.cache.autoconfigure.RedisCacheManagerBuilderCustomizer;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.interceptor.CacheErrorHandler;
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

    // 캐시는 부가 기능이므로 캐시 애너테이션에서 난 Redis 오류는 로그만 남기고 원래 메서드를 실행한다.
    @Bean
    @ConditionalOnMissingBean
    CachingConfigurer erpCachingConfigurer() {
        return new CachingConfigurer() {
            @Override
            public CacheErrorHandler errorHandler() {
                return new RootCauseLoggingCacheErrorHandler();
            }
        };
    }
}
