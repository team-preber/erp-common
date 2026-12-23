package com.preber.erpcommon.redis.lock;

import com.preber.erpcommon.web.response.ErpResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 분산 락 획득 실패를 공통 오류 응답으로 바꾼다.
 * 락 키는 응답에 담지 않고, 요청 정보와 원래 예외(락 키, 호출 위치)를 로그에 남긴다.
 * GlobalExceptionHandler가 Exception을 모두 처리하므로 그보다 먼저 적용한다.
 */
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE - 1)
public class LockExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(LockExceptionHandler.class);

    @ExceptionHandler(LockTimeoutException.class)
    public ErpResponse<Void> handleLockTimeout(LockTimeoutException exception, HttpServletRequest request) {
        log.warn("분산 락 대기 시간을 넘겼습니다. {} {}", request.getMethod(), request.getRequestURI(), exception);
        return ErpResponse.failure(LockErrorCode.LOCK_CONFLICT);
    }

    @ExceptionHandler(LockAcquisitionException.class)
    public ErpResponse<Void> handleLockAcquisition(LockAcquisitionException exception, HttpServletRequest request) {
        log.error("분산 락을 확인하지 못했습니다. {} {}", request.getMethod(), request.getRequestURI(), exception);
        return ErpResponse.failure(LockErrorCode.LOCK_UNAVAILABLE);
    }
}
