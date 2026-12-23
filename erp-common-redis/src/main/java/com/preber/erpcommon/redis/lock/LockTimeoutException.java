package com.preber.erpcommon.redis.lock;

/**
 * 다른 요청이 락을 잡고 있어 대기 시간 안에 얻지 못한 경합
 * Redis 오류와 대기 중단은 상위 타입인 LockAcquisitionException으로 던진다.
 */
public class LockTimeoutException extends LockAcquisitionException {

    public LockTimeoutException(String key) {
        super(key);
    }
}
