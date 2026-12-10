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
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = TestSecuredController.class)
@Import(TestSecuredController.class)
@ImportAutoConfiguration({ErpSecurityAutoConfiguration.class, ErpCommonWebAutoConfiguration.class})
@TestPropertySource(properties = "erp.security.permit-swagger=false")
public class SwaggerPermitDisabledTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    @DisplayName("permit-swagger = false이면 Swagger 문서 경로도 토큰이 없으면 401응답을 반환한다.")
    void swaggerPathRequiresTokenWhenDisabled() throws Exception {
        mockMvc.perform(get("/v3/api-docs/test")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

}
