package com.preber.erpcommon.web.autoconfigure;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class ErpMetricsAutoConfigurationTest {

    private static final String EXPOSURE = "management.endpoints.web.exposure.include";

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ErpMetricsAutoConfiguration.class));

    @Test
    @DisplayName("health와 prometheus를 공개하고 지표에 서비스 이름을 붙인다")
    void providesDefaults() {
        runner.withPropertyValues("spring.application.name=erp-test").run(context -> {
            assertThat(context.getEnvironment().getProperty(EXPOSURE)).isEqualTo("health,prometheus");
            assertThat(context.getEnvironment().getProperty("management.metrics.tags.application")).isEqualTo("erp-test");
        });
    }

    @Test
    @DisplayName("서비스가 공개 범위를 직접 설정하면 그 값을 쓴다")
    void serviceSettingWins() {
        runner.withPropertyValues(EXPOSURE + "=health").run(context ->
                assertThat(context.getEnvironment().getProperty(EXPOSURE)).isEqualTo("health"));
    }

    @Test
    @DisplayName("AutoConfiguration.imports 파일에 등록되어 있다")
    void isRegisteredInImportsFile() {
        assertThat(ImportCandidates.load(AutoConfiguration.class, getClass().getClassLoader()).getCandidates())
                .contains(ErpMetricsAutoConfiguration.class.getName());
    }
}
