package com.preber.erpcommon.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.preber.erpcommon.kafka.event.EventEnvelope;
import com.preber.erpcommon.kafka.event.MessageType;
import com.preber.erpcommon.testapp.OutboxTestApplication;
import com.preber.erpcommon.testapp.TestOrder;
import com.preber.erpcommon.testapp.TestOrderRepository;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(classes = OutboxTestApplication.class)
@EnablePostgresTestContainer
class OutboxEventWriterTest {

    private static final Instant OCCURRED_AT = Instant.parse("2026-12-22T02:00:00Z");

    @Autowired
    private OutboxEventWriter writer;
    @Autowired
    private OutboxEventRepository repository;
    @Autowired
    private TestOrderRepository orders;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private JsonMapper jsonMapper;
    @Autowired
    private PostgreSQLContainer postgres;

    @BeforeEach
    void clear() {
        jdbc.execute("TRUNCATE outbox_events, test_orders");
    }

    private static EventEnvelope<ItemPayload> itemUpdated() {
        return EventEnvelope.event("ITEM_UPDATED", 1, "ITEM", 1001L, 3L,
                new ItemPayload(1001L, "엔진 \"오일\" 필터"), OCCURRED_AT);
    }

    @Test
    @DisplayName("Envelope의 값을 대기 상태로 저장하고 payload에는 업무 데이터만 담는다")
    void savesAllColumns() {
        UUID sagaId = UUID.randomUUID();
        UUID causationId = UUID.randomUUID();
        EventEnvelope<ItemPayload> command = EventEnvelope.command("INBOUND_REQUESTED", 2, "PURCHASE_ORDER", 2001L,
                new ItemPayload(1001L, "엔진 \"오일\" 필터"), OCCURRED_AT, sagaId, causationId);

        transaction.executeWithoutResult(status -> writer.write("erp.inventory.commands", command));

        OutboxEvent saved = repository.findAll().getFirst();
        assertThat(saved.getEventId()).isEqualTo(command.eventId());
        assertThat(saved.getTopic()).isEqualTo("erp.inventory.commands");
        assertThat(saved.getEventType()).isEqualTo("INBOUND_REQUESTED");
        assertThat(saved.getEventVersion()).isEqualTo(2);
        assertThat(saved.getMessageType()).isEqualTo(MessageType.COMMAND);
        assertThat(saved.getAggregateType()).isEqualTo("PURCHASE_ORDER");
        assertThat(saved.getAggregateId()).isEqualTo(2001L);
        assertThat(saved.getAggregateVersion()).isNull();
        assertThat(saved.getCorrelationId()).isEqualTo(sagaId);
        assertThat(saved.getCausationId()).isEqualTo(causationId);
        assertThat(saved.getCreatedAt()).isEqualTo(OCCURRED_AT);
        assertThat(saved.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(saved.getAttemptCount()).isZero();
        assertThat(saved.getNextRetryAt()).isBeforeOrEqualTo(Instant.now());

        // 문자열로 한 번 더 감싸지지 않고 JSON 객체 그대로 저장된다.
        JsonNode payload = jsonMapper.readTree(saved.getPayload());
        assertThat(payload.isObject()).isTrue();
        assertThat(payload.propertyNames()).containsExactlyInAnyOrder("itemId", "itemName");
        assertThat(payload.get("itemName").asString()).isEqualTo("엔진 \"오일\" 필터");
        assertThat(jdbc.queryForObject("SELECT jsonb_typeof(payload) FROM outbox_events", String.class))
                .isEqualTo("object");
    }

    @Test
    @DisplayName("도메인 변경과 함께 롤백된다")
    void rollsBackWithJpaChange() {
        assertThatThrownBy(() -> transaction.executeWithoutResult(status -> {
            orders.save(new TestOrder("PO-1"));
            writer.write("erp.item.events", itemUpdated());
            throw new IllegalStateException("업무 실패");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(orders.count()).isZero();
        assertThat(repository.count()).isZero();
    }

    @Test
    @DisplayName("도메인 변경과 함께 커밋된다")
    void commitsWithJpaChange() {
        transaction.executeWithoutResult(status -> {
            orders.save(new TestOrder("PO-1"));
            writer.write("erp.item.events", itemUpdated());
        });

        assertThat(orders.count()).isEqualTo(1);
        assertThat(repository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("트랜잭션 밖에서는 저장할 수 없다")
    void rejectsWriteOutsideTransaction() {
        assertThatThrownBy(() -> writer.write("erp.item.events", itemUpdated()))
                .isInstanceOf(IllegalStateException.class);

        assertThat(repository.count()).isZero();
    }

    @Test
    @DisplayName("같은 메시지를 두 번 저장할 수 없다")
    void rejectsDuplicateEventId() {
        EventEnvelope<ItemPayload> envelope = itemUpdated();
        transaction.executeWithoutResult(status -> writer.write("erp.item.events", envelope));

        assertThatThrownBy(() -> transaction.executeWithoutResult(
                status -> writer.write("erp.item.events", envelope)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("테이블을 만들지 않은 서비스는 기동하지 못한다")
    void failsToStartWithoutTable() {
        jdbc.execute("CREATE DATABASE without_outbox");
        String url = postgres.getJdbcUrl().replace("/" + postgres.getDatabaseName(), "/without_outbox");

        assertThatThrownBy(() -> new SpringApplicationBuilder(OutboxTestApplication.class).run(
                "--spring.datasource.url=" + url,
                "--spring.datasource.username=" + postgres.getUsername(),
                "--spring.datasource.password=" + postgres.getPassword(),
                "--spring.sql.init.schema-locations=classpath:test-schema.sql"))
                .hasStackTraceContaining("outbox_events");
    }

    record ItemPayload(Long itemId, String itemName) {
    }
}
