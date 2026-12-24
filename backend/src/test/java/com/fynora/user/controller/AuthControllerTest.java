package com.fynora.user.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.fynora.security.AuthRateLimiter;
import com.fynora.security.SecurityConfig;
import com.fynora.user.dto.AuthResponse;
import com.fynora.user.dto.LoginRequest;
import com.fynora.user.dto.RegisterRequest;
import com.fynora.user.service.AuthService;
import com.fynora.user.service.EmailVerificationService;
import com.fynora.user.service.PasswordResetService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * /api/auth/register ve /api/auth/login endpoint'lerinin HTTP katmanı testleri:
 * doğrulama hataları, güvenlik zinciri ve yanıt şekli. İş mantığı
 * {@code AuthServiceTest} kapsamındadır; burada servis mock'lanır.
 */
@WebMvcTest(AuthController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789")
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private PasswordResetService passwordResetService;

    @MockitoBean
    private EmailVerificationService emailVerificationService;

    @MockitoBean
    private AuthRateLimiter rateLimiter;

    @Test
    void verifyEmail_isPublic() throws Exception {
        mockMvc.perform(post("/api/auth/verify-email").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"1.2.imza\"}"))
                .andExpect(status().isOk());
        verify(emailVerificationService).verify("1.2.imza");
    }

    @Test
    void passwordReset_isPublic_andGivesNeutralAnswer() throws Exception {
        mockMvc.perform(post("/api/auth/password-reset").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"ali@example.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Bu adresle bir hesap varsa yenileme bağlantısı gönderildi."));
        verify(passwordResetService).requestReset("ali@example.com");
    }

    @Test
    void passwordResetConfirm_shortPassword_returns400() throws Exception {
        mockMvc.perform(post("/api/auth/password-reset/confirm").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"kod\",\"newPassword\":\"kisa\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.newPassword").exists());
        verify(passwordResetService, never()).confirmReset(any());
    }

    @Test
    void login_overLimit_returns429WithoutCheckingPassword() throws Exception {
        doThrow(new ApiException(ErrorCode.TOO_MANY_REQUESTS, "Çok fazla deneme yapıldı."))
                .when(rateLimiter).checkLogin(any(), any());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"ali@example.com","password":"Password123"}
                                """))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));
        verify(authService, never()).login(any(LoginRequest.class));
    }

    @Test
    void register_validRequest_returns201WithUserAndToken() throws Exception {
        when(authService.register(any(RegisterRequest.class))).thenReturn(
                new AuthResponse(1L, "Ali Veli", "ali@example.com", "USER", false, "jwt-token", "Bearer", 3600L));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Ali Veli","email":"ali@example.com","password":"Password123"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(1))
                .andExpect(jsonPath("$.data.fullName").value("Ali Veli"))
                .andExpect(jsonPath("$.data.email").value("ali@example.com"))
                .andExpect(jsonPath("$.data.role").value("USER"))
                .andExpect(jsonPath("$.data.accessToken").value("jwt-token"))
                .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.data.expiresInSeconds").value(3600))
                // Şifre ve özeti hiçbir yanıt alanında bulunmamalı.
                .andExpect(jsonPath("$.data.password").doesNotExist())
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist());
    }

    @Test
    void register_roleFieldsInPayload_areIgnored() throws Exception {
        // İstek gövdesine sızdırılan rol alanları yok sayılır; rol yalnızca serviste atanır.
        when(authService.register(any(RegisterRequest.class))).thenReturn(
                new AuthResponse(1L, "Ali Veli", "ali@example.com", "USER", false, "jwt-token", "Bearer", 3600L));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Ali Veli","email":"ali@example.com","password":"Password123",
                                 "globalRole":"SUPER_ADMIN","role":"SUPER_ADMIN"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.role").value("USER"));
    }

    @Test
    void register_duplicateEmail_returns409() throws Exception {
        when(authService.register(any(RegisterRequest.class))).thenThrow(
                ApiException.duplicate("Bu e-posta adresi ile kayıtlı bir kullanıcı zaten mevcut."));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Ali Veli","email":"ali@example.com","password":"Password123"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("DUPLICATE_RESOURCE"));
    }

    @Test
    void register_invalidEmail_returns400WithFieldError() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Ali Veli","email":"gecersiz-eposta","password":"Password123"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.email").exists());
    }

    @Test
    void register_blankFields_return400WithAllFieldErrors() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"","email":"","password":""}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.fullName").exists())
                .andExpect(jsonPath("$.fieldErrors.email").exists())
                .andExpect(jsonPath("$.fieldErrors.password").exists());
    }

    @Test
    void register_shortPassword_returns400() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Ali Veli","email":"ali@example.com","password":"kisa"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.password").exists());
    }

    @Test
    void login_validCredentials_returns200WithToken() throws Exception {
        when(authService.login(any(LoginRequest.class))).thenReturn(
                new AuthResponse(1L, "Ali Veli", "ali@example.com", "USER", false, "jwt-token", "Bearer", 3600L));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"ali@example.com","password":"Password123"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(1))
                .andExpect(jsonPath("$.data.role").value("USER"))
                .andExpect(jsonPath("$.data.accessToken").value("jwt-token"))
                .andExpect(jsonPath("$.data.expiresInSeconds").value(3600));
    }

    @Test
    void login_wrongPassword_returns401WithGenericMessage() throws Exception {
        when(authService.login(any(LoginRequest.class))).thenThrow(
                new ApiException(ErrorCode.UNAUTHORIZED, "E-posta veya şifre hatalı."));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"ali@example.com","password":"WrongPass1"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
                .andExpect(jsonPath("$.message").value("E-posta veya şifre hatalı."));
    }

    @Test
    void login_invalidEmailFormat_returns400() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"gecersiz-eposta","password":"Password123"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.email").exists());
    }
}
