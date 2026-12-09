package com.preber.erpcommon.security.fixture;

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
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.List;


/**
 * 테스트용 USer/Auth 역할을 하는 토큰 생성기로, 테스트 개인키로 RS256토큰을 발급한다.
 */
public class TestTokenFactory {
    public static final String ISSUER = "erp-auth";
    public static final String AUDIENCE = "erp-api";

    private final JwtEncoder encoder;

    private TestTokenFactory(RSAPublicKey publicKey, RSAPrivateKey privateKey) {
        RSAKey rsaKey = new RSAKey.Builder(publicKey).privateKey(privateKey).build();
        this.encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(rsaKey)));
    }

    /** src/test/resources/keys 의 테스트 키쌍으로 서명 */
    public static TestTokenFactory fromTestKeys() throws IOException {
        try (InputStream pub = new ClassPathResource("keys/test-public.pem").getInputStream();
             InputStream pri = new ClassPathResource("keys/test-private.pem").getInputStream()) {
            RSAPublicKey publicKey = RsaKeyConverters.x509().convert(pub);
            RSAPrivateKey privateKey = RsaKeyConverters.pkcs8().convert(pri);
            return new TestTokenFactory(publicKey, privateKey);
        }
    }

    /** 서비스가 모르는 다른 키쌍으로 서명 (위조 토큰 시나리오) */
    public static TestTokenFactory fromRandomKeys() throws NoSuchAlgorithmException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair keyPair = generator.generateKeyPair();
        return new TestTokenFactory((RSAPublicKey) keyPair.getPublic(), (RSAPrivateKey) keyPair.getPrivate());
    }

    public String validToken(String role) {
        return token(role, ISSUER, AUDIENCE, Instant.now().plusSeconds(1800));
    }

    public String token(String role, String issuer, String audience, Instant expiresAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .subject("1")
                .issuer(issuer)
                .audience(List.of(audience))
                .issuedAt(expiresAt.minusSeconds(1800))
                .expiresAt(expiresAt)
                .claim("role", role)
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
