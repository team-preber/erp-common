package com.preber.erpcommon.outbox;

import java.util.UUID;

/**
 * 발행을 포기한(FAILED) 메시지를 운영자가 다시 발행한다. eventId가 그대로라 소비자가 중복을 거를 수 있다.
 */
public class OutboxOperations {

    private static final int REQUEUE_BATCH_SIZE = 500;

    private final OutboxStore store;

    public OutboxOperations(OutboxStore store) {
        this.store = store;
    }

    // FAILED 상태인 메시지만 바꾸고, 바꿨으면 true를 돌려준다.
    public boolean requeueFailed(UUID eventId) {
        return store.requeueFailed(eventId);
    }

    public int requeueAllFailed(String topic) {
        int total = 0;
        int requeued;
        do {
            requeued = store.requeueFailed(topic, REQUEUE_BATCH_SIZE);
            total += requeued;
        } while (requeued == REQUEUE_BATCH_SIZE);
        return total;
    }
}
