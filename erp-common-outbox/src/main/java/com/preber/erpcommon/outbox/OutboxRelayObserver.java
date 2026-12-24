package com.preber.erpcommon.outbox;

/**
 * 발행 결과를 전달받는다. 빈으로 등록하면 모두 호출하며, Micrometer가 있으면 OutboxMetrics도 함께 등록된다.
 */
public interface OutboxRelayObserver {

    default void published() {
    }

    default void retried() {
    }

    default void failed() {
    }

    default void leaseExpired(int count) {
    }
}
