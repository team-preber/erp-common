package com.preber.erpcommon.web.response;

import com.preber.erpcommon.web.exception.GlobalExceptionHandler;
import com.preber.erpcommon.web.testdomain.TestResourceController;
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

@SpringJUnitWebConfig(ErpResponseMvcTests.WebConfig.class)
class ErpResponseMvcTests {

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
                .andExpect(jsonPath("$.data.count").value(3));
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
    @DisplayName("비즈니스 예외의 도메인 에러 코드와 메시지를 반환한다")
    void returnsTheOriginalDomainErrorCodeForABusinessException() throws Exception {
        mvc.perform(get("/test-resources/missing"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.code").value("TEST_RESOURCE_NOT_FOUND"))
                .andExpect(jsonPath("$.message").value("테스트 리소스를 찾을 수 없습니다."))
                .andExpect(jsonPath("$.data").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.errors").doesNotHaveJsonPath());
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @Import({GlobalExceptionHandler.class, ErpResponseAdvice.class, TestResourceController.class})
    static class WebConfig {}
}
