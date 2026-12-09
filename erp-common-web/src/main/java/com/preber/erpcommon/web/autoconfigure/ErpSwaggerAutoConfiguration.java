package com.preber.erpcommon.web.autoconfigure;

import com.preber.erpcommon.web.swagger.ErpSwaggerProperties;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 모든 서비스에 같은 형태의 OpenAPI 문서를 제공
 * ConditionalOnClass(OpenAPI.class) 설정을 통해 springdoc이 없는 서비스에서
 * 예외처리, 응답 설정 등을 유지하기 위해 클래스 분리
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
// 서비스가 spring doc을 선언했을때만 동작하도록
@ConditionalOnClass(OpenAPI.class)
@EnableConfigurationProperties(ErpSwaggerProperties.class)
public class ErpSwaggerAutoConfiguration {

    // Swagger UI의 Authorize 창에 표시될 스킴
    public static final String BEARER_SCHEME = "bearerAuth";

    @Bean
    // 서비스에서 OpenAPI Bean을 직접 정의하면 해당 서비스를 우선하고 이 설정을 무시
    @ConditionalOnMissingBean
    public OpenAPI erpOpenApi(ErpSwaggerProperties properties) {
        OpenAPI openApi = new OpenAPI()
                .info(new Info()
                        .title(properties.title())
                        .description(properties.description())
                        .version(properties.version()))
                // JWT Bearer 스킴을 등록하여 UI에 Authorize 버튼을 만들고 토큰을 한번 넣으면 모든 요청에
                // Authorization: Bearer 헤더를 붙여 요청하는 기능을 제공한다.
                .components(new Components()
                        .addSecuritySchemes(BEARER_SCHEME, new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")))
                // 모든 컨트롤러에 Bearer 토큰 스킴 적용
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME));

        if (StringUtils.hasText(properties.serverUrl())) {
            openApi.servers(List.of(new Server().url(properties.serverUrl())));
        }
        return openApi;
    }
}
