package com.preber.erpcommon.web.response;

import com.preber.erpcommon.web.fixture.TestResourceController.TestResourceErrorCode;
import com.preber.erpcommon.web.response.ErpResponse.FieldErrorResponse;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 다른 서비스가 보낸 응답을 Feign 클라이언트가 ErpResponse로 읽을 수 있는지 검증한다.
 */
class ErpResponseJsonTest {

    private final JsonMapper mapper = JsonMapper.builder().build();

    @Test
    @DisplayName("성공 응답을 쓴 JSON을 다시 읽으면 제네릭 data와 상태가 그대로이고 errors는 빈 목록이다")
    void readsSuccessResponse() {
        String json = mapper.writeValueAsString(ErpResponse.ok(List.of(new TestResource(1L, "테스트 리소스"))));

        ErpResponse<List<TestResource>> response = mapper.readValue(json, new TypeReference<>() {
        });

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getData()).containsExactly(new TestResource(1L, "테스트 리소스"));
        assertThat(response.getCode()).isNull();
        assertThat(response.getMessage()).isNull();
        assertThat(response.getErrors()).isEmpty();
    }

    @Test
    @DisplayName("오류 응답을 쓴 JSON을 다시 읽으면 상태, 코드, 메시지, 필드 오류가 그대로다")
    void readsFailureResponse() {
        String json = mapper.writeValueAsString(ErpResponse.failure(TestResourceErrorCode.TEST_RESOURCE_NOT_FOUND,
                List.of(new FieldErrorResponse("name", "이름은 필수입니다."))));

        ErpResponse<Void> response = mapper.readValue(json, new TypeReference<>() {
        });

        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(response.getCode()).isEqualTo("TEST_RESOURCE_NOT_FOUND");
        assertThat(response.getMessage()).isEqualTo("테스트 리소스를 찾을 수 없습니다.");
        assertThat(response.getData()).isNull();
        assertThat(response.getErrors()).containsExactly(new FieldErrorResponse("name", "이름은 필수입니다."));
    }

    @Test
    @DisplayName("모르는 필드가 있어도 읽는다")
    void ignoresUnknownProperties() {
        ErpResponse<TestResource> response = mapper.readValue("""
                {"status": 200, "data": {"id": 1, "name": "테스트 리소스"}, "traceId": "abc"}
                """, new TypeReference<>() {
        });

        assertThat(response.getData()).isEqualTo(new TestResource(1L, "테스트 리소스"));
    }

    record TestResource(Long id, String name) {
    }
}
