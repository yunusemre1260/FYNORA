package com.fynora.claim.dto;

import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import java.time.Instant;
import java.util.List;

/**
 * Talep sahibinin kendi talep detayı: kendi açıklaması, özel doğrulama bilgileri ve kanıtları.
 * Karşı tarafın/ilgili kullanıcıların iletişim bilgileri içermez; teslim onay kodu yalnızca yönetime döner.
 */
public record MyClaimDetailResponse(
        Long id,
        ClaimStatus status,
        Long reportId,
        String reportTitle,
        ReportType reportType,
        ReportStatus reportStatus,
        Long institutionId,
        String institutionName,
        /** Onaylanan talepte eşyanın nereden alınacağı; diğer durumlarda null. */
        String pickupAddress,
        Long matchSuggestionId,
        String justification,
        String verificationDetails,
        List<ClaimEvidenceResponse> evidences,
        Instant decidedAt,
        String decisionNote,
        OwnerHandoverResponse handover,
        Instant createdAt,
        Instant updatedAt) {
}
