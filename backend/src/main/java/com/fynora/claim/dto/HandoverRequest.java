package com.fynora.claim.dto;

import jakarta.validation.constraints.Size;

/**
 * Teslim tamamlama isteği; isteğe bağlı teslim notu taşır.
 */
public record HandoverRequest(
        @Size(max = 1000, message = "Teslim notu en fazla 1000 karakter olabilir.")
        String notes) {
}
