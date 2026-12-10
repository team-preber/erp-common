package com.preber.erpcommon.security.jwt;

import com.preber.erpcommon.security.autoconfigure.ErpSecurityAutoConfiguration;
import com.preber.erpcommon.security.fixture.TestSecuredController;
import com.preber.erpcommon.security.testfixture.TestTokenFactory;
import com.preber.erpcommon.web.autoconfigure.ErpCommonWebAutoConfiguration;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static com.preber.erpcommon.security.testfixture.TestTokenFactory.AUDIENCE;
import static com.preber.erpcommon.security.testfixture.TestTokenFactory.ISSUER;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * JwtDecoder를 mock하지 않고 실제 검증 → 운영과 같은 Boot 설정(공개키 파일, iss, aud)으로 진짜 RS256 검증.
 */
@WebMvcTest(controllers = TestSecuredController.class)
@Import(TestSecuredController.class) // @SpringBootConfiguration엔 컴포넌트 스캔이 없어서 직접 등록
@ImportAutoConfiguration({ErpSecurityAutoConfiguration.class, ErpCommonWebAutoConfiguration.class})
@TestPropertySource(properties = {
        "spring.security.oauth2.resourceserver.jwt.public-key-location=" + TestTokenFactory.PUBLIC_KEY_LOCATION,
        "spring.security.oauth2.resourceserver.jwt.jws-algorithms=RS256",
        "erp.security.issuer=" + ISSUER,
        "spring.security.oauth2.resourceserver.jwt.audiences=" + AUDIENCE
})
class JwtVerificationTest {

    private static TestTokenFactory tokens;

    @Autowired
    private MockMvc mockMvc;

    @BeforeAll
    static void setUpTokens() {
        tokens = TestTokenFactory.fromTestKeys();
    }

    @Test
    @DisplayName("테스트 개인키로 서명한 정상 토큰은 200")
    void validToken() throws Exception {
        mockMvc.perform(get("/api/v1/test").header(HttpHeaders.AUTHORIZATION, bearer(tokens.validToken("USER"))))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("토큰의 role claim이 실제로 권한이 된다 (ADMIN 경로 200)")
    void roleClaimBecomesAuthority() throws Exception {
        mockMvc.perform(get("/api/v1/admin/test").header(HttpHeaders.AUTHORIZATION, bearer(tokens.validToken("ADMIN"))))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("다른 키로 서명한 토큰은 401")
    void tokenSignedWithOtherKey() throws Exception {
        String forged = TestTokenFactory.fromRandomKeys().validToken("ADMIN");

        mockMvc.perform(get("/api/v1/test").header(HttpHeaders.AUTHORIZATION, bearer(forged)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("만료된 토큰은 401 (기본 허용 오차 60초보다 과거)")
    void expiredToken() throws Exception {
        String expired = tokens.token(TestTokenFactory.DEFAULT_SUBJECT, "USER", ISSUER, AUDIENCE, Instant.now().minusSeconds(120));

        mockMvc.perform(get("/api/v1/test").header(HttpHeaders.AUTHORIZATION, bearer(expired)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("iss가 다르면 401")
    void wrongIssuer() throws Exception {
        String token = tokens.token(TestTokenFactory.DEFAULT_SUBJECT, "USER", "someone-else", AUDIENCE, Instant.now().plusSeconds(600));

        mockMvc.perform(get("/api/v1/test").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("aud가 다르면 401")
    void wrongAudience() throws Exception {
        String token = tokens.token(TestTokenFactory.DEFAULT_SUBJECT, "USER", ISSUER, "other-api", Instant.now().plusSeconds(600));

        mockMvc.perform(get("/api/v1/test").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("형식이 깨진 토큰은 401")
    void malformedToken() throws Exception {
        mockMvc.perform(get("/api/v1/test").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("검증에 실패하면 WWW-Authenticate 헤더에 invalid_token을 담는다")
    void invalidTokenHasChallengeHeader() throws Exception {
        String forged = TestTokenFactory.fromRandomKeys().validToken("USER");

        mockMvc.perform(get("/api/v1/test").header(HttpHeaders.AUTHORIZATION, bearer(forged)))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE,
                        org.hamcrest.Matchers.containsString("error=\"invalid_token\"")));
    }

    private String bearer(String token) {
        return "Bearer " + token;
    }
}
