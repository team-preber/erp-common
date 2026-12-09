package com.preber.erpcommon.security.fixture;

import com.preber.erpcommon.web.response.ErpResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TestSecuredController {

    // OpenApi 문서 인가 허용 테스트
    @GetMapping("/v3/api-docs/test")
    public ErpResponse<String> apiDocs() {
        return ErpResponse.ok("docs");
    }

    @GetMapping("/api/v1/public/ping")
    public ErpResponse<String> publicPing() {
        return ErpResponse.ok("public");
    }

    @GetMapping("/api/v1/test")
    public ErpResponse<String> authenticated() {
        return ErpResponse.ok("ok");
    }

    @GetMapping("/api/v1/admin/test")
    public ErpResponse<String> adminPath() {
        return ErpResponse.ok("admin");
    }

    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/api/v1/method-secured")
    public ErpResponse<String> methodSecured() {
        return ErpResponse.ok("method");
    }
}
