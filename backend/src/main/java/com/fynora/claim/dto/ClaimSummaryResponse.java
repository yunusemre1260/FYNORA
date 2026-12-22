package com.fynora.claim.dto;

import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.report.entity.ItemReport.ReportStatus;
import java.time.Instant;

/**
 * Kullanıcının kendi talepleri için liste özeti.
 */
public record ClaimSummaryResponse(
        Long id,
        ClaimStatus status,
        Long reportId,
        String reportTitle,
        ReportStatus reportStatus,
        Long institutionId,
        String institutionName,
        Instant createdAt,
        Instant updatedAt,
        Instant decidedAt) {

    public static ClaimSummaryResponse of(OwnershipClaim claim) {
        return new ClaimSummaryResponse(
                claim.getId(),
                claim.getStatus(),
                claim.getItemReport().getId(),
                claim.getItemReport().getTitle(),
                claim.getItemReport().getStatus(),
                claim.getInstitution() != null ? claim.getInstitution().getId() : null,
                claim.getInstitution() != null ? claim.getInstitution().getName() : null,
                claim.getCreatedAt(),
                claim.getUpdatedAt(),
                claim.getDecidedAt());
    }
}
