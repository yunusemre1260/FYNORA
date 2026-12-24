package com.fynora.notification.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fynora.mail.EmailSender;
import com.fynora.mail.MailQuota;
import com.fynora.mail.SiteLinks;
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
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class NotificationMailerTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private EmailSender emailSender;
    @Mock
    private Clock clock;

    private NotificationMailer mailer;
    private User user;
    private Instant now = Instant.parse("2026-12-24T10:00:00Z");

    @BeforeEach
    void setUp() {
        mailer = new NotificationMailer(userRepository, emailSender, new SiteLinks("https://site.example", ""),
                new MailQuota(clock), Runnable::run, clock);
        user = new User();
        user.setEmail("ali@example.com");
        user.setFullName("Ali");
        user.setStatus(User.UserStatus.ACTIVE);
        user.markEmailVerified();
        lenient().when(clock.instant()).thenAnswer(call -> now);
        lenient().when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        lenient().when(emailSender.isConfigured()).thenReturn(true);
        lenient().when(userRepository.findById(anyLong())).thenReturn(Optional.of(user));
    }

    @Test
    void sendsLinkAndTellsHowToTurnOff() {
        mailer.onNotification(event(false));

        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(emailSender).send(eq("ali@example.com"), eq("Ali"), eq("FYNORA: Başlık"), text.capture(), any());
        assertThat(text.getValue()).contains("https://site.example/panel/taleplerim/3")
                .contains(NotificationMailer.FOOTER);
    }

    @Test
    void respectsPreferenceStatusAndMissingSettings() {
        user.setEmailNotificationsEnabled(false);
        mailer.onNotification(event(false));
        user.setEmailNotificationsEnabled(true);
        user.setStatus(User.UserStatus.SUSPENDED);
        mailer.onNotification(event(false));
        user.setStatus(User.UserStatus.ACTIVE);
        when(emailSender.isConfigured()).thenReturn(false);
        mailer.onNotification(event(false));

        verifySent(0);
    }

    @Test
    void unverifiedAddress_getsNoMail() {
        User stranger = new User();
        stranger.setEmail("baskasi@example.com");
        stranger.setFullName("Başkası");
        stranger.setStatus(User.UserStatus.ACTIVE);
        when(userRepository.findById(anyLong())).thenReturn(Optional.of(stranger));

        mailer.onNotification(event(false));

        verifySent(0);
    }

    @Test
    void matchMails_areSentOncePerHour_butDecisionsAreNot() {
        mailer.onNotification(event(true));
        mailer.onNotification(event(true));
        verifySent(1);
        mailer.onNotification(event(false));
        verifySent(2);
        now = now.plus(Duration.ofHours(1));
        mailer.onNotification(event(true));
        verifySent(3);
    }

    @Test
    void dailyLimit_leavesRoomForPasswordResets_andResetsNextDay() {
        for (int i = 0; i < MailQuota.Kind.NOTIFICATION.perDay() + 5; i++) {
            mailer.onNotification(event(false));
        }
        verifySent(MailQuota.Kind.NOTIFICATION.perDay());
        now = now.plus(Duration.ofDays(1));
        mailer.onNotification(event(false));
        verifySent(MailQuota.Kind.NOTIFICATION.perDay() + 1);
    }

    @Test
    void mailFailure_doesNotReachTheCaller() {
        doThrow(new IllegalStateException("Brevo HTTP 500")).when(emailSender).send(any(), any(), any(), any(), any());
        assertThatCode(() -> mailer.onNotification(event(false))).doesNotThrowAnyException();
    }

    private void verifySent(int count) {
        verify(emailSender, count == 0 ? never() : times(count)).send(any(), any(), any(), any(), any());
    }

    private static NotificationMailEvent event(boolean throttled) {
        return new NotificationMailEvent(5L, "Başlık", "İçerik", "/panel/taleplerim/3", throttled);
    }
}
