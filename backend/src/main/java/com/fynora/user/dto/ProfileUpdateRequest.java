package com.fynora.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Kullanıcının kendi görünen adını değiştirme isteği. */
public record ProfileUpdateRequest(
        @NotBlank(message = "Ad-soyad boş bırakılamaz.")
        @Size(max = 150, message = "Ad-soyad en fazla 150 karakter olabilir.")
        String fullName) {
}
