package com.preber.erpcommon.security.metrics;

import com.preber.erpcommon.security.testfixture.TestTokenFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 지표 경로는 Actuator, Micrometer, 보안 자동 설정이 함께 맞아야 열리므로 전체 자동 설정으로 실제 Tomcat을 띄운다.
 * 서비스가 permit-paths를 직접 정한 경우(erp-user, erp-sales)에도 열리는지 보기 위해 지표와 무관한 경로를 넣는다.
 */
class MetricsEndpointTest {

    private static final String PUBLIC_KEY =
            "spring.security.oauth2.resourceserver.jwt.public-key-location=" + TestTokenFactory.PUBLIC_KEY_LOCATION;
    private static final String PERMIT_PATHS = "erp.security.permit-paths=/actuator/health/**";
    private static final String APPLICATION_NAME = "spring.application.name=erp-test";

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class TestApp {
    }

    @Nested
    @SpringBootTest(classes = TestApp.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
            properties = {PUBLIC_KEY, PERMIT_PATHS, APPLICATION_NAME})
    @AutoConfigureMetrics
    class PermittedByDefault {

        @LocalServerPort
        private int port;

        @Test
        @DisplayName("토큰 없이 서비스 이름이 붙은 JVM 지표를 조회한다")
        void exposesJvmMetricsWithoutToken() throws Exception {
            HttpResponse<String> response = get(port, "/actuator/prometheus");

            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.body().lines())
                    .anyMatch(line -> line.startsWith("jvm_memory_used_bytes{") && line.contains("application=\"erp-test\""));
        }

        @Test
        @DisplayName("상태 확인은 그대로 열려 있고 다른 Actuator 경로는 토큰이 필요하다")
        void keepsOtherEndpointsProtected() throws Exception {
            assertThat(get(port, "/actuator/health").statusCode()).isEqualTo(200);
            assertThat(get(port, "/actuator/env").statusCode()).isEqualTo(401);
        }
    }

    @Nested
    @SpringBootTest(classes = TestApp.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
            properties = {PUBLIC_KEY, PERMIT_PATHS, APPLICATION_NAME, "erp.security.permit-metrics=false"})
    @AutoConfigureMetrics
    class PermitDisabled {

        @LocalServerPort
        private int port;

        @Test
        @DisplayName("permit-metrics=false이면 토큰이 없을 때 401을 반환한다")
        void requiresToken() throws Exception {
            assertThat(get(port, "/actuator/prometheus").statusCode()).isEqualTo(401);
        }
    }

    private static HttpResponse<String> get(int port, String path) throws IOException, InterruptedException {
        try (HttpClient client = HttpClient.newHttpClient()) {
            return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
        }
    }
}
