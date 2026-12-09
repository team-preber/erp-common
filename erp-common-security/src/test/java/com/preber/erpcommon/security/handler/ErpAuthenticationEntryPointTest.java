package com.preber.erpcommon.security.handler;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.BadCredentialsException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.server.resource.BearerTokenErrors;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class ErpAuthenticationEntryPointTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final ErpAuthenticationEntryPoint entryPoint = new ErpAuthenticationEntryPoint(jsonMapper);

    @Test
    @DisplayName("인증 실패시 401과 ErpResponse 형식의 JSON을 반환한다.")
    void writesUnauthorizedResponse() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        entryPoint.commence(new MockHttpServletRequest(), response, new BadCredentialsException("invalid token"));

        // 401 응답 상태 확인
        assertThat(response.getStatus()).isEqualTo(401);
        // 응답 형식 json 확인
        assertThat(response.getContentType()).startsWith("application/json");
        JsonNode body = jsonMapper.readTree(response.getContentAsString(StandardCharsets.UTF_8));
        assertThat(body.get("status").asInt()).isEqualTo(401);
        assertThat(body.get("code").asString()).isEqualTo("UNAUTHORIZED");
        assertThat(body.has("data")).isFalse();
    }

    @Test
    @DisplayName("토큰이 없을 때 WWW-Authenticate: Bearer 헤더를 포함한다")
    void includesBearerChallengeHeader() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        entryPoint.commence(new MockHttpServletRequest(), response, new BadCredentialsException("no token"));
        assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
    }

    @Test
    @DisplayName("유효하지 않은 토큰이면 WWW-Authenticate에 invalid_token 오류를 담는다")
    void includesInvalidTokenErrorInHeader() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        entryPoint.commence(new MockHttpServletRequest(), response, new InvalidBearerTokenException("expired"));
        assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE))
                .startsWith("Bearer")
                .contains("error=\"invalid_token\"");
        assertThat(response.getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("형식이 잘못된 요청(invalid_request)이어도 상태는 401로 고정한다")
    void keepsUnauthorizedStatusForInvalidRequest() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        entryPoint.commence(new MockHttpServletRequest(), response,
                new OAuth2AuthenticationException(BearerTokenErrors.invalidRequest("malformed")));
        assertThat(response.getStatus()).isEqualTo(401);   // 기본 진입점은 400으로 바꾸지만 우리 계약은 401
        assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE)).contains("error=\"invalid_request\"");
        JsonNode body = jsonMapper.readTree(response.getContentAsString(StandardCharsets.UTF_8));
        assertThat(body.get("status").asInt()).isEqualTo(401);
    }

}
