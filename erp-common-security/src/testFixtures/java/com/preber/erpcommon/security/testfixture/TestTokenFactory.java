package com.preber.erpcommon.security.testfixture;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.List;

/**
 * 테스트에서 User/Auth 서비스 역할을 대신하는 토큰 발급기.
 * 테스트 개인키로 RS256 토큰을 서명하고, 서비스는 짝이 되는 테스트 공개키로 실제 검증한다.
 *
 * 공유하는 이유: claim 이름(role), iss, aud, 알고리즘이 security 모듈의 검증 규칙과
 * 정확히 같아야 한다. 서비스마다 따로 만들면 security가 바뀔 때 하나씩 어긋난다.
 *
 * 주의: 여기의 키쌍은 테스트 전용이다. 운영 User/Auth 키와 절대 섞지 않는다.
 */
public final class TestTokenFactory {

    // User/Auth가 실제로 발급하는 값과 맞춘다. 바뀌면 여기만 고친다.
    public static final String ISSUER = "erp-auth";
    public static final String AUDIENCE = "erp-api";
    public static final String DEFAULT_SUBJECT = "1";

    // 서비스 테스트 설정에서 그대로 참조할 수 있게 경로를 상수로 공개한다.
    // 서비스의 리소스 경로(keys/ 등)와 겹치지 않도록 모듈 전용 폴더 이름을 쓴다.
    public static final String PUBLIC_KEY_LOCATION = "classpath:erp-security-test/test-public.pem";
    private static final String PUBLIC_KEY_PATH = "erp-security-test/test-public.pem";
    private static final String PRIVATE_KEY_PATH = "erp-security-test/test-private.pem";

    private static final long DEFAULT_TTL_SECONDS = 1800;

    private final JwtEncoder encoder;

    private TestTokenFactory(RSAPublicKey publicKey, RSAPrivateKey privateKey) {
        RSAKey rsaKey = new RSAKey.Builder(publicKey).privateKey(privateKey).build();
        this.encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(rsaKey)));
    }

    /**
     * 공유 테스트 키쌍으로 서명한다. 정상 토큰 시나리오용.
     * checked 예외 대신 UncheckedIOException을 던져서
     * private static final TestTokenFactory TOKENS = TestTokenFactory.fromTestKeys(); 처럼 바로 쓸 수 있게 한다.
     */
    public static TestTokenFactory fromTestKeys() {
        try (InputStream pub = new ClassPathResource(PUBLIC_KEY_PATH).getInputStream();
             InputStream pri = new ClassPathResource(PRIVATE_KEY_PATH).getInputStream()) {
            RSAPublicKey publicKey = RsaKeyConverters.x509().convert(pub);
            RSAPrivateKey privateKey = RsaKeyConverters.pkcs8().convert(pri);
            return new TestTokenFactory(publicKey, privateKey);
        } catch (IOException e) {
            throw new UncheckedIOException("테스트 키 파일을 읽을 수 없습니다", e);
        }
    }

    /** 서비스가 모르는 다른 키쌍으로 서명한다. 위조 토큰(401) 시나리오용. */
    public static TestTokenFactory fromRandomKeys() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair keyPair = generator.generateKeyPair();
            return new TestTokenFactory((RSAPublicKey) keyPair.getPublic(), (RSAPrivateKey) keyPair.getPrivate());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 가장 흔한 경우: 기본 사용자(sub=1)의 유효한 토큰 */
    public String validToken(String role) {
        return validToken(DEFAULT_SUBJECT, role);
    }

    /**
     * 사용자를 지정한 유효한 토큰.
     * "본인 데이터만 조회" 같은 테스트에서 sub(userId)를 바꿔 가며 쓴다.
     */
    public String validToken(String subject, String role) {
        return token(subject, role, ISSUER, AUDIENCE, Instant.now().plusSeconds(DEFAULT_TTL_SECONDS));
    }

    /** 만료, iss/aud 불일치 같은 실패 시나리오용. 모든 값을 직접 지정한다. */
    public String token(String subject, String role, String issuer, String audience, Instant expiresAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject(subject)
                .issuer(issuer)
                .audience(List.of(audience))
                .issuedAt(expiresAt.minusSeconds(DEFAULT_TTL_SECONDS))
                .expiresAt(expiresAt)
                .claim("role", role) // ErpSecurityProperties.roleClaim 기본값과 같아야 한다
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
