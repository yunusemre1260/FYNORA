package com.fynora.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fynora.common.exception.ApiException;
import com.fynora.mail.EmailSender;
import com.fynora.mail.MailQuota;
import com.fynora.mail.SiteLinks;
import com.fynora.security.JwtProperties;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AccountMailerTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private EmailSender emailSender;

    private AccountMailer mailer;
    private EmailVerificationService verification;
    private User user;

    @BeforeEach
    void setUp() {
        verification = new EmailVerificationService(userRepository,
                new JwtProperties("test-jwt-secret-key-for-fynora-tests-0123456789", Duration.ofMinutes(60)));
        mailer = new AccountMailer(userRepository, verification, emailSender,
                new SiteLinks("https://site.example", ""), new MailQuota(), Runnable::run);
        user = new User();
        ReflectionTestUtils.setField(user, "id", 5L);
        user.setEmail("ali@example.com");
        user.setFullName("Ali");
        user.setStatus(User.UserStatus.ACTIVE);
        lenient().when(emailSender.isConfigured()).thenReturn(true);
        lenient().when(userRepository.findById(5L)).thenReturn(Optional.of(user));
    }

    @Test
    void registration_mailsWorkingVerificationLink() {
        mailer.onRegistered(new UserRegisteredEvent(5L));

        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(emailSender).send(eq("ali@example.com"), any(), any(), text.capture(), any());
        String token = text.getValue().split("https://site.example/e-posta-dogrula#kod=")[1].split("\\s")[0];
        verification.verify(token);
        assertThat(user.isEmailVerified()).isTrue();
    }

    @Test
    void passwordAlert_goesOnlyToVerifiedAddress() {
        mailer.onPasswordChanged(new PasswordChangedEvent(5L));
        verify(emailSender, never()).send(any(), any(), any(), any(), any());

        user.markEmailVerified();
        user.setEmailNotificationsEnabled(false);
        mailer.onPasswordChanged(new PasswordChangedEvent(5L));
        verify(emailSender).send(eq("ali@example.com"), any(), eq("FYNORA: Şifren değişti"), any(), any());
    }

    @Test
    void resend_isRefusedWhenVerifiedOrMailIsOff() {
        when(emailSender.isConfigured()).thenReturn(false);
        assertThatThrownBy(() -> mailer.requestVerification(user)).isInstanceOf(ApiException.class);
        user.markEmailVerified();
        assertThatThrownBy(() -> mailer.requestVerification(user)).isInstanceOf(ApiException.class);
    }
}
