package com.preber.erpcommon.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpcommon.kafka.event.EventEnvelope;
import com.preber.erpcommon.testapp.OutboxTestApplication;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(classes = OutboxTestApplication.class)
@EnablePostgresTestContainer
class OutboxOperationsTest {

    private static final String TOPIC = "erp.item.events";

    @Autowired
    private OutboxOperations operations;
    @Autowired
    private OutboxStore store;
    @Autowired
    private OutboxEventRepository repository;
    @Autowired
    private OutboxEventWriter writer;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private JdbcTemplate jdbc;

    private OutboxTestData data;

    @BeforeEach
    void setUp() {
        data = new OutboxTestData(writer, transaction, jdbc);
        data.clear();
    }

    @Test
    @DisplayName("발행에 실패한 메시지만 같은 eventId로 다시 발행 대기로 돌린다")
    void requeuesOnlyFailed() {
        EventEnvelope<Object> failed = data.save(TOPIC, 1);
        EventEnvelope<Object> published = data.save(TOPIC, 2);
        data.update(failed, "status = 'FAILED', attempt_count = 10, next_retry_at = NOW() + INTERVAL '1 day'");
        data.update(published, "status = 'PUBLISHED', published_at = NOW()");

        assertThat(operations.requeueFailed(failed.eventId())).isTrue();
        assertThat(operations.requeueFailed(published.eventId())).isFalse();

        assertThat(data.row(failed)).containsEntry("status", "PENDING").containsEntry("attempt_count", 0);
        assertThat(data.status(published)).isEqualTo("PUBLISHED");
        assertThat(store.claim(10, Duration.ofSeconds(60))).extracting(OutboxEvent::getEventId)
                .containsExactly(failed.eventId());
    }

    @Test
    @DisplayName("토픽 하나의 실패 메시지를 모두 다시 발행 대기로 돌린다")
    void requeuesAllFailedOfTopic() {
        EventEnvelope<Object> first = data.save(TOPIC, 1);
        EventEnvelope<Object> second = data.save(TOPIC, 2);
        EventEnvelope<Object> otherTopic = data.save("erp.other.events", 3);
        jdbc.update("UPDATE outbox_events SET status = 'FAILED', attempt_count = 10");

        assertThat(operations.requeueAllFailed(TOPIC)).isEqualTo(2);

        assertThat(data.status(first)).isEqualTo("PENDING");
        assertThat(data.status(second)).isEqualTo("PENDING");
        assertThat(data.status(otherTopic)).isEqualTo("FAILED");
    }

    @Test
    @DisplayName("보관 기간이 지난 발행 완료 메시지만 지운다")
    void deletesOnlyOldPublished() {
        EventEnvelope<Object> oldPublished = data.save(TOPIC, 1);
        EventEnvelope<Object> recentPublished = data.save(TOPIC, 2);
        EventEnvelope<Object> oldFailed = data.save(TOPIC, 3);
        data.update(oldPublished, "status = 'PUBLISHED', published_at = NOW() - INTERVAL '8 days'");
        data.update(recentPublished, "status = 'PUBLISHED', published_at = NOW() - INTERVAL '6 days'");
        data.update(oldFailed, "status = 'FAILED', created_at = NOW() - INTERVAL '30 days'");

        assertThat(store.deletePublishedBefore(Duration.ofDays(7), 1000)).isEqualTo(1);

        assertThat(repository.findAll()).extracting(OutboxEvent::getEventId)
                .containsExactlyInAnyOrder(recentPublished.eventId(), oldFailed.eventId());
    }

    @Test
    @DisplayName("한 번에 지우는 건수를 제한한다")
    void limitsDeletion() {
        for (int i = 0; i < 5; i++) {
            data.save(TOPIC, i);
        }
        jdbc.update("UPDATE outbox_events SET status = 'PUBLISHED', published_at = NOW() - INTERVAL '8 days'");

        assertThat(store.deletePublishedBefore(Duration.ofDays(7), 2)).isEqualTo(2);
        assertThat(repository.count()).isEqualTo(3);
    }

    @Test
    @DisplayName("대기와 실패 건수, 가장 오래된 대기 시간을 메트릭으로 보여 준다")
    void reportsBacklog() {
        EventEnvelope<Object> oldest = data.save(TOPIC, 1);
        EventEnvelope<Object> recent = data.save(TOPIC, 2);
        EventEnvelope<Object> failed = data.save(TOPIC, 3);
        data.update(oldest, "created_at = NOW() - INTERVAL '60 seconds'");
        data.update(recent, "created_at = NOW()");
        data.update(failed, "status = 'FAILED'");
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        OutboxMetrics metrics = new OutboxMetrics(store, registry);

        metrics.refresh();
        metrics.published();
        metrics.retried();
        metrics.failed();
        metrics.leaseExpired(3);

        assertThat(registry.get("erp.outbox.pending").gauge().value()).isEqualTo(2);
        assertThat(registry.get("erp.outbox.failed").gauge().value()).isEqualTo(1);
        assertThat(registry.get("erp.outbox.oldest.pending.age").gauge().value()).isBetween(59.0, 90.0);
        assertThat(registry.get("erp.outbox.publish").tag("result", "published").counter().count()).isEqualTo(1);
        assertThat(registry.get("erp.outbox.publish").tag("result", "retry").counter().count()).isEqualTo(1);
        assertThat(registry.get("erp.outbox.publish").tag("result", "failed").counter().count()).isEqualTo(1);
        assertThat(registry.get("erp.outbox.lease.expired").counter().count()).isEqualTo(3);

        data.clear();
        metrics.refresh();
        assertThat(registry.get("erp.outbox.oldest.pending.age").gauge().value()).isZero();
    }
}
