package com.fynora.user.dto;

import com.fynora.user.entity.User;

/** Kullanıcının kendi hesap bilgileri. */
public record ProfileResponse(Long id, String fullName, String email, boolean emailNotifications,
                              boolean emailVerified) {

    public static ProfileResponse of(User user) {
        return new ProfileResponse(user.getId(), user.getFullName(), user.getEmail(),
                user.isEmailNotificationsEnabled(), user.isEmailVerified());
    }
}
