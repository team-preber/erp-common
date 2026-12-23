package com.preber.erpcommon.inbox;

import static org.assertj.core.api.Assertions.assertThat;

import com.preber.erpcommon.kafka.event.EventEnvelope;
import com.preber.erpcommon.kafka.producer.ErpKafkaPublisher;
import com.preber.erpcommon.testapp.InboxTestApplication;
import com.preber.erpcommon.testapp.InboxTestApplication.StockListener;
import com.preber.erpcommon.testsupport.container.EnableKafkaTestContainer;
import com.preber.erpcommon.testsupport.container.EnablePostgresTestContainer;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest(classes = InboxTestApplication.class, properties = "test.listener.enabled=true")
@EnablePostgresTestContainer
@EnableKafkaTestContainer
class InboxListenerTest {

    @Autowired
    private ErpKafkaPublisher publisher;
    @Autowired
    private StockListener listener;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @DisplayName("Kafka로 같은 메시지가 두 번 전달돼도 업무는 한 번만 반영된다")
    void redeliveredMessageIsProcessedOnce() throws Exception {
        EventEnvelope<Map<String, Object>> envelope = EventEnvelope.event("ITEM_UPDATED", 1, "ITEM", 1001L, 3L,
                Map.of("itemId", 1001), Instant.parse("2026-12-22T02:00:00Z"));
        publisher.publish(InboxTestApplication.TOPIC, envelope).get(10, TimeUnit.SECONDS);
        publisher.publish(InboxTestApplication.TOPIC, envelope).get(10, TimeUnit.SECONDS);

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        while (listener.deliveries.get() < 2 && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }

        assertThat(listener.deliveries).hasValue(2);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM test_stocks", Long.class)).isEqualTo(1);
    }
}
