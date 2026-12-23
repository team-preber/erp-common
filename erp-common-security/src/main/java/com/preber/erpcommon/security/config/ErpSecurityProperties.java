package com.preber.erpcommon.security.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.List;

/**
 * 서비스마다 다른 permitAll 경로를 받는 용도
 */
@ConfigurationProperties("erp.security")
public record ErpSecurityProperties (
        @DefaultValue({"/actuator/health/**"})
        List<String> permitPaths,
        @DefaultValue("role")
        String roleClaim,
        String issuer, // 토큰 iss 검증값
        @DefaultValue("true")
        boolean permitSwagger, // 이 값이 true일 경우 Swagger 문서 경로를 토큰 없이 허용함
        @DefaultValue("true")
        boolean permitMetrics // 이 값이 true일 경우 Prometheus 지표 경로를 토큰 없이 허용함
) {}
