package com.fynora.claim.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Talep oluşturulurken eklenen metin kanıtı.
 */
public record ClaimEvidenceTextRequest(
        @NotBlank(message = "Kanıt açıklaması boş bırakılamaz.")
        @Size(max = 1000, message = "Kanıt açıklaması en fazla 1000 karakter olabilir.")
        String description) {
}
