package com.preber.erpcommon.redis.autoconfigure;

import com.preber.erpcommon.redis.lock.LockMetrics;
import com.preber.erpcommon.redis.lock.MicrometerLockMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/**
 * Actuator로 지표를 모으는 서비스에 분산 락 지표를 등록한다.
 * Micrometer가 없는 서비스에서도 분산 락을 쓸 수 있도록 ErpLockAutoConfiguration과 분리한다.
 * MeterRegistry가 등록된 뒤에 조건을 확인해야 하므로 Boot의 지표 자동 설정 다음에 적용한다.
 */
@AutoConfiguration(afterName =
        "org.springframework.boot.micrometer.metrics.autoconfigure.CompositeMeterRegistryAutoConfiguration")
@ConditionalOnClass(MeterRegistry.class)
@ConditionalOnBean(MeterRegistry.class)
@ConditionalOnProperty(prefix = "erp.redis.lock", name = "enabled", havingValue = "true")
public class ErpLockMetricsAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    LockMetrics lockMetrics(MeterRegistry registry) {
        return new MicrometerLockMetrics(registry);
    }
}
