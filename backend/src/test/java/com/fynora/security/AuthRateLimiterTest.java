package com.fynora.security;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class AuthRateLimiterTest {

    private final MutableClock clock = new MutableClock();
    private final AuthRateLimiter limiter = new AuthRateLimiter(clock);

    @Test
    void blocksAfterLimit_andAllowsAgainAfterWindow() {
        attempt("ali@example.com", "1.1.1.1", AuthRateLimiter.MAX_PER_ACCOUNT_AND_IP);

        // Büyük harf ve boşluk sınırı aşmak için kullanılamaz.
        assertBlocked(" ALI@example.com ", "1.1.1.1");

        clock.advance(AuthRateLimiter.LOGIN_WINDOW);
        assertThatCode(() -> limiter.checkLogin("ali@example.com", "1.1.1.1")).doesNotThrowAnyException();
    }

    @Test
    void passwordResetMails_areLimitedPerAccount() {
        for (int i = 0; i < AuthRateLimiter.MAX_RESETS_PER_ACCOUNT; i++) {
            limiter.checkPasswordReset("ali@example.com", "1.1.1." + i);
        }
        assertThatThrownBy(() -> limiter.checkPasswordReset("ALI@example.com", "2.2.2.2"))
                .isInstanceOf(ApiException.class);
        assertThatCode(() -> limiter.checkPasswordReset("veli@example.com", "2.2.2.2")).doesNotThrowAnyException();
    }

    @Test
    void attackerFromAnotherAddress_doesNotLockOutOwner() {
        attempt("ali@example.com", "6.6.6.6", AuthRateLimiter.MAX_PER_ACCOUNT_AND_IP);
        assertBlocked("ali@example.com", "6.6.6.6");

        assertThatCode(() -> limiter.checkLogin("ali@example.com", "1.1.1.1")).doesNotThrowAnyException();
    }

    @Test
    void successfulLogin_resetsAccountCounters() {
        attempt("ali@example.com", "1.1.1.1", AuthRateLimiter.MAX_PER_ACCOUNT_AND_IP);
        limiter.loginSucceeded("ali@example.com", "1.1.1.1");

        assertThatCode(() -> limiter.checkLogin("ali@example.com", "1.1.1.1")).doesNotThrowAnyException();
    }

    @Test
    void manyAccountsFromOneAddress_areLimited() {
        for (int i = 0; i < AuthRateLimiter.MAX_PER_IP; i++) {
            limiter.checkLogin("kisi" + i + "@example.com", "1.1.1.1");
        }
        assertBlocked("baska@example.com", "1.1.1.1");
    }

    @Test
    void registrations_areLimitedPerAddress() {
        for (int i = 0; i < AuthRateLimiter.MAX_REGISTRATIONS_PER_IP; i++) {
            limiter.checkRegistration("1.1.1.1");
        }
        assertThatThrownBy(() -> limiter.checkRegistration("1.1.1.1")).isInstanceOf(ApiException.class);
        assertThatCode(() -> limiter.checkRegistration("2.2.2.2")).doesNotThrowAnyException();
    }

    private void attempt(String email, String ip, int times) {
        for (int i = 0; i < times; i++) {
            limiter.checkLogin(email, ip);
        }
    }

    private void assertBlocked(String email, String ip) {
        assertThatThrownBy(() -> limiter.checkLogin(email, ip))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.TOO_MANY_REQUESTS);
    }

    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-01-01T00:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
