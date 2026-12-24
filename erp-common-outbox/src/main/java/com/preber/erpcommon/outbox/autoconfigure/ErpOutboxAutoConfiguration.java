package com.preber.erpcommon.outbox.autoconfigure;

import com.preber.erpcommon.kafka.autoconfigure.ErpKafkaAutoConfiguration;
import com.preber.erpcommon.kafka.producer.ErpKafkaPublisher;
import com.preber.erpcommon.kafka.support.PeriodicTask;
import com.preber.erpcommon.outbox.OutboxBackoff;
import com.preber.erpcommon.outbox.OutboxEventRepository;
import com.preber.erpcommon.outbox.OutboxEventWriter;
import com.preber.erpcommon.outbox.OutboxOperations;
import com.preber.erpcommon.outbox.OutboxProperties;
import com.preber.erpcommon.outbox.OutboxRelay;
import com.preber.erpcommon.outbox.OutboxRelayObserver;
import com.preber.erpcommon.outbox.OutboxStore;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.Assert;
import tools.jackson.databind.json.JsonMapper;

// 리포지토리 스캔 전에 패키지를 등록해야 서비스 설정 없이 공통 엔티티와 리포지토리를 찾는다.
@AutoConfiguration(before = DataJpaRepositoriesAutoConfiguration.class, after = ErpKafkaAutoConfiguration.class)
@AutoConfigurationPackage(basePackages = "com.preber.erpcommon.outbox")
@EnableConfigurationProperties(OutboxProperties.class)
public class ErpOutboxAutoConfiguration {

    private static final Duration CLEANUP_INTERVAL = Duration.ofHours(1);
    private static final int CLEANUP_BATCH_SIZE = 1000;

    @Bean
    @ConditionalOnMissingBean
    OutboxEventWriter outboxEventWriter(OutboxEventRepository repository, JsonMapper jsonMapper,
                                        ObjectProvider<Clock> clock) {
        return new OutboxEventWriter(repository, jsonMapper, clock.getIfUnique(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnMissingBean
    OutboxStore outboxStore(OutboxEventRepository repository, PlatformTransactionManager transactionManager,
                            ObjectProvider<Clock> clock) {
        return new OutboxStore(repository, new TransactionTemplate(transactionManager),
                clock.getIfUnique(Clock::systemUTC));
    }

    @Bean
    @ConditionalOnMissingBean
    OutboxBackoff outboxBackoff(OutboxProperties properties) {
        return new OutboxBackoff(properties.initialBackoff(), properties.maxBackoff());
    }

    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(ErpKafkaPublisher.class)
    OutboxRelay outboxRelay(OutboxStore store, ErpKafkaPublisher publisher, OutboxBackoff backoff,
                            OutboxProperties properties, ObjectProvider<OutboxRelayObserver> observers) {
        return new OutboxRelay(store, publisher, backoff, properties, observers.orderedStream().toList());
    }

    @Bean
    @ConditionalOnProperty(prefix = "erp.outbox.relay", name = "enabled", havingValue = "true", matchIfMissing = true)
    PeriodicTask outboxRelayTask(ObjectProvider<OutboxRelay> relays, ObjectProvider<ErpKafkaPublisher> publishers,
                                 OutboxProperties properties) {
        // 메시지가 쌓이기만 하고 나가지 않는 상태로 뜨지 않게 기동할 때 막는다.
        OutboxRelay relay = relays.getIfAvailable();
        Assert.state(relay != null, "Outbox 메시지를 발행할 Kafka 설정이 없습니다. erp.kafka.enabled를 켜거나, "
                + "이 인스턴스에서 발행하지 않으려면 erp.outbox.relay.enabled=false로 설정하세요.");
        ErpKafkaPublisher publisher = publishers.getIfAvailable();
        Assert.state(publisher == null || !publisher.requiresTransaction(),
                "Outbox 발행은 Kafka 트랜잭션을 지원하지 않습니다. spring.kafka.producer.transaction-id-prefix를 빼거나 "
                        + "erp.outbox.relay.enabled=false로 설정하세요.");
        return new PeriodicTask("erp-outbox-relay", properties.pollInterval(), relay::run);
    }

    @Bean
    @ConditionalOnProperty(prefix = "erp.outbox.relay", name = "enabled", havingValue = "true", matchIfMissing = true)
    PeriodicTask outboxCleanupTask(OutboxStore store, OutboxProperties properties) {
        return new PeriodicTask("erp-outbox-cleanup", CLEANUP_INTERVAL, stopping -> {
            int deleted;
            do {
                deleted = store.deletePublishedBefore(properties.retention(), CLEANUP_BATCH_SIZE);
            } while (deleted == CLEANUP_BATCH_SIZE && !stopping.getAsBoolean());
        });
    }

    @Bean
    @ConditionalOnMissingBean
    OutboxOperations outboxOperations(OutboxStore store) {
        return new OutboxOperations(store);
    }
}
