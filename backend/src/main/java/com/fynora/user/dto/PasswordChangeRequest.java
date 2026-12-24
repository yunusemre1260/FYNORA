package com.fynora.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Oturum açmış kullanıcının şifre değiştirme isteği. */
public record PasswordChangeRequest(
        @NotBlank(message = "Mevcut şifre boş bırakılamaz.")
        @Size(max = 72, message = "Mevcut şifre en fazla 72 karakter olabilir.")
        String currentPassword,

        @NotBlank(message = "Yeni şifre boş bırakılamaz.")
        @Size(min = 8, max = 72, message = "Yeni şifre en az 8, en fazla 72 karakter olmalıdır.")
        String newPassword) {

    /** Şifreler loglara düşmesin. */
    @Override
    public String toString() {
        return "PasswordChangeRequest[***]";
    }
}
