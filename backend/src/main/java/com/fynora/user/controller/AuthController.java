package com.fynora.user.controller;

import com.fynora.common.dto.ApiResponse;
import com.fynora.user.dto.AuthResponse;
import com.fynora.user.dto.LoginRequest;
import com.fynora.user.dto.RegisterRequest;
import com.fynora.user.service.AuthService;
import jakarta.validation.Valid;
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

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    public ResponseEntity<ApiResponse<AuthResponse>> register(@Valid @RequestBody RegisterRequest request) {
        AuthResponse response = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Kayıt başarıyla tamamlandı.", response));
    }

    @PostMapping("/login")
    public ApiResponse<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return ApiResponse.ok("Giriş başarılı.", authService.login(request));
    }
}
