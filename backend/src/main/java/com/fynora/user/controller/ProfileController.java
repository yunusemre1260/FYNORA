package com.fynora.user.controller;

import com.fynora.common.dto.ApiResponse;
import com.fynora.user.dto.EmailNotificationsRequest;
import com.fynora.user.dto.PasswordChangeRequest;
import com.fynora.user.dto.ProfileResponse;
import com.fynora.user.dto.ProfileUpdateRequest;
import com.fynora.user.service.ProfileService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Oturum açmış kullanıcının kendi hesabı. */
@RestController
@RequestMapping("/api/users/me")
public class ProfileController {

    private final ProfileService profileService;

    public ProfileController(ProfileService profileService) {
        this.profileService = profileService;
    }

    @GetMapping
    public ApiResponse<ProfileResponse> get() {
        return ApiResponse.ok("Hesap bilgileri.", profileService.getProfile());
    }

    @PutMapping("/email-notifications")
    public ApiResponse<ProfileResponse> setEmailNotifications(@Valid @RequestBody EmailNotificationsRequest request) {
        return ApiResponse.ok("Tercihiniz kaydedildi.", profileService.setEmailNotifications(request.enabled()));
    }

    @PutMapping
    public ApiResponse<ProfileResponse> update(@Valid @RequestBody ProfileUpdateRequest request) {
        return ApiResponse.ok("Bilgileriniz güncellendi.", profileService.updateProfile(request));
    }

    @PostMapping("/verification-email")
    public ApiResponse<Void> resendVerification() {
        profileService.resendVerification();
        return ApiResponse.ok("Doğrulama e-postası gönderildi.", null);
    }

    @PutMapping("/password")
    public ApiResponse<Void> changePassword(@Valid @RequestBody PasswordChangeRequest request) {
        profileService.changePassword(request);
        return ApiResponse.ok("Şifreniz değiştirildi.", null);
    }
}
