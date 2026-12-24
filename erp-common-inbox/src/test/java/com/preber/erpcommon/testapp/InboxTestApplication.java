package com.preber.erpcommon.testapp;

import com.preber.erpcommon.inbox.InboxProcessor;
import com.preber.erpcommon.kafka.event.EventEnvelope;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.annotation.KafkaListener;

/**
 * 서비스처럼 공통 모듈 밖의 패키지에 둔다. 공통 엔티티와 리포지토리는 자동설정으로만 스캔돼야 한다.
 */
@SpringBootApplication
public class InboxTestApplication {

    public static final String TOPIC = "erp-test.inbox";

    // 브로커가 없는 테스트에서 토픽 생성을 기다리지 않게 한다.
    @Bean
    @ConditionalOnBooleanProperty("test.listener.enabled")
    NewTopic inboxTopic() {
        return new NewTopic(TOPIC, 1, (short) 1);
    }

    @Bean
    StockListener stockListener(InboxProcessor inbox, StockService stocks) {
        return new StockListener(inbox, stocks);
    }

    public static class StockListener {

        public final AtomicInteger deliveries = new AtomicInteger();

        private final InboxProcessor inbox;
        private final StockService stocks;

        StockListener(InboxProcessor inbox, StockService stocks) {
            this.inbox = inbox;
            this.stocks = stocks;
        }

        @KafkaListener(topics = TOPIC, groupId = "inbox-test", autoStartup = "${test.listener.enabled:false}")
        void onMessage(EventEnvelope<Map<String, Object>> envelope) {
            inbox.process("test.stock", envelope, () -> stocks.receive("입고"));
            deliveries.incrementAndGet();
        }
    }
}
