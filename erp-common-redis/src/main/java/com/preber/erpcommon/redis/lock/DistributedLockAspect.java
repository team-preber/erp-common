package com.preber.erpcommon.redis.lock;

import java.lang.reflect.Method;
import java.time.Duration;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.redisson.api.RedissonClient;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.expression.MethodBasedEvaluationContext;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.Ordered;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.core.annotation.Order;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * DistributedLock 메서드를 DistributedLockExecutor로 실행한다.
 * 커밋한 뒤 락을 풀도록 트랜잭션(LOWEST_PRECEDENCE)보다 바깥에서, 권한 검사보다는 안쪽에서 적용한다.
 */
@Aspect
@Order(Ordered.LOWEST_PRECEDENCE - 1)
public class DistributedLockAspect {

    private final ExpressionParser expressionParser = new SpelExpressionParser();
    private final ParameterNameDiscoverer parameterNameDiscoverer = new DefaultParameterNameDiscoverer();
    private final DistributedLockExecutor distributedLockExecutor;

    public DistributedLockAspect(RedissonClient redissonClient, LockMetrics metrics) {
        this.distributedLockExecutor = new DistributedLockExecutor(redissonClient, metrics);
    }

    @Around("@annotation(distributedLock)")
    public Object executeWithLock(ProceedingJoinPoint joinPoint, DistributedLock distributedLock) {
        // JDK 프록시의 시그니처는 인터페이스 메서드이므로, 락 키가 참조하는 파라미터 이름을 가진 구현 메서드를 찾는다.
        Method method = AopUtils.getMostSpecificMethod(
                ((MethodSignature) joinPoint.getSignature()).getMethod(), joinPoint.getTarget().getClass());
        // 바깥 트랜잭션은 락을 푼 뒤에 커밋되어 락이 보호하지 못한다.
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("@DistributedLock 메서드는 트랜잭션 안에서 호출할 수 없습니다: " + method);
        }
        Duration waitTime = Duration.of(distributedLock.waitTime(), distributedLock.timeUnit().toChronoUnit());
        return distributedLockExecutor.execute(metricNameOf(method), resolveKey(joinPoint, method, distributedLock.key()),
                waitTime, () -> proceed(joinPoint));
    }

    private String metricNameOf(Method method) {
        return method.getDeclaringClass().getSimpleName() + "." + method.getName();
    }

    private String resolveKey(ProceedingJoinPoint joinPoint, Method method, String expression) {
        MethodBasedEvaluationContext context = new MethodBasedEvaluationContext(
                joinPoint.getTarget(), method, joinPoint.getArgs(), parameterNameDiscoverer);
        String key = expressionParser.parseExpression(expression).getValue(context, String.class);
        if (key == null || key.isBlank()) {
            throw new IllegalStateException("분산 락 키가 비어 있습니다: " + method);
        }
        return key;
    }

    // Supplier는 검사 예외를 선언할 수 없으므로, 대상 메서드의 예외를 감싸지 않고 그대로 던진다.
    @SuppressWarnings("unchecked")
    private static <E extends Throwable> Object proceed(ProceedingJoinPoint joinPoint) throws E {
        try {
            return joinPoint.proceed();
        } catch (Throwable failure) {
            throw (E) failure;
        }
    }
}
