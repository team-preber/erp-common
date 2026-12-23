package com.preber.erpcommon.security.autoconfigure;

import com.preber.erpcommon.security.config.ErpSecurityProperties;
import com.preber.erpcommon.security.handler.ErpSecurityExceptionHandler;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration;
import org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * "의존성으로 넣었을 때 어떤 Bean이 생기고 언제 빠지는가"를 검증
 */
class ErpSecurityAutoConfigurationTest {

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    ErpSecurityAutoConfiguration.class,
                    ServletWebSecurityAutoConfiguration.class,   // HttpSecurity 제공
                    JacksonAutoConfiguration.class))             // JsonMapper 제공
            .withBean(JwtDecoder.class, () -> mock(JwtDecoder.class));

    @Test
    @DisplayName("서블릿 앱에서는 필터체인, 권한 변환기, 예외 핸들러가 등록된다")
    void registersBeans() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(SecurityFilterChain.class);
            assertThat(context).hasBean("erpSecurityFilterChain");
            assertThat(context).hasSingleBean(JwtAuthenticationConverter.class);
            assertThat(context).hasSingleBean(ErpSecurityExceptionHandler.class);
        });
    }

    @Test
    @DisplayName("프로퍼티 기본값이 적용된다")
    void bindsDefaultProperties() {
        runner.run(context -> {
            ErpSecurityProperties props = context.getBean(ErpSecurityProperties.class);
            assertThat(props.roleClaim()).isEqualTo("role");
            assertThat(props.permitPaths()).containsExactly("/actuator/health/**");
            assertThat(props.permitSwagger()).isTrue();
            assertThat(props.permitMetrics()).isTrue();
            assertThat(props.issuer()).isNull();
        });
    }

    @Test
    @DisplayName("프로퍼티를 재정의할 수 있다")
    void bindsCustomProperties() {
        runner.withPropertyValues(
                        "erp.security.role-claim=roles",
                        "erp.security.permit-paths=/api/v1/auth/login,/api/v1/auth/refresh")
                .run(context -> {
                    ErpSecurityProperties props = context.getBean(ErpSecurityProperties.class);
                    assertThat(props.roleClaim()).isEqualTo("roles");
                    assertThat(props.permitPaths()).containsExactly("/api/v1/auth/login", "/api/v1/auth/refresh");
                });
    }

    @Test
    @DisplayName("erp.security.issuer가 있으면 issuer 검증기 Bean이 등록된다")
    void registersIssuerValidatorWhenIssuerConfigured() {
        runner.withPropertyValues("erp.security.issuer=erp-auth")
                .run(context -> assertThat(context).hasSingleBean(OAuth2TokenValidator.class));
    }

    @Test
    @DisplayName("erp.security.issuer가 없으면 issuer 검증기 Bean이 없다")
    void noIssuerValidatorWithoutIssuer() {
        runner.run(context -> assertThat(context).doesNotHaveBean(OAuth2TokenValidator.class));
    }

    @Test
    @DisplayName("서비스가 SecurityFilterChain을 직접 정의하면 우리 체인은 등록되지 않는다")
    void backsOffWhenUserDefinesFilterChain() {
        runner.withUserConfiguration(CustomFilterChainConfig.class)
                .run(context -> {
                    assertThat(context).hasSingleBean(SecurityFilterChain.class);
                    assertThat(context).hasBean("customFilterChain");
                    assertThat(context).doesNotHaveBean("erpSecurityFilterChain");
                });
    }

    @Test
    @DisplayName("WebFlux 앱(Gateway)에서는 자동설정이 동작하지 않는다")
    void doesNotApplyToReactiveApp() {
        new ReactiveWebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ErpSecurityAutoConfiguration.class))
                .run(context -> assertThat(context).doesNotHaveBean(ErpSecurityAutoConfiguration.class));
    }

    @Test
    @DisplayName("AutoConfiguration.imports 파일에 등록되어 있다")
    void isRegisteredInImportsFile() {
        List<String> candidates = ImportCandidates
                .load(AutoConfiguration.class, getClass().getClassLoader())
                .getCandidates();

        assertThat(candidates).contains(ErpSecurityAutoConfiguration.class.getName());
    }

    @Configuration(proxyBeanMethods = false)
    static class CustomFilterChainConfig {
        @Bean
        SecurityFilterChain customFilterChain(HttpSecurity http) throws Exception {
            return http.build();
        }
    }
}
