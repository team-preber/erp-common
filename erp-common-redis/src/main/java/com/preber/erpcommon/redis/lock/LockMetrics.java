package com.preber.erpcommon.redis.lock;

import java.time.Duration;

/**
 * 분산 락의 대기와 보유를 기록한다. 지표 기능이 없는 서비스에서는 NOOP을 쓴다.
 * 락 키에는 리소스 ID가 들어 있어 종류가 계속 늘어나므로, 키 대신 락을 건 메서드 이름으로 구분한다.
 */
public interface LockMetrics {

    LockMetrics NOOP = new LockMetrics() {

        @Override
        public void recordWait(String method, WaitOutcome outcome, Duration waited) {
        }

        @Override
        public Runnable startHold(String method) {
            return () -> { };
        }
    };

    void recordWait(String method, WaitOutcome outcome, Duration waited);

    // 락을 얻은 직후 호출하고, 락을 푼 뒤 돌려받은 작업을 실행한다.
    Runnable startHold(String method);

    enum WaitOutcome {
        ACQUIRED, TIMEOUT, ERROR
    }
}
