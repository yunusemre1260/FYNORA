package com.fynora.matching.dto;

import com.fynora.report.dto.ReportDetailResponse;
import java.util.List;

/**
 * İlan sahibine dönen eşleşme detayı: özet + karşı ilanın herkese açık detayı + puan dökümü.
 */
public record MatchDetailResponse(
        MatchSummaryResponse match,
        ReportDetailResponse counterReport,
        List<ScoreBreakdownItem> breakdown) {
}
