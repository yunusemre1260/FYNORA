package com.fynora.report.controller;

import com.fynora.common.dto.ApiResponse;
import com.fynora.report.dto.ModerationDecisionRequest;
import com.fynora.report.dto.MyReportDetailResponse;
import com.fynora.report.dto.ReportFlagDtos.FlagResponse;
import com.fynora.report.dto.ReportFlagDtos.FlaggedReportResponse;
import com.fynora.report.dto.ReportSummaryResponse;
import com.fynora.report.service.ReportFlagService;
import com.fynora.report.service.ReportService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * İlan moderasyonu uç noktaları.
 * Erişim: SUPER_ADMIN (tüm kurumlar) veya INSTITUTION_MANAGER (yalnızca kendi kurumu).
 * Yetki kapsamı ayrıca servis katmanında her ilan için doğrulanır.
 */
@RestController
@RequestMapping("/api/admin/reports")
public class AdminReportController {

    private final ReportService reportService;
    private final ReportFlagService flagService;

    public AdminReportController(ReportService reportService, ReportFlagService flagService) {
        this.reportService = reportService;
        this.flagService = flagService;
    }

    /** Yeterli sayıda kullanıcının bildirdiği, hâlâ yayındaki ilanlar. Gizlenenler inceleme kuyruğundadır. */
    @GetMapping("/flagged")
    public ApiResponse<List<FlaggedReportResponse>> flagged() {
        return ApiResponse.ok(flagService.listFlagged());
    }

    @GetMapping("/{id}/flags")
    public ApiResponse<List<FlagResponse>> flags(@PathVariable Long id) {
        return ApiResponse.ok(flagService.listFor(id));
    }

    /** İnceleme bekleyen ilanlar; müdür yalnızca kendi kurumuna ait olanları görür. */
    @GetMapping("/pending")
    public ApiResponse<Page<ReportSummaryResponse>> pending(@PageableDefault(size = 20) Pageable pageable) {
        return ApiResponse.ok(reportService.listPending(pageable));
    }

    @GetMapping("/{id}")
    public ApiResponse<MyReportDetailResponse> detail(@PathVariable Long id) {
        return ApiResponse.ok(reportService.getAdminDetail(id));
    }

    @PatchMapping("/{id}/approve")
    public ApiResponse<MyReportDetailResponse> approve(@PathVariable Long id,
                                                       @Valid @RequestBody(required = false) ModerationDecisionRequest request) {
        return ApiResponse.ok("İlan yayınlandı.", reportService.approve(id, noteOf(request)));
    }

    @PatchMapping("/{id}/reject")
    public ApiResponse<MyReportDetailResponse> reject(@PathVariable Long id,
                                                      @Valid @RequestBody(required = false) ModerationDecisionRequest request) {
        return ApiResponse.ok("İlan reddedildi.", reportService.reject(id, noteOf(request)));
    }

    @PatchMapping("/{id}/archive")
    public ApiResponse<MyReportDetailResponse> archive(@PathVariable Long id) {
        return ApiResponse.ok("İlan arşivlendi.", reportService.archive(id));
    }

    private static String noteOf(ModerationDecisionRequest request) {
        return request != null ? request.note() : null;
    }
}
