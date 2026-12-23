package com.preber.erpcommon.saga;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.preber.erpcommon.testapp.SagaTestApplication;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(classes = SagaTestApplication.class)
@EnablePostgresTestContainer
class SagaDeadlineMonitorTest {

    private static final String TYPE = "PURCHASE_ORDER_RECEIVING";

    @Autowired
    private SagaManager sagas;
    @Autowired
    private SagaInstanceRepository repository;
    @Autowired
    private SagaProperties properties;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private JdbcTemplate jdbc;

    private final List<UUID> checked = new CopyOnWriteArrayList<>();

    @BeforeEach
    void clear() {
        jdbc.execute("TRUNCATE saga_instances");
    }

    private SagaDeadlineMonitor monitor(SagaDeadlineHandler... handlers) {
        return new SagaDeadlineMonitor(repository, transaction, Clock.systemUTC(), List.of(handlers), properties);
    }

    private static SagaDeadlineHandler handler(String type, Consumer<SagaInstance> action) {
        return new SagaDeadlineHandler() {
            @Override
            public String sagaType() {
                return type;
            }

            @Override
            public void onDeadline(SagaInstance saga) {
                action.accept(saga);
            }
        };
    }

    private SagaDeadlineHandler recording() {
        return handler(TYPE, saga -> checked.add(saga.getSagaId()));
    }

    private UUID overdue(String type, long aggregateId) {
        UUID sagaId = transaction.execute(status -> sagas.start(new SagaStart(type, "PURCHASE_ORDER", aggregateId,
                "WAITING_INVENTORY_INBOUND", null, Duration.ofMinutes(5)))).getSagaId();
        jdbc.update("UPDATE saga_instances SET deadline_at = NOW() - make_interval(secs => ?) WHERE saga_id = ?",
                100 - aggregateId, sagaId);
        return sagaId;
    }

    @Test
    @DisplayName("기한이 지나도 상태와 버전은 바꾸지 않고 다음 확인 시각만 미룬다")
    void deadlineDoesNotChangeStatus() {
        UUID sagaId = overdue(TYPE, 1);
        SagaInstance beforeCheck = sagas.find(sagaId).orElseThrow();
        SagaDeadlineMonitor monitor = monitor(handler(TYPE, saga -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            checked.add(saga.getSagaId());
        }));

        assertThat(monitor.checkOnce(() -> false)).isEqualTo(1);
        assertThat(monitor.checkOnce(() -> false)).isZero();

        assertThat(checked).containsExactly(sagaId);
        SagaInstance saga = sagas.find(sagaId).orElseThrow();
        assertThat(saga.getStatus()).isEqualTo(SagaStatus.RUNNING);
        assertThat(saga.getVersion()).isEqualTo(beforeCheck.getVersion());
        assertThat(saga.getDeadlineAt()).isBetween(Instant.now().plusSeconds(50), Instant.now().plusSeconds(61));
    }

    @Test
    @DisplayName("기한을 미루는 사이 도착한 정상 결과는 충돌 없이 완료된다")
    void resultArrivingDuringCheckSucceeds() {
        UUID sagaId = overdue(TYPE, 1);
        SagaInstance readBeforeCheck = sagas.find(sagaId).orElseThrow();
        monitor(recording()).checkOnce(() -> false);

        transaction.executeWithoutResult(status -> sagas.complete(readBeforeCheck));

        assertThat(sagas.find(sagaId).orElseThrow().getStatus()).isEqualTo(SagaStatus.COMPLETED);
    }

    @Test
    @DisplayName("여러 인스턴스가 동시에 확인해도 Saga 하나는 한 번만 넘긴다")
    void twoPodsDoNotCheckSameSaga() throws Exception {
        for (long id = 1; id <= 20; id++) {
            overdue(TYPE, id);
        }
        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Callable<Integer> check = () -> monitor(recording()).checkOnce(() -> false);
            for (Future<Integer> future : executor.invokeAll(List.of(check, check))) {
                future.get();
            }
        }
        monitor(recording()).checkOnce(() -> false);

        assertThat(checked).hasSize(20).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("한 Saga의 확인이 실패해도 나머지를 확인하고 실패한 것은 나중에 다시 확인한다")
    void handlerFailureDoesNotStopOthers() {
        UUID failing = overdue(TYPE, 1);
        UUID next = overdue(TYPE, 2);
        SagaDeadlineMonitor monitor = monitor(handler(TYPE, saga -> {
            checked.add(saga.getSagaId());
            if (saga.getSagaId().equals(failing)) {
                throw new IllegalStateException("재고 서비스 응답 없음");
            }
        }));

        assertThat(monitor.checkOnce(() -> false)).isEqualTo(2);

        assertThat(checked).containsExactly(failing, next);
        assertThat(sagas.find(failing).orElseThrow().getDeadlineAt()).isAfter(Instant.now());
    }

    @Test
    @DisplayName("끝났거나 기한이 없는 Saga, 확인할 핸들러가 없는 유형은 건너뛴다")
    void ignoresIrrelevantSagas() {
        UUID finished = overdue(TYPE, 1);
        jdbc.update("UPDATE saga_instances SET status = 'COMPLETED' WHERE saga_id = ?", finished);
        UUID withoutDeadline = overdue(TYPE, 2);
        jdbc.update("UPDATE saga_instances SET deadline_at = NULL WHERE saga_id = ?", withoutDeadline);
        UUID otherType = overdue("OTHER_TYPE", 3);
        Instant otherDeadline = sagas.find(otherType).orElseThrow().getDeadlineAt();

        assertThat(monitor(recording()).checkOnce(() -> false)).isZero();
        assertThat(monitor().checkOnce(() -> false)).isZero();

        assertThat(checked).isEmpty();
        assertThat(sagas.find(otherType).orElseThrow().getDeadlineAt()).isEqualTo(otherDeadline);
    }

    @Test
    @DisplayName("같은 유형의 핸들러를 두 개 등록할 수 없다")
    void rejectsDuplicateHandlers() {
        assertThatThrownBy(() -> monitor(recording(), recording())).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("확인이 느려도 차례가 오지 않은 Saga를 다른 인스턴스와 겹쳐 확인하지 않는다")
    void slowHandlerDoesNotOverlapWithOtherInstance() {
        UUID slow = overdue(TYPE, 1);
        overdue(TYPE, 2);
        overdue(TYPE, 3);
        SagaProperties shortRecheck = new SagaProperties(
                new SagaProperties.Deadline(true, Duration.ofSeconds(30), Duration.ofMillis(100), 50));
        SagaDeadlineMonitor otherInstance = new SagaDeadlineMonitor(repository, transaction, Clock.systemUTC(),
                List.of(recording()), shortRecheck);
        SagaDeadlineMonitor monitor = new SagaDeadlineMonitor(repository, transaction, Clock.systemUTC(),
                List.of(handler(TYPE, saga -> {
                    checked.add(saga.getSagaId());
                    if (saga.getSagaId().equals(slow)) {
                        sleep(200);
                        otherInstance.checkOnce(() -> false);
                    }
                })), shortRecheck);

        monitor.checkOnce(() -> false);

        assertThat(checked).filteredOn(sagaId -> !sagaId.equals(slow)).hasSize(2).doesNotHaveDuplicates();
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
