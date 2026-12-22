package com.fynora.matching.dto;

import jakarta.validation.constraints.Size;

/**
 * Eşleşme önerisi ret isteği; isteğe bağlı inceleme notu taşır.
 */
public record MatchDecisionRequest(
        @Size(max = 1000, message = "Karar notu en fazla 1000 karakter olabilir.")
        String note) {
}
