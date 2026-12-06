package com.preber.erpcommon.web.testdomain;

import com.preber.erpcommon.web.exception.BusinessException;
import com.preber.erpcommon.web.exception.ErrorCode;
import com.preber.erpcommon.web.response.ErpResponse;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/test-resources")
public class TestResourceController {

    @PostMapping
    ErpResponse<TestResourceRequest> create(@RequestBody TestResourceRequest request) {
        return ErpResponse.created(request);
    }

    @DeleteMapping("/1")
    ErpResponse<Void> delete() {
        return ErpResponse.noContent();
    }

    @GetMapping("/missing")
    ErpResponse<TestResourceRequest> missing() {
        throw TestResourceException.of(TestResourceErrorCode.TEST_RESOURCE_NOT_FOUND);
    }

    record TestResourceRequest(String name, long count) {}

    @Getter
    @RequiredArgsConstructor
    private enum TestResourceErrorCode implements ErrorCode {
        TEST_RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "TEST_RESOURCE_NOT_FOUND", "테스트 리소스를 찾을 수 없습니다.");

        private final HttpStatus status;
        private final String code;
        private final String message;
    }

    private static final class TestResourceException extends BusinessException {

        private TestResourceException(TestResourceErrorCode errorCode) {
            super(errorCode);
        }

        private static TestResourceException of(TestResourceErrorCode errorCode) {
            return new TestResourceException(errorCode);
        }
    }
}
