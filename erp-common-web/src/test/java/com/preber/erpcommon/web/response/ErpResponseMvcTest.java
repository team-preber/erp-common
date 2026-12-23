package com.preber.erpcommon.web.response;

import com.preber.erpcommon.web.autoconfigure.ErpCommonWebAutoConfiguration;
import com.preber.erpcommon.web.exception.ErrorCode;
import com.preber.erpcommon.web.fixture.TestResourceController;
import com.preber.erpcommon.web.fixture.TestResourceController.TestResourceErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringJUnitWebConfig(ErpResponseMvcTest.WebConfig.class)
class ErpResponseMvcTest {

    @Autowired
    private WebApplicationContext context;

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
    }

    @Test
    @DisplayName("생성에 성공하면 실제 HTTP 상태를 201로 설정한다")
    void setsTheActualStatusToCreated() throws Exception {
        mvc.perform(post("/test-resources").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "테스트 리소스", "count": 3}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.data.count").value(3))
                .andExpect(jsonPath("$.code").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.message").doesNotHaveJsonPath());
    }

    @Test
    @DisplayName("접수만 하고 나중에 처리하면 실제 HTTP 상태를 202로 설정한다")
    void setsTheActualStatusToAccepted() throws Exception {
        mvc.perform(post("/test-resources/1/process"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value(202))
                .andExpect(jsonPath("$.data").value("처리 중"));
    }

    @Test
    @DisplayName("HTTP 204 응답에는 본문과 Content-Type 헤더가 없다")
    void returnsNoBodyForNoContent() throws Exception {
        mvc.perform(delete("/test-resources/1"))
                .andExpect(status().isNoContent())
                .andExpect(header().doesNotExist(HttpHeaders.CONTENT_TYPE))
                .andExpect(content().string(""));
    }

    @Test
    @DisplayName("비즈니스 예외에 전달한 상태와 에러 코드 및 메시지를 반환한다")
    void returnsTheOriginalDomainErrorCodeForABusinessException() throws Exception {
        ErrorCode errorCode = TestResourceErrorCode.TEST_RESOURCE_NOT_FOUND;
        int expectedStatus = errorCode.getStatus().value();

        mvc.perform(get("/test-resources/missing"))
                .andExpect(status().is(expectedStatus))
                .andExpect(jsonPath("$.status").value(expectedStatus))
                .andExpect(jsonPath("$.code").value(errorCode.getCode()))
                .andExpect(jsonPath("$.message").value(errorCode.getMessage()))
                .andExpect(jsonPath("$.data").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.errors").doesNotHaveJsonPath());
    }

    @Test
    @DisplayName("요청 본문 검증에 실패하면 HTTP 400과 필드별 오류를 반환한다")
    void returnsFieldErrorsWhenRequestValidationFails() throws Exception {
        mvc.perform(post("/test-resources").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name": "", "count": 3}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.code").value("INVALID_INPUT_VALUE"))
                .andExpect(jsonPath("$.errors[0].field").value("name"))
                .andExpect(jsonPath("$.errors[0].reason").value("테스트 리소스 이름을 입력해 주세요."));
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @Import({ErpCommonWebAutoConfiguration.class, TestResourceController.class})
    static class WebConfig {}
}
