package com.preber.erpcommon.saga.autoconfigure;

import com.preber.erpcommon.kafka.support.PeriodicTask;
import com.preber.erpcommon.saga.SagaDeadlineHandler;
import com.preber.erpcommon.saga.SagaDeadlineMonitor;
import com.preber.erpcommon.saga.SagaInstanceRepository;
import com.preber.erpcommon.saga.SagaManager;
import com.preber.erpcommon.saga.SagaProperties;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

// 리포지토리 스캔 전에 패키지를 등록해야 서비스 설정 없이 공통 엔티티와 리포지토리를 찾는다.
@AutoConfiguration(before = DataJpaRepositoriesAutoConfiguration.class)
@AutoConfigurationPackage(basePackages = "com.preber.erpcommon.saga")
@EnableConfigurationProperties(SagaProperties.class)
public class ErpSagaAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    SagaManager sagaManager(SagaInstanceRepository repository, JsonMapper jsonMapper, ObjectProvider<Clock> clock) {
        return new SagaManager(repository, jsonMapper, clock.getIfUnique(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnMissingBean
    SagaDeadlineMonitor sagaDeadlineMonitor(SagaInstanceRepository repository,
                                            PlatformTransactionManager transactionManager,
                                            ObjectProvider<Clock> clock,
                                            ObjectProvider<SagaDeadlineHandler> handlers,
                                            SagaProperties properties) {
        return new SagaDeadlineMonitor(repository, new TransactionTemplate(transactionManager),
                clock.getIfUnique(Clock::systemUTC), handlers.orderedStream().toList(), properties);
    }

    @Bean
    @ConditionalOnProperty(prefix = "erp.saga.deadline", name = "enabled", havingValue = "true", matchIfMissing = true)
    PeriodicTask sagaDeadlineTask(SagaDeadlineMonitor monitor, SagaProperties properties) {
        return new PeriodicTask("erp-saga-deadline", properties.deadline().pollInterval(), monitor::checkOnce);
    }
}
