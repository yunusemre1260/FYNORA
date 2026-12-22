package com.fynora.claim.dto;

import com.fynora.handover.entity.Handover.HandoverStatus;
import java.time.Instant;

/**
 * Teslim kaydı özeti. {@code confirmationCode} yalnızca yetkili yönetim yanıtlarında doldurulur.
 */
public record HandoverResponse(
        Long id,
        HandoverStatus status,
        Instant handedOverAt,
        String notes,
        Long performedBy,
        Long receivedBy,
        String confirmationCode) {
}
