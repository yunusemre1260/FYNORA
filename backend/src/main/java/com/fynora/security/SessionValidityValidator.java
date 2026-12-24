package com.fynora.security;

import com.fynora.user.repository.UserRepository;
import java.time.Instant;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/** Şifre değişmeden önce verilmiş token'ları reddeder; böylece ele geçirilmiş bir oturum açık kalmaz. */
class SessionValidityValidator implements OAuth2TokenValidator<Jwt> {

    private static final OAuth2Error ENDED = new OAuth2Error("invalid_token", "Oturum sonlandırıldı.", null);

    private final ObjectProvider<UserRepository> userRepository;

    SessionValidityValidator(ObjectProvider<UserRepository> userRepository) {
        this.userRepository = userRepository;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        UserRepository repository = userRepository.getIfAvailable();
        if (repository == null) {
            return OAuth2TokenValidatorResult.success();
        }
        Long userId;
        try {
            userId = Long.valueOf(jwt.getSubject());
        } catch (NumberFormatException e) {
            return OAuth2TokenValidatorResult.failure(ENDED);
        }
        Instant validFrom = repository.findSessionsValidFrom(userId).orElse(null);
        boolean ended = validFrom != null && (jwt.getIssuedAt() == null || jwt.getIssuedAt().isBefore(validFrom));
        return ended ? OAuth2TokenValidatorResult.failure(ENDED) : OAuth2TokenValidatorResult.success();
    }
}
