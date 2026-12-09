package com.preber.erpcommon.web.swagger;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 서비스마다 다른 문서 정보를 yml(erp.swagger.*)로 받도록한다.
 * 서비스는 코드 없이 yml만으로 swagger 문서를 불러온다.
 */
@ConfigurationProperties("erp.swagger")
public record ErpSwaggerProperties(
        @DefaultValue("ERP API")
        String title,

        @DefaultValue("")
        String description,

        @DefaultValue("v1")
        String version,

        // Gateway 주소. 지정하면 Swagger의 Try it out 요청이 서비스 포트가 아니라 Gateway로 간다.
        // 비워 두면 springdoc이 요청 주소로 추론(Gateway 없이 서비스만 띄운 로컬 개발시 spring doc을 사용하기 위함).
        String serverUrl
) {
}