package com.preber.erpcommon.security.authorization;

import com.preber.erpcommon.security.autoconfigure.ErpSecurityAutoConfiguration;
import com.preber.erpcommon.security.fixture.TestSecuredController;
import com.preber.erpcommon.web.autoconfigure.ErpCommonWebAutoConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = TestSecuredController.class)
@Import(TestSecuredController.class)
@ImportAutoConfiguration({ErpSecurityAutoConfiguration.class, ErpCommonWebAutoConfiguration.class})
@TestPropertySource(properties = "erp.security.permit-paths=/api/v1/**") // 일부러 /api/v1/admin/** 와 겹치게
public class AdminPathPrecedenceTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    @DisplayName("permit-path와 겹쳐도 익명의 관리자 경로 요청은 401응답을 반환한다.")
    void anonymousAdminRequestIsUnauthorized() throws Exception {
        mockMvc.perform(get("/api/v1/admin/test"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("permit-paths와 겹쳐도 ADMIN이 아니면 관리자 경로는 403 응답 반환")
    void nonAdminRequestIsForbidden() throws Exception {
        mockMvc.perform(get("/api/v1/admin/test").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("ADMIN은 관리자 경로 200응답 반환")
    void adminRequestIsAllowed() throws Exception {
        mockMvc.perform(get("/api/v1/admin/test").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("관리자 경로가 아닌 공개 경로는 그대로 토큰 없이 200 응답 반환")
    void otherPermittedPathStillOpen() throws Exception {
        mockMvc.perform(get("/api/v1/test"))
                .andExpect(status().isOk());
    }
}
