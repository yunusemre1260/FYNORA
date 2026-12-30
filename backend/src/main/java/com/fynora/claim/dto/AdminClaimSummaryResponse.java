package com.fynora.claim.dto;

import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import java.time.Instant;

/**
 * Yönetim (kurum yöneticisi / SUPER_ADMIN) talep listesi öğesi.
 * Talep sahibinin yalnızca kimliği ve adı yer alır; e-posta/telefon gibi iletişim bilgileri asla dönmez.
 */
public record AdminClaimSummaryResponse(
        Long id,
        ClaimStatus status,
        Long claimantId,
        String claimantFullName,
        Long reportId,
        String reportTitle,
        ReportType reportType,
        ReportStatus reportStatus,
        Long institutionId,
        String institutionName,
        Long decidedBy,
        Instant decidedAt,
        Instant createdAt,
        Instant updatedAt,
        /** Kurumsuz ilan: kararı eşyayı bulan kişi verir. */
        boolean direct) {

    public AdminClaimSummaryResponse(Long id, ClaimStatus status, Long claimantId, String claimantFullName,
                                     Long reportId, String reportTitle, ReportType reportType,
                                     ReportStatus reportStatus, Long institutionId, String institutionName,
                                     Long decidedBy, Instant decidedAt, Instant createdAt, Instant updatedAt) {
        this(id, status, claimantId, claimantFullName, reportId, reportTitle, reportType, reportStatus, institutionId,
                institutionName, decidedBy, decidedAt, createdAt, updatedAt, false);
    }

    public static AdminClaimSummaryResponse of(OwnershipClaim claim) {
        return new AdminClaimSummaryResponse(
                claim.getId(),
                claim.getStatus(),
                claim.getClaimant().getId(),
                claim.getClaimant().getFullName(),
                claim.getItemReport().getId(),
                claim.getItemReport().getTitle(),
                claim.getItemReport().getType(),
                claim.getItemReport().getStatus(),
                claim.getInstitution() != null ? claim.getInstitution().getId() : null,
                claim.getInstitution() != null ? claim.getInstitution().getName() : null,
                claim.getDecidedBy() != null ? claim.getDecidedBy().getId() : null,
                claim.getDecidedAt(),
                claim.getCreatedAt(),
                claim.getUpdatedAt(),
                claim.getItemReport().isDirectHandover());
    }
}
