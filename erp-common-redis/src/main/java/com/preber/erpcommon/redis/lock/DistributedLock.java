package com.preber.erpcommon.redis.lock;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.concurrent.TimeUnit;

/**
 * 메서드 전체를 분산 락 안에서 실행한다. 같은 메서드의 @Transactional은 락 안에서 시작하고 커밋한 뒤 락을 푼다.
 * 스프링 빈의 메서드를 다른 빈에서 호출할 때만 동작한다. 같은 클래스 안에서 호출하면 락 없이 실행된다.
 * 락은 메서드가 끝날 때까지 자동으로 연장되므로 만료 시간을 받지 않는다.
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface DistributedLock {

    // 락 키를 만드는 SpEL. 파라미터를 이름으로 참조한다. 예: "'erp-inventory:lock:warehouse:' + #warehouseId"
    String key();

    // 락을 얻을 때까지 기다리는 시간. 넘기면 LockTimeoutException을 던진다.
    long waitTime() default 3;

    TimeUnit timeUnit() default TimeUnit.SECONDS;
}
