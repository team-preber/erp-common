package com.preber.erpcommon.security.authorization;

import com.preber.erpcommon.security.autoconfigure.ErpSecurityAutoConfiguration;
import com.preber.erpcommon.security.fixture.TestSecuredController;
import com.preber.erpcommon.web.autoconfigure.ErpCommonWebAutoConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 토큰은 이미 유효하다고 보고(jwt() 후처리기), URL·메서드 인가 규칙과 응답 형식만 검증한다.
 */
@WebMvcTest(controllers = TestSecuredController.class)
@Import(TestSecuredController.class) // @SpringBootConfiguration엔 컴포넌트 스캔이 없어서 직접 등록
@ImportAutoConfiguration({ErpSecurityAutoConfiguration.class, ErpCommonWebAutoConfiguration.class})
@TestPropertySource(properties = "erp.security.permit-paths=/api/v1/public/**")
class AuthorizationRuleTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder; // 체인 구성에만 필요, jwt()를 쓰면 호출되지 않는다

    @Test
    @DisplayName("Swagger 문서 경로는 기본으로 토큰 없이 200 (permit-swagger 기본값 true)")
    void swaggerPathPermittedByDefault() throws Exception {
        mockMvc.perform(get("/v3/api-docs/test"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("토큰 없이 보호된 API를 호출하면 401응답을 반환한다.")
    void unauthorizedWithoutToken() throws Exception {
        mockMvc.perform(get("/api/v1/test"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("permit-paths 경로는 토큰 없이 200응답을 반환한다.")
    void permitPathWithoutToken() throws Exception {
        mockMvc.perform(get("/api/v1/public/ping"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value("public"));
    }

    @Test
    @DisplayName("인증된 사용자는 일반 API 200응답을 반환한다.")
    void authenticatedUser() throws Exception {
        mockMvc.perform(get("/api/v1/test").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("ADMIN이 아니면 /api/v1/admin/** 는 403응답을 반환한다.")
    void adminPathForbiddenForUser() throws Exception {
        mockMvc.perform(get("/api/v1/admin/test").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    @DisplayName("ADMIN은 /api/v1/admin/** 200응답을 반환한다.")
    void adminPathAllowedForAdmin() throws Exception {
        mockMvc.perform(get("/api/v1/admin/test").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("@PreAuthorize 거부는 500이 아니라 403응답을 반환한다.")
    void methodSecurityDeniedIs403() throws Exception {
        mockMvc.perform(get("/api/v1/method-secured").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));
    }

    @Test
    @DisplayName("@PreAuthorize 통과 시 200응답을 반환한다.")
    void methodSecurityAllowed() throws Exception {
        mockMvc.perform(get("/api/v1/method-secured").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("공개 경로의 @PreAuthorize 거부: 익명 요청은 403이 아니라 401응답을 반환한다.")
    void anonymousDeniedByMethodSecurityOnPublicPathIs401() throws Exception {
        mockMvc.perform(get("/api/v1/public/admin-only"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, org.hamcrest.Matchers.startsWith("Bearer")));
    }

    @Test
    @DisplayName("공개 경로의 @PreAuthorize 거부: 인증된 사용자의 권한 부족은 403 응답을 반환한다.")
    void authenticatedDeniedByMethodSecurityOnPublicPathIs403() throws Exception {
        mockMvc.perform(get("/api/v1/public/admin-only").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"))
                .andExpect(header().doesNotExist(HttpHeaders.WWW_AUTHENTICATE));
    }
}
