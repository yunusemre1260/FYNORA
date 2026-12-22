package com.fynora.security;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * JWT yapılandırması ({@code fynora.security.jwt.*}).
 *
 * <ul>
 *   <li>{@code secret}: HS256 imzalama anahtarı. Kaynak kodda sabit tutulmaz;
 *       {@code JWT_SECRET} ortam değişkeninden okunur. Boş veya 32 bayttan kısa
 *       ise uygulama açıklayıcı bir hata ile başlangıçta durur (fail-fast).</li>
 *   <li>{@code expiration}: Access token geçerlilik süresi (varsayılan 60 dakika).</li>
 * </ul>
 */
@ConfigurationProperties(prefix = "fynora.security.jwt")
public record JwtProperties(String secret, @DefaultValue("60m") Duration expiration) {

    /** HS256 için gerekli minimum anahtar uzunluğu (bayt). */
    static final int MIN_SECRET_LENGTH_BYTES = 32;

    public JwtProperties {
        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException(
                    "JWT imzalama anahtarı tanımlı değil. JWT_SECRET ortam değişkenini en az "
                            + MIN_SECRET_LENGTH_BYTES + " baytlık (HS256) bir değerle tanımlayın.");
        }
        if (secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_LENGTH_BYTES) {
            throw new IllegalArgumentException(
                    "JWT imzalama anahtarı en az " + MIN_SECRET_LENGTH_BYTES
                            + " bayt olmalıdır (HS256 gereksinimi). JWT_SECRET değerini kontrol edin.");
        }
        if (expiration == null || expiration.isZero() || expiration.isNegative()) {
            throw new IllegalArgumentException("JWT geçerlilik süresi (fynora.security.jwt.expiration) pozitif olmalıdır.");
        }
    }

    /** Anahtarı HS256 imzalaması için {@link SecretKey} olarak döndürür. */
    public SecretKey secretKey() {
        return new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }
}
