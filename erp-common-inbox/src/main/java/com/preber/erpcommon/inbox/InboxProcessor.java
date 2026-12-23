package com.preber.erpcommon.inbox;

import com.preber.erpcommon.kafka.event.EventEnvelope;
import java.time.Clock;
import java.time.Duration;
import java.util.function.Consumer;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 같은 메시지를 한 번만 처리한다. 처리 기록과 업무 변경을 한 트랜잭션에 저장한다.
 * eventId가 같은 메시지만 막으므로, 같은 업무가 새 eventId로 다시 오는 경우는 업무 키의 유니크 제약으로 막아야 한다.
 */
public class InboxProcessor {

    private final InboxEventRepository repository;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public InboxProcessor(InboxEventRepository repository, TransactionTemplate transaction, Clock clock) {
        this.repository = repository;
        this.transaction = transaction;
        this.clock = clock;
    }

    // 새로 처리했으면 true, 이미 처리한 메시지면 action을 실행하지 않고 false를 돌려준다.
    public boolean process(String consumerName, EventEnvelope<?> envelope, Runnable action) {
        return transaction.execute(status -> {
            if (repository.insertIfAbsent(consumerName, envelope.eventId(), clock.instant()) == 0) {
                return false;
            }
            action.run();
            return true;
        });
    }

    // 재시도해도 결과가 같은 업무 거절(rejectionType)이면 업무 변경을 롤백하고, 새 트랜잭션에서 거절 결과를 남긴다.
    // 거절 예외를 같은 트랜잭션 안에서 잡으면 rollback-only가 되어 거절 결과도 저장되지 않는다.
    public <X extends RuntimeException> boolean process(String consumerName, EventEnvelope<?> envelope,
                                                        Runnable action, Class<X> rejectionType,
                                                        Consumer<X> onRejected) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("업무 거절을 따로 롤백할 수 있도록 트랜잭션 밖에서 호출해야 합니다.");
        }
        try {
            return process(consumerName, envelope, action);
        } catch (RuntimeException exception) {
            if (!rejectionType.isInstance(exception)) {
                throw exception;
            }
            X rejection = rejectionType.cast(exception);
            return process(consumerName, envelope, () -> onRejected.accept(rejection));
        }
    }

    public int deleteProcessedBefore(Duration retention, int limit) {
        return transaction.execute(
                status -> repository.deleteProcessedBefore(clock.instant().minus(retention), limit));
    }
}
