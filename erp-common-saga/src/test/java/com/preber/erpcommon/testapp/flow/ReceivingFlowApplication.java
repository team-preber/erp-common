package com.preber.erpcommon.testapp.flow;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

/**
 * 앱 하나가 Procurement(Orchestrator)와 Inventory(참여자) 역할을 모두 맡는다.
 */
@SpringBootApplication
public class ReceivingFlowApplication {

    public static final String COMMANDS = "erp.inventory.commands";
    public static final String REPLIES = "erp.procurement.replies";

    @Bean
    NewTopic commandTopic() {
        return new NewTopic(COMMANDS, 1, (short) 1);
    }

    @Bean
    NewTopic replyTopic() {
        return new NewTopic(REPLIES, 1, (short) 1);
    }

    public record InboundRequested(Long purchaseOrderId, Long warehouseId, int quantity) {
    }

    public record InboundResult(Long purchaseOrderId, String reason) {
    }
}
