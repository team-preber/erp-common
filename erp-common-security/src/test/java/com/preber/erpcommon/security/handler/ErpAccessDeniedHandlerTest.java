package com.preber.erpcommon.security.handler;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

class ErpAccessDeniedHandlerTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final ErpAccessDeniedHandler handler = new ErpAccessDeniedHandler(jsonMapper);

    @Test
    @DisplayName("권한 부족 시 403과 ACCESS_DENIED 코드를 반환한다")
    void writesForbiddenResponse() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.handle(new MockHttpServletRequest(), response, new AccessDeniedException("denied"));

        // 403 응답 확인
        assertThat(response.getStatus()).isEqualTo(403);
        // 응답 바디 인코딩 형식
        JsonNode body = jsonMapper.readTree(response.getContentAsString(StandardCharsets.UTF_8));
        // 응답 코드 확인
        assertThat(body.get("code").asString()).isEqualTo("ACCESS_DENIED");
    }

}
