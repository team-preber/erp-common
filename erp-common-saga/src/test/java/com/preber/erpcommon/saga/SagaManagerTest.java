package com.preber.erpcommon.saga;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.preber.erpcommon.saga.exception.SagaErrorCode;
import com.preber.erpcommon.saga.exception.SagaException;
import com.preber.erpcommon.testapp.SagaTestApplication;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(classes = SagaTestApplication.class)
@EnablePostgresTestContainer
class SagaManagerTest {

    private static final ReceivingContext CONTEXT = new ReceivingContext(7L, List.of(1001L, 1002L));

    @Autowired
    private SagaManager sagas;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void clear() {
        jdbc.execute("TRUNCATE saga_instances");
    }

    private static SagaStart receiving(long purchaseOrderId) {
        return new SagaStart("PurchaseOrderReceiving", "PurchaseOrder", purchaseOrderId,
                "WAITING_INVENTORY_INBOUND", CONTEXT, Duration.ofMinutes(5));
    }

    private SagaInstance start(long purchaseOrderId) {
        return transaction.execute(status -> sagas.start(receiving(purchaseOrderId)));
    }

    private SagaInstance change(UUID sagaId, UnaryOperator<SagaInstance> change) {
        return transaction.execute(status -> change.apply(sagas.find(sagaId).orElseThrow()));
    }

    private SagaInstance find(UUID sagaId) {
        return sagas.find(sagaId).orElseThrow();
    }

    @Test
    @DisplayName("시작하면 진행 중 상태와 기한, 복구용 데이터를 저장한다")
    void startsRunning() {
        Instant before = Instant.now();

        SagaInstance saga = find(start(2001L).getSagaId());

        assertThat(saga.getStatus()).isEqualTo(SagaStatus.RUNNING);
        assertThat(saga.getSagaType()).isEqualTo("PurchaseOrderReceiving");
        assertThat(saga.getAggregateType()).isEqualTo("PurchaseOrder");
        assertThat(saga.getAggregateId()).isEqualTo(2001L);
        assertThat(saga.getCurrentStep()).isEqualTo("WAITING_INVENTORY_INBOUND");
        assertThat(saga.getVersion()).isZero();
        assertThat(saga.getDeadlineAt()).isBetween(
                before.plus(Duration.ofMinutes(5)).minusSeconds(1), Instant.now().plus(Duration.ofMinutes(5)).plusSeconds(1));
        assertThat(saga.getCompletedAt()).isNull();
        assertThat(sagas.readContext(saga, ReceivingContext.class)).isEqualTo(CONTEXT);
    }

    @Test
    @DisplayName("복구용 데이터와 기한 없이도 시작할 수 있다")
    void startsWithoutContextAndTimeout() {
        SagaInstance saga = transaction.execute(status -> sagas.start(
                new SagaStart("TYPE", "PurchaseOrder", 2001L, "STEP", null, null)));

        assertThat(find(saga.getSagaId()).getContext()).isNull();
        assertThat(find(saga.getSagaId()).getDeadlineAt()).isNull();
    }

    @Test
    @DisplayName("같은 주문에 진행 중인 Saga가 있으면 시작하지 못하고 트랜잭션은 계속 쓸 수 있다")
    void blocksSecondActiveSaga() {
        start(2001L);

        transaction.executeWithoutResult(status -> {
            assertThatThrownBy(() -> sagas.start(receiving(2001L)))
                    .isInstanceOfSatisfying(SagaException.class, exception ->
                            assertThat(exception.getErrorCode()).isEqualTo(SagaErrorCode.SAGA_ALREADY_ACTIVE));
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM saga_instances", Long.class)).isEqualTo(1);
        });
        assertThat(start(2002L).getStatus()).isEqualTo(SagaStatus.RUNNING);
    }

    @Test
    @DisplayName("실패로 끝난 주문은 새 Saga로 다시 시작할 수 있다")
    void allowsRestartAfterFailure() {
        SagaInstance failed = start(2001L);
        change(failed.getSagaId(), saga -> sagas.fail(saga, "창고가 없습니다."));

        assertThat(start(2001L).getSagaId()).isNotEqualTo(failed.getSagaId());
        assertThat(find(failed.getSagaId()).getLastError()).isEqualTo("창고가 없습니다.");
    }

