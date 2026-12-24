package com.fynora.user.service;

import com.fynora.common.exception.ApiException;
import com.fynora.security.AuthRateLimiter;
import com.fynora.security.CurrentUserService;
import com.fynora.user.dto.PasswordChangeRequest;
import com.fynora.user.dto.ProfileResponse;
import com.fynora.user.dto.ProfileUpdateRequest;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Kullanıcının yalnızca kendi hesabı üzerindeki işlemleri. */
@Service
public class ProfileService {

    /** BCrypt yalnızca ilk 72 baytı işleyebilir; Türkçe harfler 2 bayt tutar. */
    private static final int MAX_PASSWORD_BYTES = 72;

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final CurrentUserService currentUserService;
    private final AuthRateLimiter rateLimiter;

    public ProfileService(UserRepository userRepository, PasswordEncoder passwordEncoder,
                          CurrentUserService currentUserService, AuthRateLimiter rateLimiter) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.currentUserService = currentUserService;
        this.rateLimiter = rateLimiter;
    }

    @Transactional
    public ProfileResponse updateProfile(ProfileUpdateRequest request) {
        User user = currentUserService.requireCurrentUser();
        user.setFullName(request.fullName().trim());
        return ProfileResponse.of(userRepository.save(user));
    }

    @Transactional
    public void changePassword(PasswordChangeRequest request) {
        User user = currentUserService.requireCurrentUser();
        // Açık kalmış bir oturumdan mevcut şifrenin tahmin edilmesine karşı girişle aynı sınır uygulanır.
        String source = "profile-" + user.getId();
        rateLimiter.checkLogin(user.getEmail(), source);
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw ApiException.badRequest("Mevcut şifre hatalı.");
        }
        rateLimiter.loginSucceeded(user.getEmail(), source);
        if (request.newPassword().equals(request.currentPassword())) {
            throw ApiException.badRequest("Yeni şifre mevcut şifreden farklı olmalıdır.");
        }
        if (request.newPassword().getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw ApiException.badRequest("Yeni şifre çok uzun; daha kısa bir şifre seçin.");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.endExistingSessions();
        userRepository.save(user);
    }
}
