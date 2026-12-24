package com.preber.erpcommon.outbox.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.preber.erpcommon.kafka.producer.ErpKafkaPublisher;
import com.preber.erpcommon.kafka.support.PeriodicTask;
import com.preber.erpcommon.outbox.OutboxEvent;
import com.preber.erpcommon.outbox.OutboxEventRepository;
import com.preber.erpcommon.outbox.OutboxEventWriter;
import com.preber.erpcommon.outbox.OutboxMetrics;
import com.preber.erpcommon.outbox.OutboxRelay;
import com.preber.erpcommon.outbox.OutboxRelayObserver;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

class ErpOutboxAutoConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    ErpOutboxAutoConfiguration.class, ErpOutboxMetricsAutoConfiguration.class))
            .withBean(OutboxEventRepository.class, () -> mock(OutboxEventRepository.class))
            .withBean(PlatformTransactionManager.class, () -> mock(PlatformTransactionManager.class))
            .withBean(ErpKafkaPublisher.class, () -> mock(ErpKafkaPublisher.class))
            .withBean(JsonMapper.class, () -> JsonMapper.builder().build());

    private final ApplicationContextRunner withoutKafka = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ErpOutboxAutoConfiguration.class))
            .withBean(OutboxEventRepository.class, () -> mock(OutboxEventRepository.class))
            .withBean(PlatformTransactionManager.class, () -> mock(PlatformTransactionManager.class))
            .withBean(JsonMapper.class, () -> JsonMapper.builder().build());

    @Test
    @DisplayName("Micrometer가 없어도 저장과 발행 빈을 등록한다")
    void startsWithoutMicrometer() {
        contextRunner.withClassLoader(new FilteredClassLoader(MeterRegistry.class)).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(OutboxEventWriter.class).hasSingleBean(OutboxRelay.class);
            assertThat(context).hasBean("outboxRelayTask").hasBean("outboxCleanupTask");
        });
    }

    @Test
    @DisplayName("MeterRegistry 빈이 없으면 메트릭만 빠진다")
    void startsWithoutMeterRegistryBean() {
        contextRunner.run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(OutboxMetrics.class)
                .hasBean("outboxRelayTask"));
    }

    @Test
    @DisplayName("MeterRegistry가 있으면 메트릭을 등록한다")
    void registersMetrics() {
        contextRunner.withBean(MeterRegistry.class, SimpleMeterRegistry::new).run(context -> {
            assertThat(context).hasSingleBean(OutboxMetrics.class);
            assertThat(context.getBean(MeterRegistry.class).find("erp.outbox.pending").gauge()).isNotNull();
        });
    }

    @Test
    @DisplayName("발행을 끄면 저장 기능만 남는다")
    void relayCanBeDisabled() {
        contextRunner.withPropertyValues("erp.outbox.relay.enabled=false")
                .withBean(MeterRegistry.class, SimpleMeterRegistry::new)
                .run(context -> assertThat(context).hasSingleBean(OutboxEventWriter.class)
                        .doesNotHaveBean(PeriodicTask.class));
    }

    @Test
    @DisplayName("Kafka 공통 설정을 꺼도 발행을 함께 끄면 저장은 할 수 있다")
    void writesWithoutKafka() {
        withoutKafka.withPropertyValues("erp.outbox.relay.enabled=false")
                .run(context -> assertThat(context).hasNotFailed().hasSingleBean(OutboxEventWriter.class)
                        .doesNotHaveBean(OutboxRelay.class));
    }

    @Test
    @DisplayName("발행할 Kafka 설정이 없으면 발행을 끄는 방법을 알려 주며 기동에 실패한다")
    void explainsMissingKafka() {
        withoutKafka.run(context -> assertThat(context).getFailure().rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("erp.outbox.relay.enabled=false"));
    }

    @Test
    @DisplayName("Kafka 트랜잭션을 켠 채 발행하려 하면 원인을 알려 주며 기동에 실패한다")
    void rejectsTransactionalKafka() {
        KafkaTemplate<String, byte[]> template = new KafkaTemplate<>(transactionalProducerFactory());
        ApplicationContextRunner runner = withoutKafka.withBean(ErpKafkaPublisher.class,
                () -> new ErpKafkaPublisher(template, JsonMapper.builder().build()));

        runner.run(context -> assertThat(context).getFailure().rootCause()
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("spring.kafka.producer.transaction-id-prefix"));
        runner.withPropertyValues("erp.outbox.relay.enabled=false")
                .run(context -> assertThat(context).hasNotFailed());
    }

    @Test
    @DisplayName("서비스가 등록한 관찰자와 메트릭에 모두 알린다")
    void notifiesEveryObserver() {
        AtomicInteger expired = new AtomicInteger();
        contextRunner.withBean(MeterRegistry.class, SimpleMeterRegistry::new)
                .withBean("alarm", OutboxRelayObserver.class, () -> new OutboxRelayObserver() {
                    @Override
                    public void leaseExpired(int count) {
                        expired.addAndGet(count);
                    }
                })
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    // 발행, 정리, 지표 스레드가 같은 mock을 부르면 스터빙이 깨지므로 모두 멈춘 뒤 확인한다.
                    context.getBeansOfType(PeriodicTask.class).values().forEach(PeriodicTask::stop);
                    when(context.getBean(OutboxEventRepository.class).findExpired(any(), anyInt()))
                            .thenReturn(List.of(mock(OutboxEvent.class)));

                    context.getBean(OutboxRelay.class).run(() -> true);

                    assertThat(expired).hasValue(1);
                    assertThat(context.getBean(MeterRegistry.class).counter("erp.outbox.lease.expired").count())
                            .isEqualTo(1);
                });
    }

    private static DefaultKafkaProducerFactory<String, byte[]> transactionalProducerFactory() {
        DefaultKafkaProducerFactory<String, byte[]> factory = new DefaultKafkaProducerFactory<>(Map.of());
        factory.setTransactionIdPrefix("tx-");
        return factory;
    }
}
