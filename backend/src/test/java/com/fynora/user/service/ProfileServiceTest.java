package com.fynora.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.fynora.security.AuthRateLimiter;
import com.fynora.security.CurrentUserService;
import com.fynora.user.dto.PasswordChangeRequest;
import com.fynora.user.dto.ProfileUpdateRequest;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
class ProfileServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private CurrentUserService currentUserService;

    @Mock
    private AccountMailer accountMailer;
    @Mock
    private ApplicationEventPublisher events;

    private ProfileService service;
    private User user;

    @BeforeEach
    void setUp() {
        service = new ProfileService(userRepository, passwordEncoder, currentUserService, new AuthRateLimiter(),
                accountMailer, events);
        user = new User();
        user.setEmail("ali@example.com");
        user.setFullName("Ali");
        user.setPasswordHash("eski-ozet");
        when(currentUserService.requireCurrentUser()).thenReturn(user);
    }

    @Test
    void updateProfile_trimsName() {
        when(userRepository.save(user)).thenReturn(user);
        assertThat(service.updateProfile(new ProfileUpdateRequest(" Ali Veli ")).fullName()).isEqualTo("Ali Veli");
    }

    @Test
    void emailNotifications_areOnByDefault_andCanBeTurnedOff() {
        when(userRepository.save(user)).thenReturn(user);
        assertThat(service.getProfile().emailNotifications()).isTrue();
        assertThat(service.setEmailNotifications(false).emailNotifications()).isFalse();
    }

    @Test
    void changePassword_withCorrectCurrentPassword_storesNewHash() {
        when(passwordEncoder.matches("EskiSifre1", "eski-ozet")).thenReturn(true);
        when(passwordEncoder.encode("YeniSifre1")).thenReturn("yeni-ozet");

        service.changePassword(new PasswordChangeRequest("EskiSifre1", "YeniSifre1"));

        assertThat(user.getPasswordHash()).isEqualTo("yeni-ozet");
        assertThat(user.getSessionsValidFrom()).isNotNull();
        verify(events).publishEvent(any(PasswordChangedEvent.class));
        verify(userRepository).save(user);
    }

    @Test
    void changePassword_withWrongCurrentPassword_isRejectedAndLimited() {
        when(passwordEncoder.matches("yanlis", "eski-ozet")).thenReturn(false);
        PasswordChangeRequest request = new PasswordChangeRequest("yanlis", "YeniSifre1");

        for (int i = 0; i < 10; i++) {
            assertCode(request, ErrorCode.VALIDATION_ERROR);
        }
        assertCode(request, ErrorCode.TOO_MANY_REQUESTS);
        assertThat(user.getPasswordHash()).isEqualTo("eski-ozet");
        verify(userRepository, never()).save(any());
    }

    @Test
    void changePassword_longerThanBcryptLimitInBytes_isRejected() {
        when(passwordEncoder.matches("EskiSifre1", "eski-ozet")).thenReturn(true);
        assertCode(new PasswordChangeRequest("EskiSifre1", "ş".repeat(40)), ErrorCode.VALIDATION_ERROR);
    }

    private void assertCode(PasswordChangeRequest request, ErrorCode code) {
        assertThatThrownBy(() -> service.changePassword(request))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(code);
    }
}
