package com.fynora.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fynora.common.exception.ApiException;
import com.fynora.security.JwtService;
import com.fynora.user.dto.LoginRequest;
import com.fynora.user.dto.PasswordResetConfirmRequest;
import com.fynora.user.entity.PasswordResetToken;
import com.fynora.user.entity.User;
import com.fynora.user.repository.PasswordResetTokenRepository;
import com.fynora.user.repository.UserRepository;
import com.fynora.user.service.AuthService;
import com.fynora.user.service.PasswordResetService;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

/** Kodun tek kullanımlık olması ve eski oturumların kapanması gerçek veritabanında doğrulanır. */
@SpringBootTest
@Transactional
@TestPropertySource(properties = {
        "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789",
        "fynora.storage.base-path=target/test-storage"
})
class PasswordResetIntegrationTest {

    @Autowired
    private PasswordResetService service;
    @Autowired
    private PasswordResetTokenRepository tokenRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private AuthService authService;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private JwtDecoder jwtDecoder;

    @Test
    void validToken_worksOnce_andNewPasswordLogsIn() throws Exception {
        User user = saveUser();
        saveToken(user, "kod-1", Instant.now().plusSeconds(60));

        service.confirmReset(new PasswordResetConfirmRequest("kod-1", "YeniSifre1"));
        userRepository.flush();

        String token = authService.login(new LoginRequest(user.getEmail(), "YeniSifre1")).accessToken();
        assertThat(jwtDecoder.decode(token).getSubject()).isEqualTo(String.valueOf(user.getId()));
        assertThatThrownBy(() -> authService.login(new LoginRequest(user.getEmail(), "EskiSifre1")))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.confirmReset(new PasswordResetConfirmRequest("kod-1", "Baska12345")))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void expiredToken_isRejected() throws Exception {
        User user = saveUser();
        saveToken(user, "kod-2", Instant.now().minusSeconds(1));
        assertThatThrownBy(() -> service.confirmReset(new PasswordResetConfirmRequest("kod-2", "YeniSifre1")))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void deleteForUser_keepsOtherUsersValidTokens() throws Exception {
        User first = saveUser();
        User second = saveUser();
        saveToken(first, "a", Instant.now().plusSeconds(60));
        saveToken(second, "b", Instant.now().plusSeconds(60));

        tokenRepository.deleteForUserAndExpired(first.getId(), Instant.now());

        assertThat(tokenRepository.findByTokenHash(sha256("a"))).isEmpty();
        assertThat(tokenRepository.findByTokenHash(sha256("b"))).isPresent();
    }

    @Test
    void tokenIssuedBeforePasswordChange_isRejected() {
        User user = saveUser();
        String token = jwtService.generateAccessToken(user);
        assertThat(jwtDecoder.decode(token)).isNotNull();

        ReflectionTestUtils.setField(user, "sessionsValidFrom", Instant.now().plusSeconds(5));
        userRepository.saveAndFlush(user);

        assertThatThrownBy(() -> jwtDecoder.decode(token)).isInstanceOf(JwtException.class);
    }

    private void saveToken(User user, String token, Instant expiresAt) throws Exception {
        tokenRepository.saveAndFlush(new PasswordResetToken(user.getId(), sha256(token), expiresAt));
    }

    private static String sha256(String value) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes("UTF-8")));
    }

    private User saveUser() {
        User user = new User();
        user.setEmail("reset-" + UUID.randomUUID() + "@example.com");
        user.setFullName("Reset Test");
        user.setPasswordHash(passwordEncoder.encode("EskiSifre1"));
        user.setGlobalRole(User.GlobalRole.USER);
        user.setStatus(User.UserStatus.ACTIVE);
        return userRepository.saveAndFlush(user);
    }
}
