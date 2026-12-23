package com.preber.erpcommon.redis.lock;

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

    DistributedLockExecutor(RedissonClient redissonClient) {
        this.redissonClient = redissonClient;
    }

    <T> T execute(String key, Duration waitTime, Supplier<T> action) {
        RLock lock;
        boolean acquired;
        try {
            lock = redissonClient.getLock(key);
            acquired = lock.tryLock(waitTime.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new LockAcquisitionException(key, e);
        } catch (RuntimeException e) {
            throw new LockAcquisitionException(key, e);
        }

        if (!acquired) {
            throw new LockTimeoutException(key);
        }

        try {
            return action.get();
        } finally {
            try {
                lock.unlock();
            } catch (RuntimeException releaseFailure) {
                // 해제 실패가 이미 커밋된 업무의 결과나 원래 예외를 덮지 않게 한다.
                log.error("Redis 분산 락 해제 실패: {}", key, releaseFailure);
            }
        }
    }
}
