package com.fynora.user.service;

import com.fynora.common.exception.ApiException;
import com.fynora.security.JwtProperties;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.Mac;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * E-posta sahipliğini doğrular. Kod sunucu anahtarıyla imzalıdır ({@code kullanıcı.son geçerlilik.imza});
 * veritabanında saklanmaz, değiştirilemez, 24 saat geçerlidir ve yalnızca adresi doğrulamaya yarar.
 * İmzalanan metin sabit bir önek taşıdığı için kod oturum token'ı yerine kullanılamaz.
 */
@Service
public class EmailVerificationService {

    static final Duration VALIDITY = Duration.ofHours(24);
    static final String INVALID_LINK = "Bu bağlantı geçersiz veya süresi dolmuş. Profil sayfasından yenisini isteyin.";

    private final UserRepository userRepository;
    private final JwtProperties properties;
    private final Clock clock;

    @Autowired
    public EmailVerificationService(UserRepository userRepository, JwtProperties properties) {
        this(userRepository, properties, Clock.systemUTC());
    }

    EmailVerificationService(UserRepository userRepository, JwtProperties properties, Clock clock) {
        this.userRepository = userRepository;
        this.properties = properties;
        this.clock = clock;
    }

    String createToken(User user) {
        long expiresAt = clock.instant().plus(VALIDITY).getEpochSecond();
        return user.getId() + "." + expiresAt + "." + sign(user, expiresAt);
    }

    @Transactional
    public void verify(String token) {
        String[] parts = token.split("\\.", -1);
        if (parts.length != 3) {
            throw invalid();
        }
        long userId;
        long expiresAt;
        try {
            userId = Long.parseLong(parts[0]);
            expiresAt = Long.parseLong(parts[1]);
        } catch (NumberFormatException e) {
            throw invalid();
        }
        User user = userRepository.findById(userId)
                .filter(found -> found.getStatus() == User.UserStatus.ACTIVE)
                .orElseThrow(EmailVerificationService::invalid);
        boolean signatureOk = MessageDigest.isEqual(sign(user, expiresAt).getBytes(StandardCharsets.UTF_8),
                parts[2].getBytes(StandardCharsets.UTF_8));
        if (!signatureOk || clock.instant().isAfter(Instant.ofEpochSecond(expiresAt))) {
            throw invalid();
        }
        user.markEmailVerified();
        userRepository.save(user);
    }

    private String sign(User user, long expiresAt) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(properties.secretKey());
            byte[] signature = mac.doFinal(("email-verify:" + user.getId() + ":" + expiresAt + ":" + user.getEmail())
                    .getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(signature);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ApiException invalid() {
        return ApiException.badRequest(INVALID_LINK);
    }
}
