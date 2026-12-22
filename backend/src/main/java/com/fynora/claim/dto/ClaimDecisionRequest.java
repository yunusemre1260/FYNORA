package com.fynora.claim.dto;

import jakarta.validation.constraints.Size;

/**
 * Talep onay/ret kararı isteği; isteğe bağlı karar notu taşır.
 */
public record ClaimDecisionRequest(
        @Size(max = 1000, message = "Karar notu en fazla 1000 karakter olabilir.")
        String note) {
}
