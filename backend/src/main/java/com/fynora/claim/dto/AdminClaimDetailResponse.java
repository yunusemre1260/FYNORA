package com.fynora.claim.dto;

import com.fynora.claim.dto.DirectHandoverDtos.AdminDirectInfo;
import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Yönetim talep detayı: sahiplik açıklaması, özel doğrulama bilgileri, kanıtlar, karar ve teslim bilgisi.
 * Yalnızca ilgili kurumun yöneticisi veya SUPER_ADMIN görebilir; e-posta/telefon gibi iletişim bilgileri içermez.
 */
public record AdminClaimDetailResponse(
        Long id,
        ClaimStatus status,
        Long claimantId,
        String claimantFullName,
        Long reportId,
        String reportTitle,
        ReportType reportType,
        ReportStatus reportStatus,
        Long reportReporterId,
        Long institutionId,
        String institutionName,
        Long matchSuggestionId,
        BigDecimal matchSimilarityScore,
        String justification,
        String verificationDetails,
        List<ClaimEvidenceResponse> evidences,
        Long decidedBy,
        Instant decidedAt,
        String decisionNote,
        HandoverResponse handover,
        Instant createdAt,
        Instant updatedAt,
        /** Kurumsuz (doğrudan teslim edilen) ilanlarda dolu. */
        AdminDirectInfo direct) {

    public AdminClaimDetailResponse(
            Long id, ClaimStatus status, Long claimantId, String claimantFullName, Long reportId, String reportTitle,
            ReportType reportType, ReportStatus reportStatus, Long reportReporterId, Long institutionId,
            String institutionName, Long matchSuggestionId, BigDecimal matchSimilarityScore, String justification,
            String verificationDetails, List<ClaimEvidenceResponse> evidences, Long decidedBy, Instant decidedAt,
            String decisionNote, HandoverResponse handover, Instant createdAt, Instant updatedAt) {
        this(
                id, status, claimantId, claimantFullName, reportId, reportTitle, reportType, reportStatus,
                reportReporterId, institutionId, institutionName, matchSuggestionId, matchSimilarityScore,
                justification, verificationDetails, evidences, decidedBy, decidedAt, decisionNote, handover,
                createdAt, updatedAt, null);
    }
}
