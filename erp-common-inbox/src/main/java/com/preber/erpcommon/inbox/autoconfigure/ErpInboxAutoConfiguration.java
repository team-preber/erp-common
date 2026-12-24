package com.preber.erpcommon.inbox.autoconfigure;

import com.preber.erpcommon.inbox.InboxEventRepository;
import com.preber.erpcommon.inbox.InboxProcessor;
import com.preber.erpcommon.inbox.InboxProperties;
import com.preber.erpcommon.kafka.support.PeriodicTask;
import java.time.Clock;
import java.time.Duration;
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

// 리포지토리 스캔 전에 패키지를 등록해야 서비스 설정 없이 공통 엔티티와 리포지토리를 찾는다.
@AutoConfiguration(before = DataJpaRepositoriesAutoConfiguration.class)
@AutoConfigurationPackage(basePackages = "com.preber.erpcommon.inbox")
@EnableConfigurationProperties(InboxProperties.class)
public class ErpInboxAutoConfiguration {

    private static final Duration CLEANUP_INTERVAL = Duration.ofHours(1);
    private static final int CLEANUP_BATCH_SIZE = 1000;

    @Bean
    @ConditionalOnMissingBean
    InboxProcessor inboxProcessor(InboxEventRepository repository, PlatformTransactionManager transactionManager,
                                  ObjectProvider<Clock> clock) {
        return new InboxProcessor(repository, new TransactionTemplate(transactionManager),
                clock.getIfUnique(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnProperty(prefix = "erp.inbox.cleanup", name = "enabled", havingValue = "true", matchIfMissing = true)
    PeriodicTask inboxCleanupTask(InboxProcessor inbox, InboxProperties properties) {
        return new PeriodicTask("erp-inbox-cleanup", CLEANUP_INTERVAL, stopping -> {
            int deleted;
            do {
                deleted = inbox.deleteProcessedBefore(properties.retention(), CLEANUP_BATCH_SIZE);
            } while (deleted == CLEANUP_BATCH_SIZE && !stopping.getAsBoolean());
        });
    }
}
