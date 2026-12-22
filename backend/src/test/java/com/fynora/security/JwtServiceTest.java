package com.fynora.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.fail;

import com.fynora.user.entity.User;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * {@link JwtService} ile üretilen token'ların içerik ve doğrulama testleri
 * (veritabanı bağlantısı olmadan).
 */
class JwtServiceTest {

    private static final String SECRET = "test-jwt-secret-key-for-fynora-tests-0123456789";

    private final JwtService jwtService = new JwtService(new JwtProperties(SECRET, Duration.ofMinutes(60)));

    private final JwtDecoder decoder = decoderWithIssuerValidation(secretKey());

    /** Üretimdeki {@code SecurityConfig.jwtDecoder} ile aynı yapılandırma (HS256 + issuer kontrolü). */
    private static JwtDecoder decoderWithIssuerValidation(javax.crypto.SecretKey key) {
        NimbusJwtDecoder nimbus = NimbusJwtDecoder.withSecretKey(key)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();
        nimbus.setJwtValidator(JwtValidators.createDefaultWithIssuer(JwtService.ISSUER));
        return nimbus;
    }

    @Test
    void generatedToken_containsUserIdEmailAndRole_andPassesValidation() {
        String token = jwtService.generateAccessToken(user(42L, User.GlobalRole.USER));

        Jwt jwt = decoder.decode(token);

        assertThat(jwt.getSubject()).isEqualTo("42");
        assertThat(jwt.getClaimAsString("email")).isEqualTo("ali@example.com");
        assertThat(jwt.getClaimAsString("role")).isEqualTo("USER");
        assertThat(jwt.getExpiresAt()).isAfter(Instant.now());
    }

    @Test
    void tokenExpiration_isConfigurable() {
        JwtProperties fifteenMinutes = new JwtProperties(SECRET, Duration.ofMinutes(15));
        JwtService shortLived = new JwtService(fifteenMinutes);

        String token = shortLived.generateAccessToken(user(42L, User.GlobalRole.USER));

        Jwt jwt = decoder.decode(token);
        assertThat(shortLived.accessTokenValiditySeconds()).isEqualTo(900L);
        assertThat(jwt.getExpiresAt()).isAfter(Instant.now().plus(Duration.ofMinutes(14)));
        assertThat(jwt.getExpiresAt()).isBefore(Instant.now().plus(Duration.ofMinutes(16)));
    }

    @Test
    void expiredToken_failsDecoderValidation() throws Exception {
        Instant now = Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer("fynora")
                .subject("42")
                .claim("email", "ali@example.com")
                .claim("role", "USER")
                .issueTime(Date.from(now.minus(10, ChronoUnit.MINUTES)))
                .expirationTime(Date.from(now.minus(5, ChronoUnit.MINUTES)))
                .build();
        SignedJWT expired = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).build(), claims);
        try {
            expired.sign(new MACSigner(secretKey()));
        } catch (JOSEException e) {
            fail("Beklenmeyen imzalama hatası", e);
        }

        assertThatThrownBy(() -> decoder.decode(expired.serialize()))
                .isInstanceOf(JwtValidationException.class);
    }

    @Test
    void tokenWithWrongIssuer_failsDecoderValidation() throws Exception {
        Instant now = Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer("baska-sistem")
                .subject("42")
                .claim("email", "ali@example.com")
                .claim("role", "USER")
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plus(10, ChronoUnit.MINUTES)))
                .build();
        SignedJWT wrongIssuer = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).build(), claims);
        wrongIssuer.sign(new MACSigner(secretKey()));

        assertThatThrownBy(() -> decoder.decode(wrongIssuer.serialize()))
                .isInstanceOf(JwtValidationException.class);
    }

    @Test
    void tokenWithMissingIssuer_failsDecoderValidation() throws Exception {
        Instant now = Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .subject("42")
                .claim("email", "ali@example.com")
                .claim("role", "USER")
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plus(10, ChronoUnit.MINUTES)))
                .build();
        SignedJWT noIssuer = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).build(), claims);
        noIssuer.sign(new MACSigner(secretKey()));

        assertThatThrownBy(() -> decoder.decode(noIssuer.serialize()))
                .isInstanceOf(JwtValidationException.class);
    }

    @Test
    void tokenSignedWithDifferentKey_failsValidation() {
        // Farklı bir anahtarla üretilen token, bu decoder tarafından reddedilmelidir.
        JwtProperties otherSecret = new JwtProperties(
                "another-jwt-secret-key-with-different-value-0123456789", Duration.ofMinutes(60));
        JwtService otherService = new JwtService(otherSecret);

        String foreignToken = otherService.generateAccessToken(user(42L, User.GlobalRole.USER));

        assertThatThrownBy(() -> decoder.decode(foreignToken))
                .isInstanceOf(Exception.class);
    }

    @Test
    void blankSecret_isRejectedAtStartup() {
        assertThatThrownBy(() -> new JwtProperties("", Duration.ofMinutes(60)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("JWT_SECRET");
    }

    @Test
    void shortSecret_isRejectedAtStartup() {
        assertThatThrownBy(() -> new JwtProperties("cok-kisa-anahtar", Duration.ofMinutes(60)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("32");
    }

    @Test
    void nonPositiveExpiration_isRejectedAtStartup() {
        assertThatThrownBy(() -> new JwtProperties(SECRET, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static javax.crypto.SecretKey secretKey() {
        return new JwtProperties(SECRET, Duration.ofMinutes(60)).secretKey();
    }

    private static User user(long id, User.GlobalRole role) {
        User user = new User();
        user.setEmail("ali@example.com");
        user.setFullName("Ali Veli");
        user.setGlobalRole(role);
        user.setStatus(User.UserStatus.ACTIVE);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