    @Test
    @DisplayName("다음 단계로 옮기면 단계와 기한, 버전이 바뀐다")
    void movesToNextStep() {
        UUID sagaId = start(2001L).getSagaId();

        change(sagaId, saga -> sagas.moveTo(saga, "WAITING_SETTLEMENT", Duration.ofHours(1)));

        SagaInstance saga = find(sagaId);
        assertThat(saga.getStatus()).isEqualTo(SagaStatus.RUNNING);
        assertThat(saga.getCurrentStep()).isEqualTo("WAITING_SETTLEMENT");
        assertThat(saga.getVersion()).isEqualTo(1);
        assertThat(saga.getDeadlineAt()).isAfter(Instant.now().plus(Duration.ofMinutes(50)));
    }

    @Test
    @DisplayName("완료하면 기한을 지우고 완료 시각을 남긴다")
    void finishClearsDeadline() {
        UUID sagaId = start(2001L).getSagaId();

        change(sagaId, sagas::complete);

        SagaInstance saga = find(sagaId);
        assertThat(saga.getStatus()).isEqualTo(SagaStatus.COMPLETED);
        assertThat(saga.isActive()).isFalse();
        assertThat(saga.getDeadlineAt()).isNull();
        assertThat(saga.getCompletedAt()).isNotNull();
        assertThat(saga.getVersion()).isEqualTo(1);
    }

    @Test
    @DisplayName("보상을 시작하고 끝낼 수 있다")
    void compensates() {
        UUID sagaId = start(2001L).getSagaId();

        change(sagaId, saga -> sagas.startCompensation(saga, "CANCELING_INBOUND", Duration.ofMinutes(1), "입고 취소"));
        assertThat(find(sagaId).getStatus()).isEqualTo(SagaStatus.COMPENSATING);
        assertThat(find(sagaId).getLastError()).isEqualTo("입고 취소");
        change(sagaId, saga -> sagas.moveTo(saga, "REFUNDING", Duration.ofMinutes(1)));
        assertThat(find(sagaId).getStatus()).isEqualTo(SagaStatus.COMPENSATING);
        change(sagaId, sagas::completeCompensation);

        assertThat(find(sagaId).getStatus()).isEqualTo(SagaStatus.COMPENSATED);
    }

    @Test
    @DisplayName("끝난 Saga는 다시 바꿀 수 없다")
    void rejectsChangeAfterFinish() {
        UUID sagaId = start(2001L).getSagaId();
        change(sagaId, sagas::complete);

        assertThatThrownBy(() -> change(sagaId, saga -> sagas.fail(saga, "늦은 실패")))
                .isInstanceOf(IllegalStateException.class);
        assertThat(find(sagaId).getStatus()).isEqualTo(SagaStatus.COMPLETED);
    }

    @Test
    @DisplayName("다른 트랜잭션이 먼저 바꾼 Saga는 덮어쓰지 않는다")
    void staleVersionConflicts() {
        UUID sagaId = start(2001L).getSagaId();
        SagaInstance first = find(sagaId);
        SagaInstance second = find(sagaId);
        transaction.executeWithoutResult(status -> sagas.complete(first));

        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> sagas.fail(second, "실패")))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
        assertThat(find(sagaId).getStatus()).isEqualTo(SagaStatus.COMPLETED);
    }

    @Test
    @DisplayName("업무 변경과 함께 롤백된다")
    void rollsBackWithDomainChange() {
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            sagas.start(receiving(2001L));
            throw new IllegalStateException("업무 실패");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM saga_instances", Long.class)).isZero();
    }

    @Test
    @DisplayName("트랜잭션 밖에서는 시작하거나 바꿀 수 없다")
    void rejectsChangeOutsideTransaction() {
        assertThatThrownBy(() -> sagas.start(receiving(2001L))).isInstanceOf(IllegalStateException.class);
        SagaInstance saga = start(2001L);

        assertThatThrownBy(() -> sagas.complete(saga)).isInstanceOf(IllegalStateException.class);
        assertThat(find(saga.getSagaId()).getStatus()).isEqualTo(SagaStatus.RUNNING);
    }

    @Test
    @DisplayName("모르는 Saga는 빈 값으로 돌려준다")
    void findReturnsEmptyForUnknownSaga() {
        assertThat(sagas.find(UUID.randomUUID())).isEmpty();
    }

    record ReceivingContext(Long warehouseId, List<Long> itemIds) {
    }
}
