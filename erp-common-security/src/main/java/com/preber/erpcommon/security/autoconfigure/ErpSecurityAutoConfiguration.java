package com.preber.erpcommon.security.autoconfigure;

import com.preber.erpcommon.security.config.ErpSecurityProperties;
import com.preber.erpcommon.security.handler.ErpAccessDeniedHandler;
import com.preber.erpcommon.security.handler.ErpAuthenticationEntryPoint;
import com.preber.erpcommon.security.handler.ErpSecurityExceptionHandler;
import jakarta.servlet.DispatcherType;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.security.oauth2.server.resource.autoconfigure.web.OAuth2ResourceServerWebSecurityAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;


// 서비스 spring boot의 기본 보안 설정보다 먼저 등록하여 이 서브 모듈의 필터체인이 최 상단에 위치하도록 설정
@AutoConfiguration(before = {
        OAuth2ResourceServerWebSecurityAutoConfiguration.class,
        // Boot 기본 리소스 서버 체인
        ServletWebSecurityAutoConfiguration.class
        // Boot 기본 체인
})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(ErpSecurityProperties.class)
@Import(ErpSecurityExceptionHandler.class) // SecurityExceptionHandler 등값
@EnableMethodSecurity // 서비스에서 @PreAuthorize 사용하도록
public class ErpSecurityAutoConfiguration {

    // Gateway가 서비스별 OpenAPI 문서를 모아갈 때 토큰 없이 열어둘 경로 리스트
    static final List<String> SWAGGER_PATHS = List.of("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html");

    // Prometheus가 토큰 없이 지표를 수집할 경로
    static final String METRICS_PATH = "/actuator/prometheus";


    @Bean
    @ConditionalOnMissingBean
    JwtAuthenticationConverter
    jwtAuthenticationConverter(ErpSecurityProperties
                               props) {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();

        authorities.setAuthoritiesClaimName(props.roleClaim());
        authorities.setAuthorityPrefix("ROLE_");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }

    @Bean
    @ConditionalOnMissingBean(SecurityFilterChain.class)
    SecurityFilterChain erpSecurityFilterChain(HttpSecurity http,
                                               ErpSecurityProperties props,
                                               JwtAuthenticationConverter converter,
                                               JsonMapper jsonMapper) throws Exception {
        ErpAuthenticationEntryPoint entryPoint = new ErpAuthenticationEntryPoint(jsonMapper);
        ErpAccessDeniedHandler deniedHandler = new ErpAccessDeniedHandler(jsonMapper);

        List<String> permitPaths = new ArrayList<>(props.permitPaths());
        if (props.permitSwagger()) {
            permitPaths.addAll(SWAGGER_PATHS);
        }
        if (props.permitMetrics()) {
            permitPaths.add(METRICS_PATH);
        }

        http.csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(permitPaths.toArray(String[]::new)).permitAll()
                        .requestMatchers(props.permitPaths().toArray(String[]::new)).permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(o -> o
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(converter))
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(deniedHandler))
                .exceptionHandling(e -> e
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(deniedHandler));
        return http.build();
    }


    /**
     * 검증모듈이 JWT를 검증 할 때 issuer 검증기 Bean을 제공함으로써 우리 서비스의 Auth/UserService가 발급한 사실까지 검증
     */
    @Bean
    @ConditionalOnProperty("erp.security.issuer")
    OAuth2TokenValidator<Jwt> erpIssuerValidator(ErpSecurityProperties props) {
        return new JwtIssuerValidator(props.issuer());
    }
}
