package com.fynora.matching.dto;

import com.fynora.matching.entity.MatchSuggestion.MatchStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * İlan sahibine dönen eşleşme özeti. Karşı ilan yalnızca güvenli temel bilgilerle temsil edilir;
 * sahibinin kimliği, iletişim bilgisi, gizli detayları veya modereasyon notu içermez.
 */
public record MatchSummaryResponse(
        Long id,
        Long reportId,
        String reportTitle,
        ReportType reportType,
        Long counterReportId,
        String counterReportTitle,
        ReportType counterReportType,
        BigDecimal similarityScore,
        int scorePercent,
        String confidenceLabel,
        MatchStatus status,
        Instant createdAt) {
}
