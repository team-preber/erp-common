package com.preber.erpcommon.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpcommon.kafka.event.EventEnvelope;
import com.preber.erpcommon.testapp.OutboxTestApplication;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.LongStream;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(classes = OutboxTestApplication.class)
@EnablePostgresTestContainer
class OutboxStoreTest {

    private static final String TOPIC = "erp.item.events";
    private static final Duration LEASE = Duration.ofSeconds(60);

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
    @DisplayName("선점하면 처리 중 상태와 선점 정보가 저장되고 저장한 순서로 돌려준다")
    void claimSetsLease() {
        EventEnvelope<Object> first = data.save(TOPIC, 1);
        EventEnvelope<Object> second = data.save(TOPIC, 2);
        EventEnvelope<Object> later = data.save(TOPIC, 3);
        data.update(later, "next_retry_at = NOW() + INTERVAL '1 minute'");

        List<OutboxEvent> claimed = store.claim(10, LEASE);

        assertThat(claimed).extracting(OutboxEvent::getEventId).containsExactly(first.eventId(), second.eventId());
        assertThat(data.row(first)).containsEntry("status", "PROCESSING").containsEntry("attempt_count", 1)
                .containsEntry("processing_token", claimed.getFirst().getProcessingToken());
        assertThat(data.row(first).get("locked_until")).isNotNull();
        assertThat(data.status(later)).isEqualTo("PENDING");
        assertThat(store.claim(10, LEASE)).isEmpty();
    }

    @Test
    @DisplayName("다른 트랜잭션이 잠근 행은 기다리지 않고 건너뛴다")
    void skipsRowsLockedByOthers() throws Exception {
        EventEnvelope<Object> locked = data.save(TOPIC, 1);
        EventEnvelope<Object> free = data.save(TOPIC, 2);
        CountDownLatch lockHeld = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newSingleThreadExecutor()) {
            Future<?> holder = executor.submit(() -> transaction.executeWithoutResult(status -> {
                jdbc.queryForList("SELECT id FROM outbox_events WHERE event_id = ? FOR UPDATE", locked.eventId());
                lockHeld.countDown();
                await(release);
            }));
            assertThat(lockHeld.await(5, TimeUnit.SECONDS)).isTrue();
            try {
                assertThat(store.claim(10, LEASE)).extracting(OutboxEvent::getEventId)
                        .containsExactly(free.eventId());
            } finally {
                release.countDown();
            }
            holder.get(5, TimeUnit.SECONDS);
        }
    }

    @Test
    @DisplayName("여러 인스턴스가 동시에 선점해도 같은 행을 가져가지 않는다")
    void twoWorkersNeverClaimSameRow() throws Exception {
        LongStream.rangeClosed(1, 200).forEach(id -> data.save(TOPIC, id));
        CountDownLatch start = new CountDownLatch(1);
        Callable<List<UUID>> worker = () -> {
            await(start);
            return Stream.generate(() -> store.claim(20, LEASE)).takeWhile(events -> !events.isEmpty())
                    .flatMap(List::stream).map(OutboxEvent::getEventId).toList();
        };
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<List<UUID>> first = executor.submit(worker);
            Future<List<UUID>> second = executor.submit(worker);
            start.countDown();

            List<UUID> claimed = Stream.concat(first.get(30, TimeUnit.SECONDS).stream(),
                    second.get(30, TimeUnit.SECONDS).stream()).toList();
            assertThat(claimed).doesNotHaveDuplicates();
        }
        // 서로 건너뛴 행이 남을 수 있으므로 한 번 더 선점해 빠진 행이 없는지 본다.
        store.claim(200, LEASE);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM outbox_events WHERE status = 'PROCESSING' AND attempt_count = 1", Long.class))
                .isEqualTo(200);
    }

    @Test
    @DisplayName("발행 결과를 기록하면 선점 정보를 지운다")
    void recordsResult() {
        EventEnvelope<Object> published = data.save(TOPIC, 1);
        EventEnvelope<Object> retried = data.save(TOPIC, 2);
        EventEnvelope<Object> failed = data.save(TOPIC, 3);
        List<OutboxEvent> claimed = store.claim(10, LEASE);

        assertThat(store.markPublished(claimed.get(0).getId(), claimed.get(0).getProcessingToken())).isTrue();
        assertThat(store.markForRetry(claimed.get(1).getId(), claimed.get(1).getProcessingToken(),
                Duration.ofMinutes(1), "브로커 오류")).isTrue();
        assertThat(store.markFailed(claimed.get(2).getId(), claimed.get(2).getProcessingToken(),
                "가".repeat(3000))).isTrue();

        assertThat(data.row(published)).containsEntry("status", "PUBLISHED").containsEntry("processing_token", null)
                .containsEntry("locked_until", null);
        assertThat(data.row(published).get("published_at")).isNotNull();
        assertThat(data.row(retried)).containsEntry("status", "PENDING").containsEntry("last_error", "브로커 오류")
                .containsEntry("processing_token", null);
        assertThat(store.claim(10, LEASE)).isEmpty();
        assertThat(data.row(failed)).containsEntry("status", "FAILED").containsEntry("processing_token", null);
        assertThat((String) data.row(failed).get("last_error")).hasSize(2000);
    }

    @Test
    @DisplayName("선점을 잃은 작업자는 결과를 기록하지 못한다")
    void staleTokenCannotComplete() {
        EventEnvelope<Object> envelope = data.save(TOPIC, 1);
        OutboxEvent stale = store.claim(10, LEASE).getFirst();
        data.expireLease(envelope);
        assertThat(store.recoverExpired(10)).isEqualTo(1);
        OutboxEvent current = store.claim(10, LEASE).getFirst();

        assertThat(store.markPublished(stale.getId(), stale.getProcessingToken())).isFalse();

        assertThat(data.row(envelope)).containsEntry("status", "PROCESSING")
                .containsEntry("processing_token", current.getProcessingToken());
    }

    @Test
    @DisplayName("선점이 만료되면 다시 대기 상태가 되고 시도 횟수를 다 썼으면 실패로 끝난다")
    void recoverExpiredRespectsMaxAttempts() {
        EventEnvelope<Object> retryable = data.save(TOPIC, 1);
        EventEnvelope<Object> exhausted = data.save(TOPIC, 2);
        EventEnvelope<Object> active = data.save(TOPIC, 3);
        store.claim(10, LEASE);
        data.expireLease(retryable);
        data.expireLease(exhausted);
        data.update(exhausted, "attempt_count = 10");

        assertThat(store.recoverExpired(10)).isEqualTo(2);

        assertThat(data.status(retryable)).isEqualTo("PENDING");
        assertThat(data.status(exhausted)).isEqualTo("FAILED");
        assertThat(data.row(exhausted).get("last_error")).isNotNull();
        assertThat(data.status(active)).isEqualTo("PROCESSING");
        assertThat(repository.count()).isEqualTo(3);
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    @DisplayName("발생 시각이 미래여도 대기 시간은 음수가 되지 않는다")
    void pendingAgeIsNotNegative() {
        EventEnvelope<Object> future = data.save(TOPIC, 1);
        data.update(future, "created_at = NOW() + INTERVAL '1 minute'");

        assertThat(store.backlog().oldestPendingAge()).isEqualTo(Duration.ZERO);
    }
}
