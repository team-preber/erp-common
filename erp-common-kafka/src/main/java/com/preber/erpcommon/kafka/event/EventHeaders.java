package com.preber.erpcommon.kafka.event;

/**
 * Envelope를 발행할 때 함께 넣는 Kafka 헤더 이름. 값은 UTF-8 문자열이다.
 * 소비자가 본문을 역직렬화하지 않고 메시지를 거르거나 로그를 남길 때 쓴다.
 */
public final class EventHeaders {

    public static final String EVENT_ID = "erp-event-id";
    public static final String EVENT_TYPE = "erp-event-type";

    private EventHeaders() {
    }
}
