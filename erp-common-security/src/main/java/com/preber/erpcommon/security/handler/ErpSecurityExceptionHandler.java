package com.preber.erpcommon.security.handler;

import com.preber.erpcommon.security.exception.AuthErrorCode;
import com.preber.erpcommon.web.response.ErpResponse;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.io.IOException;

@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)// web의 GlobalExceptionHandler 보다 먼저 이 핸들러를 거치도록
public class ErpSecurityExceptionHandler {

    private final AuthenticationTrustResolver trustResolver = new AuthenticationTrustResolverImpl();

    // 필터 경로 (ErpAuthenticationEntryPoint)와 같은 방식으로 WWW-Authenticate헤더를 생성
    private final AuthenticationEntryPoint bearerEntryPoint = new BearerTokenAuthenticationEntryPoint();

    @ExceptionHandler(AccessDeniedException.class)
    public ErpResponse<Void>handleAccessDenied(AccessDeniedException ex, HttpServletRequest request, HttpServletResponse response) throws IOException, ServletException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null || trustResolver.isAnonymous(authentication)) {
            // 익명처리 -> 401응답
            AuthenticationException authEx = new InsufficientAuthenticationException(ex.getMessage(), ex);

            bearerEntryPoint.commence(request, response, authEx);

            return ErpResponse.failure(AuthErrorCode.UNAUTHORIZED);
        }
        // 인증에는 성공했지만 권한 부족 -> 403응답(헤더 없음)
        return ErpResponse.failure(AuthErrorCode.ACCESS_DENIED);
    }

    @ExceptionHandler(AuthenticationException.class)
    public ErpResponse<Void> handleAuthentication(AuthenticationException ex,
                                                  HttpServletRequest request,
                                                  HttpServletResponse response) throws IOException, ServletException {
        bearerEntryPoint.commence(request, response, ex);
        return ErpResponse.failure(AuthErrorCode.UNAUTHORIZED);
    }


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
