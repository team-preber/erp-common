package com.preber.erpcommon.security.error;

import com.preber.erpcommon.security.fixture.TestSecuredController;
import com.preber.erpcommon.security.testfixture.TestTokenFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;

import java.io.IOException;
import java.net.URI;
import java.net.http.*;


import static org.assertj.core.api.AssertionsForClassTypes.assertThat;

/**
 * sendError → /error 재디스패치는 실제 서블릿 컨테이너에서만 일어나므로 MockMvc가 아니라 실제 Tomcat을 띄운다.
 */
@SpringBootTest(
        classes = ErrorDispatchTest.TestApp.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "erp.security.permit-paths=/api/v1/public/**",
                "spring.security.oauth2.resourceserver.jwt.public-key-location=" + TestTokenFactory.PUBLIC_KEY_LOCATION
        })
class ErrorDispatchTest {

    @LocalServerPort
    private int port;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    /** 실제 서비스처럼 전체 자동설정(우리 모듈 포함)을 켠 가짜 앱 */
    @SpringBootConfiguration
    @EnableAutoConfiguration
    @Import(TestSecuredController.class)
    static class TestApp {
    }

    @Test
    @DisplayName("공개 경로에서 sendError(404)를 호출하면 401로 가려지지 않고 404가 전달된다")
    void publicEndpointErrorKeepsOriginalStatus() throws Exception {
        assertThat(get("/api/v1/public/send-404").statusCode()).isEqualTo(404);
    }

    @Test
    @DisplayName("/error를 직접 요청하면 여전히 인증이 필요하다 (401)")
    void directErrorRequestStillRequiresAuthentication() throws Exception {
        assertThat(get("/error").statusCode()).isEqualTo(401);
    }

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
