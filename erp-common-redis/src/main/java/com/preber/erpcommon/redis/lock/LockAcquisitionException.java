package com.preber.erpcommon.redis.lock;

public class LockAcquisitionException extends RuntimeException {

    public LockAcquisitionException(String key) {
        super("Redis 분산 락 획득 실패: " + key);
    }

    public LockAcquisitionException(String key, Throwable cause) {
        super("Redis 분산 락 획득 실패: " + key, cause);
    }
}
