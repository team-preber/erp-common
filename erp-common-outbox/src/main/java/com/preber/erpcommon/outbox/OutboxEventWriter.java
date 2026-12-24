package com.preber.erpcommon.outbox;

import com.preber.erpcommon.kafka.event.EventEnvelope;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

/**
 * 메시지를 도메인 변경과 같은 트랜잭션에 저장한다. Kafka 발행은 커밋 뒤 OutboxRelay가 한다.
 */
@RequiredArgsConstructor
public class OutboxEventWriter {

    private final OutboxEventRepository outboxEventRepository;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    public void write(String topic, EventEnvelope<?> envelope) {
        // 트랜잭션이 없으면 도메인 변경과 따로 저장되어 Outbox를 쓰는 의미가 없다.
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Outbox 저장은 도메인 변경과 같은 트랜잭션 안에서 해야 합니다.");
        }
        String payload = jsonMapper.writeValueAsString(envelope.payload());
        outboxEventRepository.save(OutboxEvent.builder()
                .topic(topic)
                .envelope(envelope)
                .payload(payload)
                .now(clock.instant())
                .build());
    }
}
