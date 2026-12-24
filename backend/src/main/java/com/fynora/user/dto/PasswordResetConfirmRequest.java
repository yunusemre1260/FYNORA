package com.fynora.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** E-postadaki kodla yeni şifre belirleme isteği. */
public record PasswordResetConfirmRequest(
        @NotBlank(message = "Bağlantı eksik.")
        @Size(max = 200, message = "Bağlantı geçersiz.")
        String token,

        @NotBlank(message = "Yeni şifre boş bırakılamaz.")
        @Size(min = 8, max = 72, message = "Yeni şifre en az 8, en fazla 72 karakter olmalıdır.")
        String newPassword) {

    /** Kod ve şifre loglara düşmesin. */
    @Override
    public String toString() {
        return "PasswordResetConfirmRequest[***]";
    }
}
