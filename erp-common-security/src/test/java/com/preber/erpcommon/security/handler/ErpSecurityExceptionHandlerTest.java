package com.preber.erpcommon.security.handler;

import com.preber.erpcommon.web.response.ErpResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;

public class ErpSecurityExceptionHandlerTest {

    private final ErpSecurityExceptionHandler handler = new ErpSecurityExceptionHandler();

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("익명 사용자의 AccessDenied는 401응답 바디와 WWW-Authenticate: Bearer 헤더를 만든다")
    void anonymousAccessDeniedAddsBearerHeader() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken(
                "key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
        MockHttpServletResponse response = new MockHttpServletResponse();

        ErpResponse<Void> body = handler.handleAccessDenied(
                new AccessDeniedException("denied"), new MockHttpServletRequest(), response);

        assertThat(body.getStatus()).isEqualTo(401);
        assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
    }

    @Test
    @DisplayName("AuthenticationException은 필터와 같은 형식의 WWW-Authenticate 헤더를 만든다")
    void authenticationExceptionAddsBearerHeader() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        ErpResponse<Void> body = handler.handleAuthentication(
                new InvalidBearerTokenException("expired"), new MockHttpServletRequest(), response);

        assertThat(body.getStatus()).isEqualTo(401);
        assertThat(response.getHeader(HttpHeaders.WWW_AUTHENTICATE))
                .startsWith("Bearer")
                .contains("error=\"invalid_token\"");
    }
}
