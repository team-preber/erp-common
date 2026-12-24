package com.preber.erpcommon.outbox;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Limit;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Outbox 상태를 바꾼다. 메서드마다 짧은 트랜잭션 하나를 쓰고, Kafka로 보내는 동안에는 트랜잭션을 열어 두지 않는다.
 */
@RequiredArgsConstructor
public class OutboxStore {

    private static final int RECOVER_LIMIT = 100;

    private final OutboxEventRepository outboxEventRepository;
    private final TransactionTemplate transaction;
    private final Clock clock;

    // 발행할 메시지를 가져와 이 인스턴스가 처리 중이라고 표시한다. 저장한 순서(id)로 돌려준다.
    public List<OutboxEvent> claim(int batchSize, Duration lease) {
        return transaction.execute(status -> {
            Instant now = clock.instant();
            List<OutboxEvent> events = outboxEventRepository.findPublishable(now, batchSize);
            events.forEach(event -> event.claim(UUID.randomUUID(), now.plus(lease)));
            return events.stream().sorted(Comparator.comparing(OutboxEvent::getId)).toList();
        });
    }

    public boolean markPublished(Long id, UUID token) {
        return updateClaimed(id, token, event -> event.markPublished(clock.instant()));
    }

    public boolean markForRetry(Long id, UUID token, Duration delay, String error) {
        return updateClaimed(id, token, event -> event.scheduleRetry(clock.instant().plus(delay), error));
    }

    public boolean releaseUnsent(Long id, UUID token) {
        return updateClaimed(id, token, OutboxEvent::releaseUnsent);
    }

    public boolean markFailed(Long id, UUID token, String error) {
        return updateClaimed(id, token, event -> event.markFailed(error));
    }

    public int recoverExpired(int maxAttempts) {
        return transaction.execute(status -> {
            Instant now = clock.instant();
            List<OutboxEvent> events = outboxEventRepository.findExpired(now, RECOVER_LIMIT);
            events.forEach(event -> event.recover(maxAttempts, now));
            return events.size();
        });
    }

    public boolean requeueFailed(UUID eventId) {
        return transaction.execute(status -> outboxEventRepository.findFailed(eventId)
                .map(event -> {
                    event.requeue(clock.instant());
                    return true;
                })
                .orElse(false));
    }

    public int requeueFailed(String topic, int limit) {
        return transaction.execute(status -> {
            List<OutboxEvent> events = outboxEventRepository.findFailedByTopic(topic, Limit.of(limit));
            events.forEach(event -> event.requeue(clock.instant()));
            return events.size();
        });
    }

    public int deletePublishedBefore(Duration retention, int limit) {
        return transaction.execute(
                status -> outboxEventRepository.deletePublishedBefore(clock.instant().minus(retention), limit));
    }

    public OutboxBacklog backlog() {
        Duration oldestPendingAge = outboxEventRepository.findOldestPendingCreatedAt()
                .map(createdAt -> Duration.between(createdAt, clock.instant()))
                // 발생 시각은 보낸 쪽이 정하므로 미래일 수 있다.
                .filter(Duration::isPositive)
                .orElse(Duration.ZERO);
        return new OutboxBacklog(outboxEventRepository.countByStatus(OutboxStatus.PENDING),
                outboxEventRepository.countByStatus(OutboxStatus.FAILED), oldestPendingAge);
    }

    // 선점이 만료되어 다른 인스턴스가 가져갔으면 token이 달라 false를 돌려준다.
    private boolean updateClaimed(Long id, UUID token, Consumer<OutboxEvent> update) {
        return transaction.execute(status -> outboxEventRepository.findClaimed(id, token)
                .map(event -> {
                    update.accept(event);
                    return true;
                })
                .orElse(false));
    }
}
