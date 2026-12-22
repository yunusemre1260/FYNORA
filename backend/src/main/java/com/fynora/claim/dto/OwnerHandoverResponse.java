package com.fynora.claim.dto;

import com.fynora.handover.entity.Handover.HandoverStatus;
import java.time.Instant;

/**
 * Talep sahibine dönen teslim özeti. Yönetici iç notları ({@code notes}), personel kimlikleri
 * ({@code performedBy}/{@code receivedBy}) ve fiziksel onay kodu ({@code confirmationCode})
 * bilinçli olarak bu DTO'da yer almaz; bunlar yalnızca yetkili yönetim yanıtlarında bulunur.
 */
public record OwnerHandoverResponse(
        Long id,
        HandoverStatus status,
        Instant handedOverAt) {
}
