package com.preber.erpcommon.inbox;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 소비자가 처리한 메시지 기록. 저장은 중복 여부를 알 수 있는 InboxEventRepository.insertIfAbsent로만 한다.
 */
@Entity
@Table(name = "inbox_events")
@IdClass(InboxEventId.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class InboxEvent {

    @Id
    private String consumerName;

    @Id
    private UUID eventId;

    private Instant processedAt;
}
