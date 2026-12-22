package com.fynora.matching.controller;

import com.fynora.common.dto.ApiResponse;
import com.fynora.matching.dto.MatchDetailResponse;
import com.fynora.matching.dto.MatchSummaryResponse;
import com.fynora.matching.service.MatchQueryService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * İlan sahibinin kendi ilanıyla ilgili eşleşme önerilerini gördüğü uç noktalar.
 * Erişim yalnızca ilgili ilanın sahibine açıktır.
 */
@RestController
@RequestMapping("/api/reports/my/{reportId}/matches")
public class ReportMatchController {

    private final MatchQueryService matchQueryService;

    public ReportMatchController(MatchQueryService matchQueryService) {
        this.matchQueryService = matchQueryService;
    }

    @GetMapping
    public ApiResponse<List<MatchSummaryResponse>> list(@PathVariable Long reportId) {
        return ApiResponse.ok(matchQueryService.listForMyReport(reportId));
    }

    @GetMapping("/{matchId}")
    public ApiResponse<MatchDetailResponse> detail(@PathVariable Long reportId, @PathVariable Long matchId) {
        return ApiResponse.ok(matchQueryService.getMyMatchDetail(reportId, matchId));
    }
}
