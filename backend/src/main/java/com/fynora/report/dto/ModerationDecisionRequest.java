package com.fynora.report.dto;

import jakarta.validation.constraints.Size;

/**
 * Yönetici onay/red isteği; isteğe bağlı inceleme notu taşır.
 */
public record ModerationDecisionRequest(
        @Size(max = 1000, message = "İnceleme notu en fazla 1000 karakter olabilir.")
        String note) {
}
