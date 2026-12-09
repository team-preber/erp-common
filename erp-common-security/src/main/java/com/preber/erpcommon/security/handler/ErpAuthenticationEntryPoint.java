package com.preber.erpcommon.security.handler;

import com.preber.erpcommon.security.exception.AuthErrorCode;
import com.preber.erpcommon.web.response.ErpResponse;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint;
import org.springframework.security.web.AuthenticationEntryPoint;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@RequiredArgsConstructor
public class ErpAuthenticationEntryPoint implements AuthenticationEntryPoint {

    // jackson3 라이브러리 매퍼
    private final JsonMapper jsonMapper;

    // RFC 6750: WWW-Authenticate 헤더(Bearer, error="invalid_token" 등)는 Spring 기본 진입점에 맡긴다
    private final AuthenticationEntryPoint bearerEntryPoint = new BearerTokenAuthenticationEntryPoint();

    @Override
    public void commence(HttpServletRequest request,
                         HttpServletResponse response,
                         AuthenticationException ex) throws IOException, ServletException {
        // WWW-Authenticate 헤더 설정
        bearerEntryPoint.commence(request, response, ex);

        // 우리 계약 (401)로 고정
        response.setStatus(HttpStatus.UNAUTHORIZED.value());

        response.setContentType(MediaType.APPLICATION_JSON_VALUE);

        response.setCharacterEncoding(StandardCharsets.UTF_8.name());

        jsonMapper.writeValue(response.getOutputStream(),
                ErpResponse.failure(AuthErrorCode.UNAUTHORIZED));
    }

}
