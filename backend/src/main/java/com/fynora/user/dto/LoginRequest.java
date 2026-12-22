package com.fynora.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Giriş isteği gövdesi. */
public record LoginRequest(

        @NotBlank(message = "E-posta boş bırakılamaz.")
        @Email(message = "Geçerli bir e-posta adresi giriniz.")
        @Size(max = 255, message = "E-posta en fazla 255 karakter olabilir.")
        String email,

        @NotBlank(message = "Şifre boş bırakılamaz.")
        @Size(max = 72, message = "Şifre en fazla 72 karakter olabilir.")
        String password) {
}
