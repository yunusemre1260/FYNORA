package com.fynora.user.controller;

import com.fynora.common.dto.ApiResponse;
import com.fynora.common.exception.ApiException;
import com.fynora.security.AuthRateLimiter;
import com.fynora.user.dto.AuthResponse;
import com.fynora.user.dto.EmailVerificationRequest;
import com.fynora.user.dto.LoginRequest;
import com.fynora.user.dto.PasswordResetConfirmRequest;
import com.fynora.user.dto.PasswordResetRequest;
import com.fynora.user.dto.RegisterRequest;
import com.fynora.user.service.AuthService;
import com.fynora.user.service.EmailVerificationService;
import com.fynora.user.service.PasswordResetService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Kayıt ve giriş endpoint'leri ({@code /api/auth/**}, herkese açık).
 * İş mantığı {@link AuthService} içindedir; controller yalnızca HTTP katmanını taşır.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final PasswordResetService passwordResetService;
    private final EmailVerificationService emailVerificationService;
    private final AuthRateLimiter rateLimiter;
    private final String clientIpHeader;
    private final boolean registrationOpen;

    /**
     * @param clientIpHeader güvenilir vekil sunucunun gerçek istemci IP'sini yazdığı başlık. Yalnızca böyle bir
     *                       sunucunun arkasında tanımlanmalıdır; boşsa bağlantının kendi adresi kullanılır.
     * @param registrationOpen yeni hesap açılabilir mi; {@code false} iken mevcut hesaplar çalışmaya devam eder.
     */
    public AuthController(AuthService authService, PasswordResetService passwordResetService,
                          EmailVerificationService emailVerificationService, AuthRateLimiter rateLimiter,
                          @Value("${fynora.security.client-ip-header:}") String clientIpHeader,
                          @Value("${fynora.registration-open:true}") boolean registrationOpen) {
        this.authService = authService;
        this.passwordResetService = passwordResetService;
        this.emailVerificationService = emailVerificationService;
        this.rateLimiter = rateLimiter;
        this.clientIpHeader = clientIpHeader;
        this.registrationOpen = registrationOpen;
    }

    @PostMapping("/register")
    public ResponseEntity<ApiResponse<AuthResponse>> register(@Valid @RequestBody RegisterRequest request,
                                                              HttpServletRequest httpRequest) {
        if (!registrationOpen) {
            throw ApiException.forbidden("FYNORA şu an deneme aşamasında; yeni kayıt alınmıyor.");
        }
        rateLimiter.checkRegistration(clientIp(httpRequest));
        AuthResponse response = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Kayıt başarıyla tamamlandı.", response));
    }

    @PostMapping("/login")
    public ApiResponse<AuthResponse> login(@Valid @RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        String ip = clientIp(httpRequest);
        rateLimiter.checkLogin(request.email(), ip);
        AuthResponse response = authService.login(request);
        rateLimiter.loginSucceeded(request.email(), ip);
        return ApiResponse.ok("Giriş başarılı.", response);
    }

    /** Yanıt, hesabın var olup olmadığını belli etmez. */
    @PostMapping("/password-reset")
    public ApiResponse<Void> requestPasswordReset(@Valid @RequestBody PasswordResetRequest request,
                                                  HttpServletRequest httpRequest) {
        rateLimiter.checkPasswordReset(request.email(), clientIp(httpRequest));
        passwordResetService.requestReset(request.email());
        return ApiResponse.ok("Bu adresle bir hesap varsa yenileme bağlantısı gönderildi.", null);
    }

    @PostMapping("/password-reset/confirm")
    public ApiResponse<Void> confirmPasswordReset(@Valid @RequestBody PasswordResetConfirmRequest request,
                                                  HttpServletRequest httpRequest) {
        rateLimiter.checkPasswordResetConfirm(clientIp(httpRequest));
        passwordResetService.confirmReset(request);
        return ApiResponse.ok("Şifreniz yenilendi.", null);
    }

    @PostMapping("/verify-email")
    public ApiResponse<Void> verifyEmail(@Valid @RequestBody EmailVerificationRequest request,
                                         HttpServletRequest httpRequest) {
        rateLimiter.checkEmailVerification(clientIp(httpRequest));
        emailVerificationService.verify(request.token());
        return ApiResponse.ok("E-posta adresiniz doğrulandı.", null);
    }

    private String clientIp(HttpServletRequest request) {
        if (!clientIpHeader.isBlank()) {
            String forwarded = request.getHeader(clientIpHeader);
            if (forwarded != null && !forwarded.isBlank()) {
                return forwarded.trim();
            }
        }
        return request.getRemoteAddr();
    }
}
