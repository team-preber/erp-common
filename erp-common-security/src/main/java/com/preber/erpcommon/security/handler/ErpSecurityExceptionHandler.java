package com.preber.erpcommon.security.handler;

import com.preber.erpcommon.security.exception.AuthErrorCode;
import com.preber.erpcommon.web.response.ErpResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)// web의 GlobalExceptionHandler 보다 먼저 이 핸들러를 거치도록
public class ErpSecurityExceptionHandler {
    @ExceptionHandler(AccessDeniedException.class)
    public ErpResponse<Void> handleAccessDenied() {
        return ErpResponse.failure(AuthErrorCode.ACCESS_DENIED);
    }
    @ExceptionHandler(AuthenticationException.class)
    public ErpResponse<Void> handleAuthentication() {
        return ErpResponse.failure(AuthErrorCode.UNAUTHORIZED);
    }

}
