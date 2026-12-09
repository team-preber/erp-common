package com.preber.erpcommon.security.handler;

import com.preber.erpcommon.security.exception.AuthErrorCode;
import com.preber.erpcommon.web.response.ErpResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)// web의 GlobalExceptionHandler 보다 먼저 이 핸들러를 거치도록
public class ErpSecurityExceptionHandler {

    private final AuthenticationTrustResolver trustResolver = new AuthenticationTrustResolverImpl();

    @ExceptionHandler(AccessDeniedException.class)
    public ErpResponse<Void> handleAccessDenied() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null || trustResolver.isAnonymous(authentication)) {
            // 익명 처리 -> 401 응답
            return ErpResponse.failure(AuthErrorCode.UNAUTHORIZED);
        }
        // 인증에는 성공했지만 권한 부족 -> 403응답
        return ErpResponse.failure(AuthErrorCode.ACCESS_DENIED);
    }
    @ExceptionHandler(AuthenticationException.class)
    public ErpResponse<Void> handleAuthentication() {
        return ErpResponse.failure(AuthErrorCode.UNAUTHORIZED);
    }

}
