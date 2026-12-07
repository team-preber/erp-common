package com.preber.erpcommon.security.autoconfigure;

import com.preber.erpcommon.security.fixture.TestSecuredController;
import com.preber.erpcommon.web.autoconfigure.ErpCommonWebAutoConfiguration;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.junit.jupiter.api.Assertions.*;

@WebMvcTest(controllers = TestSecuredController.class)
@ImportAutoConfiguration({ErpSecurityAutoConfiguration.class, ErpCommonWebAutoConfiguration.class})
class ErpSecurityAutoConfigurationTest {
    @Autowired
    MockMvc mockMvc;
    @MockitoBean
    JwtDecoder jwtDecoder;


}
