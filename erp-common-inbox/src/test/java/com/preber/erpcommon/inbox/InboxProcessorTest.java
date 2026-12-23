package com.preber.erpcommon.inbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.preber.erpcommon.kafka.event.EventEnvelope;
import com.preber.erpcommon.testapp.InboxTestApplication;
import com.preber.erpcommon.testapp.StockService;
import com.preber.erpcommon.testapp.StockService.RejectedException;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(classes = InboxTestApplication.class)
@EnablePostgresTestContainer
class InboxProcessorTest {

    private static final String CONSUMER = "inventory.inbound";

    @Autowired
    private InboxProcessor inbox;
    @Autowired
    private StockService stocks;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private JdbcTemplate jdbc;

    private final EventEnvelope<String> command = EventEnvelope.command("INBOUND_REQUESTED", 1, "PURCHASE_ORDER",
            2001L, "입고", Instant.parse("2026-12-22T02:00:00Z"), UUID.randomUUID(), null);

    @BeforeEach
    void clear() {
        jdbc.execute("TRUNCATE inbox_events, test_stocks, test_results");
    }

    @Test
    @DisplayName("같은 메시지가 다시 오면 업무를 실행하지 않는다")
    void runsActionOnce() {
        assertThat(inbox.process(CONSUMER, command, () -> stocks.receive("입고"))).isTrue();
        assertThat(inbox.process(CONSUMER, command, () -> stocks.receive("입고"))).isFalse();

        assertThat(count("test_stocks")).isEqualTo(1);
    }

    @Test
    @DisplayName("소비자 이름이 다르면 같은 메시지를 각각 처리한다")
    void differentConsumersBothRun() {
        assertThat(inbox.process("inventory.inbound", command, () -> stocks.receive("입고"))).isTrue();
        assertThat(inbox.process("inventory.audit", command, () -> stocks.receive("감사"))).isTrue();

        assertThat(count("test_stocks")).isEqualTo(2);
    }

    @Test
    @DisplayName("업무가 실패하면 처리 기록도 남지 않아 다시 처리할 수 있다")
    void failureLeavesNoInboxRow() {
        assertThatThrownBy(() -> inbox.process(CONSUMER, command, () -> {
            stocks.receive("입고");
            throw new IllegalStateException("DB 장애");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(count("test_stocks")).isZero();
        assertThat(count("inbox_events")).isZero();

        assertThat(inbox.process(CONSUMER, command, () -> stocks.receive("입고"))).isTrue();
        assertThat(count("test_stocks")).isEqualTo(1);
    }

    @Test
    @DisplayName("같은 메시지를 동시에 처리해도 업무는 한 번만 실행된다")
    void concurrentDuplicatesRunOnce() throws Exception {
        List<Boolean> results = runWhileFirstIsProcessing(false);

        assertThat(results).containsExactly(true, false);
        assertThat(count("test_stocks")).isEqualTo(1);
    }

    @Test
    @DisplayName("먼저 처리하던 쪽이 롤백되면 기다리던 쪽이 이어서 처리한다")
    void secondRunsWhenFirstRollsBack() throws Exception {
        List<Boolean> results = runWhileFirstIsProcessing(true);

        assertThat(results).containsExactly(false, true);
        assertThat(count("test_stocks")).isEqualTo(1);
    }

    @Test
    @DisplayName("업무가 거절되면 변경은 롤백하고 거절 결과와 처리 기록만 남긴다")
    void recordsRejectionAfterRollback() {
        boolean processed = inbox.process(CONSUMER, command, () -> stocks.receiveThenReject("입고"),
                RejectedException.class,
                rejection -> jdbc.update("INSERT INTO test_results (memo) VALUES (?)", rejection.getMessage()));

        assertThat(processed).isTrue();
        assertThat(count("test_stocks")).isZero();
        assertThat(count("inbox_events")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT memo FROM test_results", String.class)).isEqualTo("창고가 없습니다.");

        assertThat(inbox.process(CONSUMER, command, () -> stocks.receive("입고"))).isFalse();
    }

    @Test
    @DisplayName("거절 결과를 남기다 실패하면 처리 기록도 남지 않는다")
    void rejectionRecordIsAtomic() {
        assertThatThrownBy(() -> inbox.process(CONSUMER, command, () -> stocks.receiveThenReject("입고"),
                RejectedException.class, rejection -> {
                    throw new IllegalStateException("결과 저장 실패");
                })).isInstanceOf(IllegalStateException.class);

        assertThat(count("inbox_events")).isZero();
    }

    @Test
    @DisplayName("거절로 정하지 않은 예외는 그대로 던져 재시도하게 한다")
    void otherExceptionsAreNotRejections() {
        assertThatThrownBy(() -> inbox.process(CONSUMER, command, () -> {
            throw new IllegalArgumentException("버그");
        }, RejectedException.class, rejection -> stocks.receive("호출되면 안 됨")))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(count("test_stocks")).isZero();
        assertThat(count("inbox_events")).isZero();
    }

    @Test
    @DisplayName("거절 처리는 이미 열린 트랜잭션 안에서 쓸 수 없다")
    void rejectsOuterTransactionForRejection() {
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> inbox.process(CONSUMER, command,
                () -> stocks.receive("입고"), RejectedException.class, rejection -> {
                }))).isInstanceOf(IllegalStateException.class);

        assertThat(count("test_stocks")).isZero();
    }

    @Test
    @DisplayName("보관 기간이 지난 처리 기록만 지운다")
    void deletesOldRecords() {
        inbox.process("old", command, () -> {
        });
        inbox.process("recent", command, () -> {
        });
        jdbc.update("UPDATE inbox_events SET processed_at = NOW() - INTERVAL '31 days' WHERE consumer_name = 'old'");

        assertThat(inbox.deleteProcessedBefore(Duration.ofDays(30), 1000)).isEqualTo(1);

        assertThat(jdbc.queryForList("SELECT consumer_name FROM inbox_events", String.class))
                .containsExactly("recent");
    }

    // 첫 번째가 업무를 실행하는 동안 두 번째가 같은 메시지를 처리하게 한다.
    private List<Boolean> runWhileFirstIsProcessing(boolean rollbackFirst) throws Exception {
        CountDownLatch firstStarted = new CountDownLatch(1);
        CountDownLatch finishFirst = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<Boolean> first = executor.submit(() -> {
                try {
                    return inbox.process(CONSUMER, command, () -> {
                        stocks.receive("첫 번째");
                        firstStarted.countDown();
                        await(finishFirst);
                        if (rollbackFirst) {
                            throw new IllegalStateException("실패");
                        }
                    });
                } catch (IllegalStateException exception) {
                    return false;
                }
            });
            assertThat(firstStarted.await(5, TimeUnit.SECONDS)).isTrue();
            Future<Boolean> second = executor.submit(
                    () -> inbox.process(CONSUMER, command, () -> stocks.receive("두 번째")));
            waitUntilBlocked();
            assertThat(second.isDone()).isFalse();
            finishFirst.countDown();
            return List.of(first.get(5, TimeUnit.SECONDS), second.get(5, TimeUnit.SECONDS));
        }
    }

    private void waitUntilBlocked() throws InterruptedException {
        for (int i = 0; i < 100; i++) {
            Long waiting = jdbc.queryForObject("SELECT COUNT(*) FROM pg_locks WHERE NOT granted", Long.class);
            if (waiting > 0) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("두 번째 처리가 잠금을 기다리지 않습니다.");
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private long count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
    }
}
