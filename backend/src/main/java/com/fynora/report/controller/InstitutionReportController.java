package com.fynora.report.controller;

import com.fynora.common.dto.ApiResponse;
import com.fynora.report.dto.ReportSummaryResponse;
import com.fynora.report.service.ReportService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Bir kuruma ait tüm ilanların yönetim görünümü.
 * Erişim: ilgili kurumun INSTITUTION_MANAGER'ı veya SUPER_ADMIN.
 */
@RestController
@RequestMapping("/api/institutions/{institutionId}/reports")
public class InstitutionReportController {

    private final ReportService reportService;

    public InstitutionReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping
    public ApiResponse<Page<ReportSummaryResponse>> list(@PathVariable Long institutionId,
                                                         @PageableDefault(size = 20) Pageable pageable) {
        return ApiResponse.ok(reportService.listInstitutionReports(institutionId, pageable));
    }
}
