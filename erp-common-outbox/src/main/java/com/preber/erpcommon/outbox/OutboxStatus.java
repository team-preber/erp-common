package com.preber.erpcommon.outbox;

/**
 * 발행 상태. PUBLISHED는 브로커가 받았다는 뜻이며 소비자의 업무 성공을 뜻하지 않는다.
 */
public enum OutboxStatus {
    PENDING,
    PROCESSING,
    PUBLISHED,
    FAILED
}
