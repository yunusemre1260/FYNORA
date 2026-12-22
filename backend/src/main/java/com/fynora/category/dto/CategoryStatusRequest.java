package com.fynora.category.dto;

import jakarta.validation.constraints.NotNull;

/**
 * Kategori pasifleştirme/aktifleştirme isteği.
 *
 * @param active {@code false} ise kategori pasifleştirilir, {@code true} ise yeniden aktifleştirilir
 */
public record CategoryStatusRequest(
        @NotNull(message = "active alanı zorunludur.")
        Boolean active) {
}
