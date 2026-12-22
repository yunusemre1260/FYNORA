package com.fynora.claim.dto;

/**
 * Talep kanıtı meta verisi. Dosya kanıtları yalnızca yetkili kişilerce indirilebilir.
 */
public record ClaimEvidenceResponse(
        Long id,
        String description,
        String contentType,
        boolean file,
        String downloadUrl) {
}
