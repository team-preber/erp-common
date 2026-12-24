package com.preber.erpcommon.kafka.event;

/**
 * 메시지 성격. EVENT는 이미 일어난 일의 알림, COMMAND는 다른 서비스에 보내는 작업 요청이다.
 */
public enum MessageType {
    EVENT,
    COMMAND
}
