package com.preber.erpcommon.redis.lock;

import com.preber.erpcommon.redis.lock.LockMetrics.WaitOutcome;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// 서비스는 트랜잭션 검사를 거치는 @DistributedLock만 사용하도록 패키지 밖에 공개하지 않는다.
class DistributedLockExecutor {

    private static final Logger log = LoggerFactory.getLogger(DistributedLockExecutor.class);

    private final RedissonClient redissonClient;
    private final LockMetrics metrics;

    DistributedLockExecutor(RedissonClient redissonClient, LockMetrics metrics) {
        this.redissonClient = redissonClient;
        this.metrics = metrics;
    }

    // method는 지표에서 락을 구분하는 이름이다.
    <T> T execute(String method, String key, Duration waitTime, Supplier<T> action) {
        long waitStartedAt = System.nanoTime();
        RLock lock;
        boolean acquired;
        try {
            lock = redissonClient.getLock(key);
            acquired = lock.tryLock(waitTime.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            recordWait(method, WaitOutcome.ERROR, waitStartedAt);
            throw new LockAcquisitionException(key, e);
        } catch (RuntimeException e) {
            recordWait(method, WaitOutcome.ERROR, waitStartedAt);
            throw new LockAcquisitionException(key, e);
        }

        if (!acquired) {
            recordWait(method, WaitOutcome.TIMEOUT, waitStartedAt);
            throw new LockTimeoutException(key);
        }

        Runnable stopHold = () -> { };
        try {
            recordWait(method, WaitOutcome.ACQUIRED, waitStartedAt);
            stopHold = startHold(method);
            return action.get();
        } finally {
            try {
                lock.unlock();
            } catch (RuntimeException releaseFailure) {
                // 해제 실패가 이미 커밋된 업무의 결과나 원래 예외를 덮지 않게 한다.
                log.error("Redis 분산 락 해제 실패: {}", key, releaseFailure);
            }
            recordSafely(stopHold);
        }
    }

    private void recordWait(String method, WaitOutcome outcome, long startedAt) {
        Duration waited = Duration.ofNanos(System.nanoTime() - startedAt);
        recordSafely(() -> metrics.recordWait(method, outcome, waited));
    }

    private Runnable startHold(String method) {
        try {
            return metrics.startHold(method);
        } catch (RuntimeException e) {
            log.warn("분산 락 지표를 기록하지 못했습니다.", e);
            return () -> { };
        }
    }

    // 지표 기록 실패가 업무 실행이나 원래 예외를 막지 않게 한다.
    private void recordSafely(Runnable recording) {
        try {
            recording.run();
        } catch (RuntimeException e) {
            log.warn("분산 락 지표를 기록하지 못했습니다.", e);
        }
    }
}
