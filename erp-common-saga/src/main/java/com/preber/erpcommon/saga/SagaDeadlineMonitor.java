package com.preber.erpcommon.saga;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 기한이 지난 Saga를 찾아 유형별 SagaDeadlineHandler에 넘긴다. Saga 상태는 직접 바꾸지 않는다.
 */
@Slf4j
public class SagaDeadlineMonitor {

    private final SagaInstanceRepository sagaInstanceRepository;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final Map<String, SagaDeadlineHandler> handlers;
    private final SagaProperties.Deadline properties;

    // 같은 유형의 핸들러가 두 개면 toMap이 IllegalStateException을 던져 기동이 실패한다.
    public SagaDeadlineMonitor(SagaInstanceRepository sagaInstanceRepository, TransactionTemplate transaction,
                               Clock clock, List<SagaDeadlineHandler> handlers, SagaProperties properties) {
        this.sagaInstanceRepository = sagaInstanceRepository;
        this.transaction = transaction;
        this.clock = clock;
        this.handlers = handlers.stream()
                .collect(Collectors.toMap(SagaDeadlineHandler::sagaType, Function.identity()));
        this.properties = properties.deadline();
    }

    // 핸들러에 넘긴 건수를 돌려준다. stopping이 true면 확인하던 Saga까지만 끝낸다.
    public int checkOnce(BooleanSupplier stopping) {
        if (handlers.isEmpty()) {
            return 0;
        }
        // 시작한 시각을 기준으로 찾아, 이번에 확인하고 미룬 Saga를 같은 실행에서 다시 집지 않는다.
        Instant startedAt = clock.instant();
        int checked = 0;
        while (checked < properties.batchSize() && !stopping.getAsBoolean()) {
            Optional<SagaInstance> overdue = claimNext(startedAt);
            if (overdue.isEmpty()) {
                break;
            }
            check(overdue.get());
            checked++;
        }
        return checked;
    }

    private void check(SagaInstance saga) {
        try {
            handlers.get(saga.getSagaType()).onDeadline(saga);
        } catch (RuntimeException exception) {
            log.warn("기한이 지난 Saga를 확인하지 못해 나중에 다시 확인합니다. sagaId={}, sagaType={}, step={}",
                    saga.getSagaId(), saga.getSagaType(), saga.getCurrentStep(), exception);
        }
    }

    // 다음 확인 시각을 먼저 미뤄 두어 다른 인스턴스가 같은 Saga를 동시에 확인하지 않게 한다.
    // 여러 건을 한꺼번에 미루면 뒤쪽 Saga는 차례가 오기 전에 다시 기한이 지나므로 한 건씩 선점한다.
    private Optional<SagaInstance> claimNext(Instant overdueAt) {
        return transaction.execute(status -> {
            Optional<SagaInstance> next =
                    sagaInstanceRepository.findOverdue(overdueAt, handlers.keySet(), 1).stream().findFirst();
            next.ifPresent(saga -> saga.postponeDeadline(clock.instant().plus(properties.recheckInterval())));
            return next;
        });
    }
}
