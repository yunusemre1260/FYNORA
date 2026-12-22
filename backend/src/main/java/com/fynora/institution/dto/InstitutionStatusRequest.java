package com.fynora.institution.dto;

import jakarta.validation.constraints.NotNull;

/** Kurumu aktifleştirme/pasifleştirme isteği. */
public record InstitutionStatusRequest(
        @NotNull(message = "Durum bilgisi zorunludur.")
        Boolean active) {
}
