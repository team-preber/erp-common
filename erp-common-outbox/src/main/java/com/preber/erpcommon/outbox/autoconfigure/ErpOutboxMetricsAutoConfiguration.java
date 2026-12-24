package com.preber.erpcommon.outbox.autoconfigure;

import com.preber.erpcommon.kafka.support.PeriodicTask;
import com.preber.erpcommon.outbox.OutboxMetrics;
import com.preber.erpcommon.outbox.OutboxStore;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

@AutoConfiguration(after = ErpOutboxAutoConfiguration.class,
        afterName = "org.springframework.boot.micrometer.metrics.autoconfigure.CompositeMeterRegistryAutoConfiguration")
@ConditionalOnClass(MeterRegistry.class)
@ConditionalOnBean(MeterRegistry.class)
@ConditionalOnProperty(prefix = "erp.outbox.relay", name = "enabled", havingValue = "true", matchIfMissing = true)
public class ErpOutboxMetricsAutoConfiguration {

    private static final Duration REFRESH_INTERVAL = Duration.ofSeconds(15);

    @Bean
    @ConditionalOnMissingBean
    OutboxMetrics outboxMetrics(OutboxStore store, MeterRegistry registry) {
        return new OutboxMetrics(store, registry);
    }

    @Bean
    PeriodicTask outboxMetricsTask(OutboxMetrics metrics) {
        return new PeriodicTask("erp-outbox-metrics", REFRESH_INTERVAL, metrics::refresh);
    }
}
