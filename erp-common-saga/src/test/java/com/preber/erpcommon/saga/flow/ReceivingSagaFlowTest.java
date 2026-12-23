package com.preber.erpcommon.saga.flow;

import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpcommon.kafka.event.EventEnvelope;
import com.preber.erpcommon.outbox.OutboxEventWriter;
import com.preber.erpcommon.saga.SagaInstance;
import com.preber.erpcommon.saga.SagaManager;
import com.preber.erpcommon.saga.SagaStatus;
import com.preber.erpcommon.testapp.flow.InventoryParticipant;
import com.preber.erpcommon.testapp.flow.ReceivingFlowApplication;
import com.preber.erpcommon.testapp.flow.ReceivingFlowApplication.InboundResult;
import com.preber.erpcommon.testapp.flow.ReceivingSaga;
import com.preber.erpcommon.testsupport.container.EnableKafkaTestContainer;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest(classes = ReceivingFlowApplication.class, properties = {
        "erp.outbox.relay.enabled=true",
        "erp.outbox.poll-interval=100ms",
        "erp.kafka.retry.interval-ms=100"
})
@EnablePostgresTestContainer
@EnableKafkaTestContainer
class ReceivingSagaFlowTest {

    private static final long WAREHOUSE = 7L;

    @Autowired
    private ReceivingSaga receivingSaga;
    @Autowired
    private InventoryParticipant inventory;
    @Autowired
    private SagaManager sagas;
    @Autowired
    private OutboxEventWriter outbox;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("재고 반영에 성공하면 주문이 입고 완료되고 Saga가 끝난다")
    void completesWhenInventorySucceeds() {
        UUID sagaId = receivingSaga.start(1L, WAREHOUSE, 10);

        waitForFinish(sagaId);

        assertThat(saga(sagaId).getStatus()).isEqualTo(SagaStatus.COMPLETED);
        assertThat(orderStatus(1L)).isEqualTo("RECEIVED");
        assertThat(receivedQuantity(1L)).isEqualTo(10);
        assertThat(jdbc.queryForList("SELECT event_type FROM outbox_events WHERE correlation_id = ? ORDER BY id",
                String.class, sagaId)).containsExactly("INBOUND_REQUESTED", "INBOUND_COMPLETED");
    }

    @Test
    @DisplayName("재고 서비스가 거절하면 재고는 그대로이고 주문은 입고 전 상태로 돌아간다")
    void failsWhenInventoryRejects() {
        UUID sagaId = receivingSaga.start(2L, InventoryParticipant.UNKNOWN_WAREHOUSE, 10);

        waitForFinish(sagaId);

        assertThat(saga(sagaId).getStatus()).isEqualTo(SagaStatus.FAILED);
        assertThat(saga(sagaId).getLastError()).isEqualTo("창고가 없습니다.");
        assertThat(orderStatus(2L)).isEqualTo("CONFIRMED");
        assertThat(receivedQuantity(2L)).isZero();
    }

    @Test
    @DisplayName("같은 명령이 다시 전달돼도 재고는 한 번만 늘고 결과도 한 번만 보낸다")
    void redeliveredCommandAddsStockOnce() {
        UUID sagaId = receivingSaga.start(3L, WAREHOUSE, 10);
        waitForFinish(sagaId);
        int handled = inventory.handledCommands.get();

        jdbc.update("UPDATE outbox_events SET status = 'PENDING' WHERE correlation_id = ? AND message_type = 'COMMAND'",
                sagaId);
        waitUntil(() -> inventory.handledCommands.get() > handled);

        assertThat(receivedQuantity(3L)).isEqualTo(10);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM outbox_events WHERE correlation_id = ? AND event_type = 'INBOUND_COMPLETED'",
                Long.class, sagaId)).isEqualTo(1);
    }

    @Test
    @DisplayName("재고 반영 뒤 주문 완료가 실패하면 되돌리지 않고 완료될 때까지 재시도한다")
    void retriesUntilProcurementCompletes() {
        receivingSaga.failNextResults(2);
        UUID sagaId = receivingSaga.start(4L, WAREHOUSE, 10);

        waitForFinish(sagaId);

        assertThat(receivingSaga.failuresLeft()).isZero();
        assertThat(saga(sagaId).getStatus()).isEqualTo(SagaStatus.COMPLETED);
        assertThat(orderStatus(4L)).isEqualTo("RECEIVED");
        assertThat(receivedQuantity(4L)).isEqualTo(10);
    }

    @Test
    @DisplayName("끝난 Saga나 모르는 Saga의 결과는 오류 없이 무시한다")
    void ignoresLateResultOfFinishedSaga() {
        UUID sagaId = receivingSaga.start(5L, WAREHOUSE, 10);
        waitForFinish(sagaId);
        waitUntil(() -> receivingSaga.handledResults() > 0);
        int handled = receivingSaga.handledResults();

        sendLateFailure(5L, sagaId);
        sendLateFailure(6L, UUID.randomUUID());
        // onResult가 예외 없이 끝난 횟수라 두 건 모두 DLT로 가지 않았다는 뜻이다.
        waitUntil(() -> receivingSaga.handledResults() >= handled + 2);

        assertThat(saga(sagaId).getStatus()).isEqualTo(SagaStatus.COMPLETED);
        assertThat(orderStatus(5L)).isEqualTo("RECEIVED");
    }

    private void sendLateFailure(long purchaseOrderId, UUID sagaId) {
        InboundResult payload = new InboundResult(purchaseOrderId, "늦은 결과");
        EventEnvelope<InboundResult> command = EventEnvelope.command("INBOUND_REQUESTED", 1, "PURCHASE_ORDER",
                purchaseOrderId, payload, Instant.now(), sagaId, null);
        transaction.executeWithoutResult(status -> outbox.write(ReceivingFlowApplication.REPLIES,
                EventEnvelope.replyTo(command, "INBOUND_FAILED", 1, payload, Instant.now())));
    }

    private SagaInstance saga(UUID sagaId) {
        return sagas.find(sagaId).orElseThrow();
    }

    private String orderStatus(long id) {
        return jdbc.queryForObject("SELECT status FROM test_purchase_orders WHERE id = ?", String.class, id);
    }

    private int receivedQuantity(long purchaseOrderId) {
        return jdbc.queryForObject(
                "SELECT COALESCE(SUM(quantity), 0) FROM test_stock_movements WHERE purchase_order_id = ?",
                Integer.class, purchaseOrderId);
    }

    private void waitForFinish(UUID sagaId) {
        waitUntil(() -> !saga(sagaId).isActive());
    }

    private static void waitUntil(BooleanSupplier condition) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (!condition.getAsBoolean()) {
            assertThat(System.nanoTime()).as("20초 안에 끝나지 않았습니다.").isLessThan(deadline);
            try {
                Thread.sleep(50);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }
}
