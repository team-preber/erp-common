package com.preber.erpcommon.saga;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.OptimisticLock;
import org.hibernate.type.SqlTypes;

/**
 * Saga 실행 한 건의 상태. sagaId를 메시지의 correlationId로 쓰고, 상태는 SagaManager로만 바꾼다.
 */
@Entity
@Table(name = "saga_instances")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SagaInstance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(updatable = false)
    private UUID sagaId;

    @Column(updatable = false)
    private String sagaType;

    @Column(updatable = false)
    private String aggregateType;

    @Column(updatable = false)
    private Long aggregateId;

    @Enumerated(EnumType.STRING)
    private SagaStatus status;

    private String currentStep;

    // JSON 문자열. SagaManager.readContext로 읽는다.
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(updatable = false)
    private String context;

    @Version
    private Long version;

    @Column(updatable = false)
    private Instant createdAt;

    private Instant updatedAt;

    // 기한만 미룰 때는 버전을 올리지 않는다. 올리면 동시에 도착한 정상 결과가 충돌로 실패한다.
    @OptimisticLock(excluded = true)
    private Instant deadlineAt;

    private Instant completedAt;

    private String lastError;

    public boolean isActive() {
        return status.isActive();
    }

    void moveTo(String nextStep, Instant deadline, Instant now) {
        changeStatus(status, now);
        currentStep = nextStep;
        deadlineAt = deadline;
    }

    void complete(Instant now) {
        finish(SagaStatus.COMPLETED, now);
    }

    void startCompensation(String step, Instant deadline, String reason, Instant now) {
        changeStatus(SagaStatus.COMPENSATING, now);
        currentStep = step;
        deadlineAt = deadline;
        lastError = reason;
    }

    void completeCompensation(Instant now) {
        finish(SagaStatus.COMPENSATED, now);
    }

    void fail(String reason, Instant now) {
        finish(SagaStatus.FAILED, now);
        lastError = reason;
    }

    void postponeDeadline(Instant nextCheckAt) {
        deadlineAt = nextCheckAt;
    }

    private void finish(SagaStatus next, Instant now) {
        changeStatus(next, now);
        deadlineAt = null;
        completedAt = now;
    }

    private void changeStatus(SagaStatus next, Instant now) {
        if (!status.canChangeTo(next)) {
            throw new IllegalStateException(
                    "Saga 상태를 " + status + "에서 " + next + "(으)로 바꿀 수 없습니다. sagaId=" + sagaId);
        }
        status = next;
        updatedAt = now;
    }
}
