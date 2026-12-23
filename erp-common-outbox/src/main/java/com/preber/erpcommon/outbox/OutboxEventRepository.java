package com.preber.erpcommon.outbox;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {

    String LOCK_TIMEOUT = "jakarta.persistence.lock.timeout";

    // Hibernate는 -2를 FOR UPDATE SKIP LOCKED로 바꾼다. 다른 인스턴스가 잠근 행은 기다리지 않고 건너뛴다.
    String SKIP_LOCKED = "-2";

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = LOCK_TIMEOUT, value = SKIP_LOCKED))
    @Query("""
            select e from OutboxEvent e
            where e.status = PENDING and e.nextRetryAt <= :now
            order by e.nextRetryAt, e.id
            """)
    List<OutboxEvent> findPublishable(@Param("now") Instant now, Limit limit);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = LOCK_TIMEOUT, value = SKIP_LOCKED))
    @Query("select e from OutboxEvent e where e.status = PROCESSING and e.lockedUntil < :now order by e.lockedUntil")
    List<OutboxEvent> findExpired(@Param("now") Instant now, Limit limit);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from OutboxEvent e where e.id = :id and e.processingToken = :token and e.status = PROCESSING")
    Optional<OutboxEvent> findClaimed(@Param("id") Long id, @Param("token") UUID token);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from OutboxEvent e where e.eventId = :eventId and e.status = FAILED")
    Optional<OutboxEvent> findFailed(@Param("eventId") UUID eventId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from OutboxEvent e where e.topic = :topic and e.status = FAILED order by e.id")
    List<OutboxEvent> findFailedByTopic(@Param("topic") String topic, Limit limit);

    long countByStatus(OutboxStatus status);

    @Query("select min(e.createdAt) from OutboxEvent e where e.status = PENDING")
    Optional<Instant> findOldestPendingCreatedAt();

    // JPQL delete는 건수를 제한할 수 없다.
    @Modifying
    @Query(nativeQuery = true, value = """
            DELETE FROM outbox_events WHERE id IN (
                SELECT id FROM outbox_events
                WHERE status = 'PUBLISHED' AND published_at < :before
                ORDER BY published_at LIMIT :limit FOR UPDATE SKIP LOCKED)
            """)
    int deletePublishedBefore(@Param("before") Instant before, @Param("limit") int limit);
}
