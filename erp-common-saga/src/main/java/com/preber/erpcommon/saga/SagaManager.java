package com.preber.erpcommon.saga;

import com.preber.erpcommon.saga.exception.SagaErrorCode;
import com.preber.erpcommon.saga.exception.SagaException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

/**
 * Saga 상태를 저장하고 바꾼다. 업무 변경, Outbox 저장과 같은 트랜잭션에서 호출해야 한다.
 * 다음 단계와 보상 여부는 이 클래스를 쓰는 서비스가 정한다.
 * 다른 트랜잭션이 먼저 바꾼 Saga를 바꾸려 하면 ObjectOptimisticLockingFailureException이 난다.
 */
@Slf4j
@RequiredArgsConstructor
public class SagaManager {

    private final SagaInstanceRepository sagaInstanceRepository;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    public SagaInstance start(SagaStart start) {
        requireTransaction();
        UUID sagaId = UUID.randomUUID();
        Instant now = clock.instant();
        String context = start.context() == null ? null : jsonMapper.writeValueAsString(start.context());
        int inserted = sagaInstanceRepository.insertIfNoneActive(sagaId, start.sagaType(), start.aggregateType(),
                start.aggregateId(), start.firstStep(), context, deadline(now, start.timeout()), now);
        if (inserted == 0) {
            log.warn("진행 중인 Saga가 있어 시작하지 않습니다. sagaType={}, aggregateType={}, aggregateId={}",
                    start.sagaType(), start.aggregateType(), start.aggregateId());
            throw new SagaException(SagaErrorCode.SAGA_ALREADY_ACTIVE);
        }
        return sagaInstanceRepository.findBySagaId(sagaId).orElseThrow();
    }

    // 다른 서비스가 시작한 Saga의 결과도 같은 토픽으로 오므로 없는 Saga는 오류가 아니다.
    public Optional<SagaInstance> find(UUID sagaId) {
        return sagaInstanceRepository.findBySagaId(sagaId);
    }

    public <T> T readContext(SagaInstance saga, Class<T> type) {
        return jsonMapper.readValue(saga.getContext(), type);
    }

    public SagaInstance moveTo(SagaInstance saga, String nextStep, Duration timeout) {
        return change(saga, (target, now) -> target.moveTo(nextStep, deadline(now, timeout), now));
    }

    public SagaInstance complete(SagaInstance saga) {
        return change(saga, SagaInstance::complete);
    }

    public SagaInstance startCompensation(SagaInstance saga, String step, Duration timeout, String reason) {
        return change(saga, (target, now) -> target.startCompensation(step, deadline(now, timeout), reason, now));
    }

    public SagaInstance completeCompensation(SagaInstance saga) {
        return change(saga, SagaInstance::completeCompensation);
    }

    public SagaInstance fail(SagaInstance saga, String reason) {
        return change(saga, (target, now) -> target.fail(reason, now));
    }

    // 충돌을 커밋할 때가 아니라 호출한 자리에서 알 수 있게 바로 반영한다.
    private SagaInstance change(SagaInstance saga, BiConsumer<SagaInstance, Instant> change) {
        requireTransaction();
        change.accept(saga, clock.instant());
        return sagaInstanceRepository.saveAndFlush(saga);
    }

    private static Instant deadline(Instant now, Duration timeout) {
        return timeout == null ? null : now.plus(timeout);
    }

    private static void requireTransaction() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("Saga 상태는 업무 변경과 같은 트랜잭션 안에서 바꿔야 합니다.");
        }
    }
}
