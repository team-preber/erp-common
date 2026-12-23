package com.preber.erpcommon.outbox;

import java.time.Duration;

/**
 * 발행되지 않은 메시지 현황.
 *
 * @param oldestPendingAge 가장 오래된 대기 메시지의 경과 시간. 대기 메시지가 없으면 0
 */
public record OutboxBacklog(long pending, long failed, Duration oldestPendingAge) {
}
