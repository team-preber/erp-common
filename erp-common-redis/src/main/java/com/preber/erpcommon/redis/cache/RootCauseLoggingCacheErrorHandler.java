package com.preber.erpcommon.redis.cache;

import java.util.function.Supplier;
import org.springframework.cache.interceptor.LoggingCacheErrorHandler;
import org.springframework.core.NestedExceptionUtils;

/**
 * 캐시 오류를 근본 원인과 함께 한 줄로 남긴다.
 * Redis가 멈추면 캐시를 쓰는 요청마다 오류가 나므로 스택은 남기지 않는다.
 */
public class RootCauseLoggingCacheErrorHandler extends LoggingCacheErrorHandler {

    @Override
    protected void logCacheError(Supplier<String> messageSupplier, RuntimeException exception) {
        getLogger().warn(messageSupplier.get() + ": " + NestedExceptionUtils.getMostSpecificCause(exception));
    }
}
