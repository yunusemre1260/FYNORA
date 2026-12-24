package com.fynora.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.lenient;

import com.fynora.common.exception.ApiException;
import com.fynora.security.JwtProperties;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class EmailVerificationServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-25T10:00:00Z");

    @Mock
    private UserRepository userRepository;

    private User ali;
    private User veli;

    @BeforeEach
    void setUp() {
        ali = user(1L, "ali@example.com");
        veli = user(2L, "veli@example.com");
        lenient().when(userRepository.findById(1L)).thenReturn(Optional.of(ali));
        lenient().when(userRepository.findById(2L)).thenReturn(Optional.of(veli));
    }

    @Test
    void validToken_verifiesOnlyItsOwner() {
        at(NOW).verify(at(NOW).createToken(ali));
        assertThat(ali.isEmailVerified()).isTrue();
        assertThat(veli.isEmailVerified()).isFalse();
    }

    @Test
    void tamperedTokens_areRejected() {
        String[] parts = at(NOW).createToken(ali).split("\\.");
        assertRejected(at(NOW), "2." + parts[1] + "." + parts[2]);
        assertRejected(at(NOW), "1." + (Long.parseLong(parts[1]) + 60) + "." + parts[2]);
        assertRejected(at(NOW), "1." + parts[1] + ".sahte");
        assertRejected(at(NOW), "bozuk");
        assertRejected(at(NOW), "a.b.c");
        assertThat(ali.isEmailVerified()).isFalse();
        assertThat(veli.isEmailVerified()).isFalse();
    }

    @Test
    void expiredToken_orOtherServerKey_isRejected() {
        String token = at(NOW).createToken(ali);
        assertRejected(at(NOW.plus(Duration.ofHours(25))), token);
        assertRejected(service(NOW, "baska-sunucu-anahtari-0123456789-0123456789"), token);
    }

    private void assertRejected(EmailVerificationService service, String token) {
        assertThatThrownBy(() -> service.verify(token)).isInstanceOf(ApiException.class)
                .hasMessage(EmailVerificationService.INVALID_LINK);
    }

    private EmailVerificationService at(Instant instant) {
        return service(instant, "test-jwt-secret-key-for-fynora-tests-0123456789");
    }

    private EmailVerificationService service(Instant instant, String secret) {
        return new EmailVerificationService(userRepository, new JwtProperties(secret, Duration.ofMinutes(60)),
                Clock.fixed(instant, ZoneOffset.UTC));
    }

    private static User user(Long id, String email) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", id);
        user.setEmail(email);
        user.setFullName(email);
        user.setStatus(User.UserStatus.ACTIVE);
        return user;
    }
}
