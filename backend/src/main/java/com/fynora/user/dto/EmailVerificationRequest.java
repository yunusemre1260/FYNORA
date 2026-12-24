package com.fynora.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** E-postadaki doğrulama kodu. */
public record EmailVerificationRequest(
        @NotBlank(message = "Bağlantı eksik.")
        @Size(max = 200, message = "Bağlantı geçersiz.")
        String token) {
}
