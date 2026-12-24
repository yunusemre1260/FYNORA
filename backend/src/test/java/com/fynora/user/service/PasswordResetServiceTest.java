package com.fynora.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.fynora.mail.EmailSender;
import com.fynora.mail.SiteLinks;
import com.fynora.user.dto.PasswordResetConfirmRequest;
import com.fynora.user.entity.PasswordResetToken;
import com.fynora.user.entity.User;
import com.fynora.user.repository.PasswordResetTokenRepository;
import com.fynora.user.repository.UserRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

@ExtendWith(MockitoExtension.class)
class PasswordResetServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordResetTokenRepository tokenRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private EmailSender emailSender;
    @Mock
    private PlatformTransactionManager transactionManager;

    @Mock
    private ApplicationEventPublisher events;

    private PasswordResetService service;
    private User user;

    @BeforeEach
    void setUp() {
        service = new PasswordResetService(userRepository, tokenRepository, passwordEncoder, emailSender,
                transactionManager, new SiteLinks("https://site.example/", ""), events, Runnable::run);
        user = new User();
        ReflectionTestUtils.setField(user, "id", 5L);
        user.setEmail("ali@example.com");
        user.setFullName("Ali <b>");
        user.setPasswordHash("eski");
        user.setStatus(User.UserStatus.ACTIVE);
        lenient().when(emailSender.isConfigured()).thenReturn(true);
    }

    @Test
    void request_knownAccount_mailsLinkAndStoresOnlyHash() {
        when(userRepository.findByEmail("ali@example.com")).thenReturn(Optional.of(user));

        service.requestReset(" ALI@example.com ");

        ArgumentCaptor<PasswordResetToken> saved = ArgumentCaptor.forClass(PasswordResetToken.class);
        verify(tokenRepository).save(saved.capture());
        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(emailSender).send(eq("ali@example.com"), anyString(), anyString(), text.capture(), html.capture());
        String token = text.getValue().split("https://site.example/sifre-yenile#kod=")[1].split("\\s")[0];
        assertThat(token).hasSize(43);
        assertThat(saved.getValue().getTokenHash()).isEqualTo(PasswordResetService.hash(token)).isNotEqualTo(token);
        assertThat(saved.getValue().getExpiresAt())
                .isBetween(Instant.now().plusSeconds(100), Instant.now().plusSeconds(121));
        assertThat(html.getValue()).contains("Ali &lt;b&gt;").contains("#kod=" + token);
    }

    @Test
    void request_unknownOrSuspendedAccount_isSilent() {
        when(userRepository.findByEmail("yok@example.com")).thenReturn(Optional.empty());
        service.requestReset("yok@example.com");
        user.setStatus(User.UserStatus.SUSPENDED);
        when(userRepository.findByEmail("ali@example.com")).thenReturn(Optional.of(user));
        service.requestReset("ali@example.com");

        verify(emailSender, never()).send(any(), any(), any(), any(), any());
        verifyNoInteractions(tokenRepository);
    }

    @Test
    void request_mailFailure_isNotRevealedToCaller() {
        when(userRepository.findByEmail("ali@example.com")).thenReturn(Optional.of(user));
        doThrow(new IllegalStateException("Brevo HTTP 401")).when(emailSender).send(any(), any(), any(), any(), any());
        assertThatCode(() -> service.requestReset("ali@example.com")).doesNotThrowAnyException();
    }

    @Test
    void request_withoutMailSettings_isUnavailable() {
        when(emailSender.isConfigured()).thenReturn(false);
        assertThatThrownBy(() -> service.requestReset("ali@example.com"))
                .extracting(ex -> ((ApiException) ex).getErrorCode()).isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);
    }

    @Test
    void confirm_validToken_changesPasswordAndEndsSessions() {
        String hash = PasswordResetService.hash("kod");
        when(tokenRepository.findByTokenHash(hash))
                .thenReturn(Optional.of(new PasswordResetToken(5L, hash, Instant.now().plusSeconds(60))));
        when(tokenRepository.consume(eq(hash), any())).thenReturn(1);
        when(userRepository.findById(5L)).thenReturn(Optional.of(user));
        when(passwordEncoder.encode("YeniSifre1")).thenReturn("yeni");

        service.confirmReset(new PasswordResetConfirmRequest("kod", "YeniSifre1"));

        assertThat(user.getPasswordHash()).isEqualTo("yeni");
        assertThat(user.getSessionsValidFrom()).isNotNull();
        assertThat(user.isEmailVerified()).isTrue();
        verify(events).publishEvent(new PasswordChangedEvent(5L));
        verify(userRepository).save(user);
    }

    @Test
    void confirm_usedExpiredOrUnknownToken_isRejected() {
        String hash = PasswordResetService.hash("kod");
        when(tokenRepository.findByTokenHash(hash))
                .thenReturn(Optional.of(new PasswordResetToken(5L, hash, Instant.now().minusSeconds(1))));
        when(tokenRepository.consume(eq(hash), any())).thenReturn(0);
        assertRejected("kod");
        when(tokenRepository.findByTokenHash(PasswordResetService.hash("baska"))).thenReturn(Optional.empty());
        assertRejected("baska");
        verify(userRepository, never()).save(any());
    }

    private void assertRejected(String token) {
        assertThatThrownBy(() -> service.confirmReset(new PasswordResetConfirmRequest(token, "YeniSifre1")))
                .isInstanceOf(ApiException.class).hasMessage(PasswordResetService.INVALID_LINK);
    }
}
