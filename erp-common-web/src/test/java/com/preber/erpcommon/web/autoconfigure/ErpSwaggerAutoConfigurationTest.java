package com.preber.erpcommon.web.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

/**
 * 컨테이너나 서버 없이 자동설정 조건만 빠르게 검증한다.
 */
class ErpSwaggerAutoConfigurationTest {

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ErpSwaggerAutoConfiguration.class));

    @Test
    @DisplayName("프로퍼티 값으로 문서 정보와 Bearer 스킴이 등록된다")
    void registerOpenApiWithProperties() {
        runner.withPropertyValues(
                        "erp.swagger.title=Sales API",
                        "erp.swagger.version=v1")
                .run(context -> {
                    OpenAPI openApi = context.getBean(OpenAPI.class);
                    Info info = openApi.getInfo();
                    SecurityScheme scheme = openApi.getComponents()
                            .getSecuritySchemes()
                            .get(ErpSwaggerAutoConfiguration.BEARER_SCHEME);

                    assertThat(info.getTitle()).isEqualTo("Sales API");
                    assertThat(scheme.getScheme()).isEqualTo("bearer");
                    assertThat(scheme.getBearerFormat()).isEqualTo("JWT");
                    assertThat(openApi.getSecurity()).hasSize(1);
                });
    }

    @Test
    @DisplayName("server-url을 지정하면 Gateway 주소가 서버로 고정된다")
    void fixServerUrlToGateway() {
        runner.withPropertyValues("erp.swagger.server-url=http://localhost:8000")
                .run(context -> {
                    OpenAPI openApi = context.getBean(OpenAPI.class);

                    assertThat(openApi.getServers()).hasSize(1);
                    assertThat(openApi.getServers().get(0).getUrl()).isEqualTo("http://localhost:8000");
                });
    }

    @Test
    @DisplayName("server-url이 없으면 서버를 지정하지 않는다")
    void noServerWhenUrlMissing() {
        runner.run(context -> {
            OpenAPI openApi = context.getBean(OpenAPI.class);

            assertThat(openApi.getServers()).isNullOrEmpty();
        });
    }

    @Test
    @DisplayName("서비스가 OpenAPI Bean을 직접 정의하면 공통 설정은 물러난다")
    void backOffWhenServiceDefinesBean() {
        OpenAPI custom = new OpenAPI().info(new Info().title("custom"));

        runner.withBean(OpenAPI.class, () -> custom)
                .run(context -> {
                    assertThat(context).hasSingleBean(OpenAPI.class);
                    assertThat(context.getBean(OpenAPI.class).getInfo().getTitle()).isEqualTo("custom");
                });
    }

    @Test
    @DisplayName("springdoc이 없는 서비스에는 적용되지 않는다")
    void notAppliedWithoutSpringdoc() {
        // FilteredClassLoader: OpenAPI 클래스가 클래스패스에 없는 상황을 흉내 낸다
        runner.withClassLoader(new FilteredClassLoader(OpenAPI.class))
                .run(context -> assertThat(context).doesNotHaveBean(OpenAPI.class));
    }
}가
