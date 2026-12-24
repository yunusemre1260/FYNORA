package com.fynora.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.fynora.institution.service.InstitutionAccessService;
import com.fynora.security.JwtService;
import com.fynora.user.dto.AuthResponse;
import com.fynora.user.dto.LoginRequest;
import com.fynora.user.dto.RegisterRequest;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * {@link AuthService} iş mantığı testleri (veritabanı bağlantısı olmadan, Mockito ile).
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    private static final String RAW_PASSWORD = "Password123";
    private static final String HASHED_PASSWORD = "$2a$10$hashedpasswordvalue";

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private JwtService jwtService;

    @Mock
    private InstitutionAccessService institutionAccessService;

    @Mock
    private ApplicationEventPublisher events;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(userRepository, passwordEncoder, jwtService, institutionAccessService, events);
    }

    // --- Kayıt ---

    @Test
    void register_savesUserWithDefaultUserRoleAndActiveStatus() {
        when(userRepository.existsByEmail("ali@example.com")).thenReturn(false);
        when(passwordEncoder.encode(RAW_PASSWORD)).thenReturn(HASHED_PASSWORD);
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            ReflectionTestUtils.setField(user, "id", 42L);
            return user;
        });
        when(jwtService.generateAccessToken(any(User.class))).thenReturn("jwt-token");
        when(jwtService.accessTokenValiditySeconds()).thenReturn(3600L);

        // E-posta büyük harf/girebilir boşluklarla gelse de normalize edilir.
        AuthResponse response = authService.register(
                new RegisterRequest(" Ali Veli ", "  Ali@Example.COM ", RAW_PASSWORD));
        verify(events).publishEvent(new UserRegisteredEvent(42L));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());
        User saved = captor.getValue();

        assertThat(saved.getEmail()).isEqualTo("ali@example.com");
        assertThat(saved.getFullName()).isEqualTo("Ali Veli");
        assertThat(saved.getPasswordHash()).isEqualTo(HASHED_PASSWORD);
        // Yeni kullanıcı daima USER rolü ile başlar; kendini yönetici yapamaz.
        assertThat(saved.getGlobalRole()).isEqualTo(User.GlobalRole.USER);
        assertThat(saved.getStatus()).isEqualTo(User.UserStatus.ACTIVE);

        assertThat(response.id()).isEqualTo(42L);
        assertThat(response.role()).isEqualTo("USER");
        assertThat(response.accessToken()).isEqualTo("jwt-token");
        assertThat(response.expiresInSeconds()).isEqualTo(3600L);
    }

    @Test
    void register_duplicateEmail_isRejected() {
        when(userRepository.existsByEmail("ali@example.com")).thenReturn(true);

        assertThatThrownBy(() -> authService.register(
                new RegisterRequest("Ali Veli", "ali@example.com", RAW_PASSWORD)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.DUPLICATE_RESOURCE);

        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    void register_emailUniqueConstraintRace_isRejectedAsDuplicate() {
        // existsByEmail false dönerken başka bir isteğin aynı e-postayı kaydettiği yarış durumu.
        when(userRepository.existsByEmail("ali@example.com")).thenReturn(false);
        when(passwordEncoder.encode(RAW_PASSWORD)).thenReturn(HASHED_PASSWORD);
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("uk_users_email"));

        assertThatThrownBy(() -> authService.register(
                new RegisterRequest("Ali Veli", "ali@example.com", RAW_PASSWORD)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.DUPLICATE_RESOURCE);
    }

    // --- Giriş ---

    @Test
    void login_withValidCredentials_returnsToken() {
        User user = activeUser(7L, HASHED_PASSWORD);
        when(userRepository.findByEmail("ali@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches(RAW_PASSWORD, HASHED_PASSWORD)).thenReturn(true);
        when(jwtService.generateAccessToken(user)).thenReturn("jwt-token");
        when(jwtService.accessTokenValiditySeconds()).thenReturn(3600L);

        AuthResponse response = authService.login(new LoginRequest("ali@example.com", RAW_PASSWORD));

        assertThat(response.id()).isEqualTo(7L);
        assertThat(response.email()).isEqualTo("ali@example.com");
        assertThat(response.role()).isEqualTo("USER");
        assertThat(response.accessToken()).isEqualTo("jwt-token");
    }

    @Test
    void login_withWrongPassword_returnsGenericUnauthorizedError() {
        User user = activeUser(7L, HASHED_PASSWORD);
        when(userRepository.findByEmail("ali@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("WrongPass1", HASHED_PASSWORD)).thenReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginRequest("ali@example.com", "WrongPass1")))
                .isInstanceOf(ApiException.class)
                .hasMessage(AuthService.BAD_CREDENTIALS_MESSAGE)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.UNAUTHORIZED);
    }

    @Test
    void login_withUnknownEmail_returnsSameGenericError() {
        when(userRepository.findByEmail("yok@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest("yok@example.com", RAW_PASSWORD)))
                .isInstanceOf(ApiException.class)
                .hasMessage(AuthService.BAD_CREDENTIALS_MESSAGE)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.UNAUTHORIZED);
    }

    @Test
    void login_withSuspendedAccount_returnsSameGenericError() {
        // Askıya alınmış hesap da aynı genel hata ile reddedilir; hesap durumu ele verilmez.
        User suspended = activeUser(7L, HASHED_PASSWORD);
        suspended.setStatus(User.UserStatus.SUSPENDED);
        when(userRepository.findByEmail("ali@example.com")).thenReturn(Optional.of(suspended));
        when(passwordEncoder.matches(anyString(), anyString())).thenReturn(true);

        assertThatThrownBy(() -> authService.login(new LoginRequest("ali@example.com", RAW_PASSWORD)))
                .isInstanceOf(ApiException.class)
                .hasMessage(AuthService.BAD_CREDENTIALS_MESSAGE);
    }

    private static User activeUser(long id, String passwordHash) {
        User user = new User();
        user.setEmail("ali@example.com");
        user.setFullName("Ali Veli");
        user.setPasswordHash(passwordHash);
        user.setGlobalRole(User.GlobalRole.USER);
        user.setStatus(User.UserStatus.ACTIVE);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
