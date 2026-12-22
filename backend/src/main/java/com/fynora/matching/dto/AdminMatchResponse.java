package com.fynora.matching.dto;

import com.fynora.matching.entity.MatchSuggestion.MatchStatus;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Yönetim (moderasyon kuyruğu) eşleşme yanıtı: her iki ilanın özeti, puan dökümü ve karar bilgisi.
 * Gizli sahiplik kanıtları ({@code ItemPrivateDetail}) bu DTO'ya dahil edilmez.
 */
public record AdminMatchResponse(
        Long id,
        MatchStatus status,
        BigDecimal similarityScore,
        int scorePercent,
        String scoreBreakdown,
        List<ScoreBreakdownItem> breakdown,
        MatchReportBrief lostReport,
        MatchReportBrief foundReport,
        Long decidedBy,
        Instant decidedAt,
        String decisionNote,
        Instant createdAt,
        Instant updatedAt) {

    /** Yönetim listesinde kullanılan güvenli ilan özeti. */
    public record MatchReportBrief(
            Long id,
            String title,
            ReportType type,
            ReportStatus status,
            Long categoryId,
            String categoryName,
            Long institutionId,
            String institutionName,
            Long reporterId,
            String location,
            Instant incidentAt) {
    }
}
