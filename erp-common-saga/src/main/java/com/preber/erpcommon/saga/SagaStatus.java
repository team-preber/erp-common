package com.preber.erpcommon.saga;

/**
 * Saga 실행 상태. COMPLETED, COMPENSATED, FAILED는 끝난 상태라 다시 바꿀 수 없다.
 */
public enum SagaStatus {
    RUNNING,
    COMPLETED,
    COMPENSATING,
    COMPENSATED,
    FAILED;

    public boolean isActive() {
        return this == RUNNING || this == COMPENSATING;
    }

    public boolean canChangeTo(SagaStatus next) {
        return switch (this) {
            case RUNNING -> next != COMPENSATED;
            case COMPENSATING -> next == COMPENSATING || next == COMPENSATED || next == FAILED;
            case COMPLETED, COMPENSATED, FAILED -> false;
        };
    }
}
