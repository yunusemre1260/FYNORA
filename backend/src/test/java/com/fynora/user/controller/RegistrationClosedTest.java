package com.fynora.user.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import com.fynora.common.exception.ApiException;
import com.fynora.security.AuthRateLimiter;
import com.fynora.user.dto.RegisterRequest;
import com.fynora.user.service.AuthService;
import com.fynora.user.service.EmailVerificationService;
import com.fynora.user.service.PasswordResetService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.web.MockHttpServletRequest;

/** Deneme aşamasında sayfa atlanıp doğrudan sunucuya istek atılsa da hesap açılamaz. */
class RegistrationClosedTest {

    @Test
    void register_isRefused_andCreatesNothing() {
        AuthService authService = mock(AuthService.class);
        AuthController controller = new AuthController(authService, mock(PasswordResetService.class),
                mock(EmailVerificationService.class), mock(AuthRateLimiter.class), "", false);
        assertThatThrownBy(() -> controller.register(new RegisterRequest("Ali", "a@example.com", "Sifre12345"),
                new MockHttpServletRequest())).isInstanceOf(ApiException.class).hasMessageContaining("yeni kayıt");
        verifyNoInteractions(authService);
    }

    @Test
    void production_isClosedByDefault() throws Exception {
        Object value = new YamlPropertySourceLoader().load("prod", new ClassPathResource("application-prod.yaml"))
                .get(0).getProperty("fynora.registration-open");
        assertThat(value).hasToString("${FYNORA_REGISTRATION_OPEN:false}");
    }
}
