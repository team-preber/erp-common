package com.preber.erpcommon.outbox;

import com.preber.erpcommon.kafka.producer.ErpKafkaPublisher;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.NestedExceptionUtils;

/**
 * 대기 중인 메시지를 Kafka로 발행한다(Polling Publisher).
 * 브로커 응답 뒤 기록 전에 멈추면 같은 메시지를 다시 보내므로 소비자는 eventId로 중복을 걸러야 한다.
 */
@Slf4j
public class OutboxRelay {

    private final OutboxStore store;
    private final ErpKafkaPublisher publisher;
    private final OutboxBackoff backoff;
    private final OutboxProperties properties;
    private final List<OutboxRelayObserver> observers;

    public OutboxRelay(OutboxStore store, ErpKafkaPublisher publisher, OutboxBackoff backoff,
                       OutboxProperties properties, List<OutboxRelayObserver> observers) {
        this.store = store;
        this.publisher = publisher;
        this.backoff = backoff;
        this.properties = properties;
        this.observers = List.copyOf(observers);
    }

    // stopping이 true면 하던 배치까지만 끝낸다.
    public void run(BooleanSupplier stopping) {
        // 가득 찬 배치가 모두 성공하면 밀린 메시지가 더 있을 수 있으므로 다음 주기를 기다리지 않고 이어서 보낸다.
        int published;
        do {
            recoverExpired();
            published = publishBatch();
        } while (published == properties.batchSize() && !stopping.getAsBoolean());
    }

    private void recoverExpired() {
        int recovered = store.recoverExpired(properties.maxAttempts());
        if (recovered > 0) {
            log.warn("선점이 만료된 Outbox 메시지를 복구했습니다. count={}", recovered);
            notifyObservers(observer -> observer.leaseExpired(recovered));
        }
    }

    // 발행에 성공한 건수를 돌려준다.
    int publishBatch() {
        List<OutboxEvent> events = store.claim(properties.batchSize(), properties.lease());
        List<Sending> sendings = sendAll(events);
        // 마지막에 보낸 메시지도 프로듀서가 결과를 낼 때까지 기다리도록 모두 보낸 뒤부터 잰다.
        long deadline = System.nanoTime() + properties.sendTimeout().toNanos();

        int published = 0;
        for (Sending sending : sendings) {
            try {
                sending.result().get(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
            } catch (InterruptedException exception) {
                // 남은 메시지는 선점이 만료된 뒤 다시 발행된다.
                Thread.currentThread().interrupt();
                return published;
            } catch (ExecutionException | TimeoutException exception) {
                recordFailure(sending.event(), exception);
                continue;
            }
            if (recordPublished(sending.event())) {
                published++;
            }
        }
        return published;
    }

    // 한 건씩 응답을 기다리지 않고 먼저 모두 보낸다. 바로 실패한 메시지는 여기서 기록하고 뺀다.
    private List<Sending> sendAll(List<OutboxEvent> events) {
        long sendUntil = System.nanoTime() + properties.sendWindow().toNanos();
        List<Sending> sendings = new ArrayList<>();
        Map<String, Exception> unreachableTopics = new HashMap<>();
        for (OutboxEvent event : events) {
            Exception unreachable = unreachableTopics.get(event.getTopic());
            if (unreachable != null) {
                recordFailure(event, unreachable);
                continue;
            }
            if (System.nanoTime() >= sendUntil) {
                warnIfLeaseLost(event, store.releaseUnsent(event.getId(), event.getProcessingToken()));
                continue;
            }
            try {
                sendings.add(new Sending(event, publisher.publish(event.getTopic(), event.toEnvelope())));
            } catch (RuntimeException exception) {
                recordFailure(event, exception);
                // 브로커나 토픽에 연결하지 못하면 send가 매번 max.block.ms만큼 막히므로 같은 토픽은 더 시도하지 않는다.
                if (rootCause(exception) instanceof org.apache.kafka.common.errors.TimeoutException) {
                    unreachableTopics.put(event.getTopic(), exception);
                }
            }
        }
        return sendings;
    }

    private boolean recordPublished(OutboxEvent event) {
        boolean recorded = store.markPublished(event.getId(), event.getProcessingToken());
        warnIfLeaseLost(event, recorded);
        notifyObservers(OutboxRelayObserver::published);
        return recorded;
    }

    private void recordFailure(OutboxEvent event, Exception exception) {
        String error = describe(exception);
        boolean recorded;
        if (event.getAttemptCount() >= properties.maxAttempts()) {
            log.error("Outbox 메시지 발행을 포기했습니다. eventId={}, topic={}, attempt={}, error={}",
                    event.getEventId(), event.getTopic(), event.getAttemptCount(), error);
            recorded = store.markFailed(event.getId(), event.getProcessingToken(), error);
            notifyObservers(OutboxRelayObserver::failed);
        } else {
            log.warn("Outbox 메시지를 발행하지 못해 다시 시도합니다. eventId={}, topic={}, attempt={}, error={}",
                    event.getEventId(), event.getTopic(), event.getAttemptCount(), error);
            recorded = store.markForRetry(event.getId(), event.getProcessingToken(),
                    backoff.delay(event.getAttemptCount()), error);
            notifyObservers(OutboxRelayObserver::retried);
        }
        warnIfLeaseLost(event, recorded);
    }

    private void warnIfLeaseLost(OutboxEvent event, boolean recorded) {
        if (!recorded) {
            log.warn("선점이 만료되어 Outbox 발행 결과를 기록하지 못했습니다. eventId={}", event.getEventId());
        }
    }

    // 관찰자의 실패가 발행 결과 기록을 막지 않게 한다.
    private void notifyObservers(Consumer<OutboxRelayObserver> notification) {
        for (OutboxRelayObserver observer : observers) {
            try {
                notification.accept(observer);
            } catch (RuntimeException exception) {
                log.warn("Outbox 발행 결과를 관찰자에게 알리지 못했습니다. observer={}",
                        observer.getClass().getName(), exception);
            }
        }
    }

    private static Throwable rootCause(Throwable exception) {
        return NestedExceptionUtils.getMostSpecificCause(exception);
    }

    private static String describe(Throwable exception) {
        Throwable cause = rootCause(exception);
        return cause.getClass().getSimpleName() + ": " + cause.getMessage();
    }

    private record Sending(OutboxEvent event, Future<?> result) {
    }
}
