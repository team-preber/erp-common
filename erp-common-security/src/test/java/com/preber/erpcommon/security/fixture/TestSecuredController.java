package com.preber.erpcommon.security.fixture;

import com.preber.erpcommon.web.response.ErpResponse;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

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

    // 공개 경로지만 메서드 인가가 걸린 api 호출 시
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/api/v1/public/admin-only")
    public ErpResponse<String> publicButAdminOnly() {
        return ErpResponse.ok("admin-only");
    }

    // 공개 경로에서 컨테이너 오류 디스패치를 일으키는 경로
    @GetMapping("/api/v1/public/send-404")
    public void sendNotFound(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_NOT_FOUND);
    }
}
