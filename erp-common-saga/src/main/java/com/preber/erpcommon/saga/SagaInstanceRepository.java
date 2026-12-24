package com.preber.erpcommon.saga;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SagaInstanceRepository extends JpaRepository<SagaInstance, Long> {

    Optional<SagaInstance> findBySagaId(UUID sagaId);

    // 같은 대상에 진행 중인 Saga가 있으면 0. 유니크 오류를 내면 PostgreSQL 트랜잭션 전체를 쓸 수 없게 된다.
    @Modifying
    @Query(nativeQuery = true, value = """
            INSERT INTO saga_instances (saga_id, saga_type, aggregate_type, aggregate_id, status, current_step,
                                        context, created_at, updated_at, deadline_at)
            VALUES (:sagaId, :sagaType, :aggregateType, :aggregateId, 'RUNNING', :currentStep,
                    CAST(:context AS JSONB), :now, :now, CAST(:deadlineAt AS TIMESTAMPTZ))
            ON CONFLICT (saga_type, aggregate_type, aggregate_id)
                WHERE status IN ('RUNNING', 'COMPENSATING') DO NOTHING
            """)
    int insertIfNoneActive(@Param("sagaId") UUID sagaId, @Param("sagaType") String sagaType,
                           @Param("aggregateType") String aggregateType, @Param("aggregateId") Long aggregateId,
                           @Param("currentStep") String currentStep, @Param("context") String context,
                           @Param("deadlineAt") Instant deadlineAt, @Param("now") Instant now);

    // SKIP LOCKED: 다른 인스턴스가 확인 중인 Saga는 기다리지 않고 건너뛴다.
    @Query(nativeQuery = true, value = """
            SELECT * FROM saga_instances
            WHERE status IN ('RUNNING', 'COMPENSATING') AND deadline_at < :now AND saga_type IN (:sagaTypes)
            ORDER BY deadline_at
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """)
    List<SagaInstance> findOverdue(@Param("now") Instant now, @Param("sagaTypes") Collection<String> sagaTypes,
                                   @Param("limit") int limit);
}
