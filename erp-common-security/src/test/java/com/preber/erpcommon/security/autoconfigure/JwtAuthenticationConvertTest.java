package com.preber.erpcommon.security.autoconfigure;

import com.preber.erpcommon.security.config.ErpSecurityProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class JwtAuthenticationConvertTest {

    private final ErpSecurityAutoConfiguration config = new ErpSecurityAutoConfiguration();

    @Test
    @DisplayName("role Claim을 ROLE_접두사가 붙은 권한으로 변환한다.")
    void convertRoleClaimToAuthority() {
        JwtAuthenticationConverter converter =
                config.jwtAuthenticationConverter(new ErpSecurityProperties(List.of(), "role", null, true, true));

        AbstractAuthenticationToken authentication = converter.convert(jwtWithClaim("role","ADMIN"));

        assertThat(roleAuthorities(authentication)).containsExactlyInAnyOrder("ROLE_ADMIN");
        assertThat(authentication.getName()).isEqualTo("1");
    }

    @Test
    @DisplayName("Claim 이름을 프로퍼티로 바꿀 수 있다.")
    void usersConfiguredClaimName() {
        JwtAuthenticationConverter converter =
                config.jwtAuthenticationConverter(new ErpSecurityProperties(List.of(), "roles" ,null, true, true));

        AbstractAuthenticationToken authentication =
                converter.convert(jwtWithClaim("roles", List.of("ADMIN","USER")));

        assertThat(roleAuthorities(authentication)).containsExactlyInAnyOrder("ROLE_ADMIN", "ROLE_USER");
    }

    @Test
    @DisplayName("role claim이 없으면 권한이 비어있다")
    void noAuthoritiesWithoutRoleClaim() {
        JwtAuthenticationConverter converter =
                config.jwtAuthenticationConverter(new ErpSecurityProperties(List.of(), "role", null,true, true));

        AbstractAuthenticationToken authentication = converter.convert(jwtWithClaim("other", "x"));

        assertThat(roleAuthorities(authentication)).isEmpty();
    }

    /**
     * Spring Security 7은 Bearer 인증 시 FACTOR_BEARER 권한을 자동으로 추가하므로 ROLE_ 권한만 골라서 비교
     */
    private List<String> roleAuthorities(AbstractAuthenticationToken authentication) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith("ROLE_"))
                .toList();
    }

    private Jwt jwtWithClaim(String name, Object value) {
        return Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject("1")
                .claim(name, value)
                .build();
    }
}
