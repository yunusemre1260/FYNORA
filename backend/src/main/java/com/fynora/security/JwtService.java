package com.fynora.security;

import com.fynora.user.entity.User;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.time.Instant;
import java.util.Date;
import org.springframework.stereotype.Service;

/**
 * HS256 ile imzalanmış JWT access token'ları üretir.
 *
 * <p>Token içeriği: {@code sub} = kullanıcı kimliği, {@code email} ve {@code role}
 * (global rol) talepleri, {@code iat}/{@code exp} zaman damgaları. Doğrulama ve
 * kimlik doğrulama tarafı Spring Security'nin resource server desteği
 * ({@link SecurityConfig} içindeki {@code JwtDecoder}) tarafından yapılır.</p>
 */
@Service
public class JwtService {

    /** Token'larda kullanılan beklenen {@code iss} değeri; decoder doğrulamasında da kullanılır. */
    public static final String ISSUER = "fynora";

    private final JwtProperties properties;
    private final MACSigner signer;

    public JwtService(JwtProperties properties) {
        this.properties = properties;
        try {
            this.signer = new MACSigner(properties.secretKey());
        } catch (JOSEException e) {
            throw new IllegalStateException("JWT imzalayıcı başlatılamadı.", e);
        }
    }

    /**
     * Verilen kullanıcı için imzalı bir access token üretir.
     */
    public String generateAccessToken(User user) {
        Instant now = Instant.now();
        Instant expiresAt = now.plus(properties.expiration());
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .subject(String.valueOf(user.getId()))
                .claim("email", user.getEmail())
                .claim("role", user.getGlobalRole().name())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(expiresAt))
                .build();
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.HS256).type(JOSEObjectType.JWT).build(),
                claims);
        try {
            jwt.sign(signer);
        } catch (JOSEException e) {
            throw new IllegalStateException("JWT imzalanamadı.", e);
        }
        return jwt.serialize();
    }

    /** Access token geçerlilik süresi (saniye). */
    public long accessTokenValiditySeconds() {
        return properties.expiration().toSeconds();
    }
}
