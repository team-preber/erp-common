package com.preber.erpcommon.inbox;

import java.time.Instant;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InboxEventRepository extends JpaRepository<InboxEvent, InboxEventId> {

    // 새로 저장했으면 1, 이미 처리한 메시지면 0. 같은 메시지를 처리 중인 트랜잭션이 있으면 끝날 때까지 기다린다.
    // JPA save는 이미 있는 키를 오류 없이 넘겨 중복을 알 수 없다.
    @Modifying
    @Query(nativeQuery = true, value = """
            INSERT INTO inbox_events (consumer_name, event_id, processed_at)
            VALUES (:consumerName, :eventId, :processedAt)
            ON CONFLICT DO NOTHING
            """)
    int insertIfAbsent(@Param("consumerName") String consumerName, @Param("eventId") UUID eventId,
                       @Param("processedAt") Instant processedAt);

    @Modifying
    @Query(nativeQuery = true, value = """
            DELETE FROM inbox_events WHERE (consumer_name, event_id) IN (
                SELECT consumer_name, event_id FROM inbox_events
                WHERE processed_at < :before
                ORDER BY processed_at LIMIT :limit FOR UPDATE SKIP LOCKED)
            """)
    int deleteProcessedBefore(@Param("before") Instant before, @Param("limit") int limit);
}
