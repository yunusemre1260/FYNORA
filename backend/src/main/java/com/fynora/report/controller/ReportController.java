package com.fynora.report.controller;

import com.fynora.common.dto.ApiResponse;
import com.fynora.report.dto.MyReportDetailResponse;
import com.fynora.report.dto.ReportCreateRequest;
import com.fynora.report.dto.ReportDetailResponse;
import com.fynora.report.dto.ReportFilter;
import com.fynora.report.dto.ReportFlagDtos.FlagRequest;
import com.fynora.report.dto.ReportSummaryResponse;
import com.fynora.report.dto.ReportUpdateRequest;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.service.ListingRules;
import com.fynora.report.service.ReportFlagService;
import com.fynora.report.service.ReportService;
import jakarta.validation.Valid;
import java.time.Instant;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Kayıp/buluntu ilanları için uç noktalar.
 * Okuma uç noktaları herkese açıktır (yalnızca yayınlanmış ilanlar); yazma uç noktaları
 * kimlik doğrulama ve ilan sahipliği/yöneticilik gerektirir.
 */
@RestController
@RequestMapping("/api/reports")
public class ReportController {

    private final ReportService reportService;
    private final ReportFlagService flagService;
    private final ListingRules listingRules;

    public ReportController(ReportService reportService, ReportFlagService flagService, ListingRules listingRules) {
        this.reportService = reportService;
        this.flagService = flagService;
        this.listingRules = listingRules;
    }

    /** Herkese açık ilan arama/listeleme (yalnızca PUBLISHED ilanlar). */
    @GetMapping
    public ApiResponse<Page<ReportSummaryResponse>> list(
            @RequestParam(required = false) ItemReport.ReportType type,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) Long subCategoryId,
            @RequestParam(required = false) Long institutionId,
            @RequestParam(required = false) String location,
            @RequestParam(required = false) String brand,
            @RequestParam(required = false) String color,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant incidentFrom,
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant incidentTo,
            @RequestParam(required = false) ItemReport.ReportStatus status,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 20) Pageable pageable) {
        ReportFilter filter = new ReportFilter(type, categoryId, subCategoryId, institutionId, location, brand,
                color, incidentFrom, incidentTo, status, q);
        return ApiResponse.ok(reportService.listPublic(filter, pageable));
    }

    /** Oturum açmış kullanıcının kendi ilanları (tüm durumlar). */
    @GetMapping("/my")
    public ApiResponse<Page<ReportSummaryResponse>> myReports(@PageableDefault(size = 20) Pageable pageable) {
        return ApiResponse.ok(reportService.listMy(pageable));
    }

    /** Kullanıcının kendi ilan detayı (gizli detay ve modereasyon notu dahil). */
    @GetMapping("/my/{id}")
    public ApiResponse<MyReportDetailResponse> myReport(@PathVariable Long id) {
        return ApiResponse.ok(reportService.getMyReport(id));
    }

    /** Herkese açık ilan detayı (yayında olmayan ilanlar yalnızca sahibi/yetkiliye görünür). */
    @GetMapping("/{id}")
    public ApiResponse<ReportDetailResponse> detail(@PathVariable Long id) {
        return ApiResponse.ok(reportService.getPublicDetail(id));
    }

    /** Kullanıcı şu an ilan verebilir mi (e-posta doğrulaması ve günlük sınır)? */
    @GetMapping("/my/allowance")
    public ApiResponse<ListingRules.Allowance> allowance() {
        return ApiResponse.ok(listingRules.myAllowance());
    }

    /** Yayındaki ilanı sorunlu olarak bildirir. */
    @PostMapping("/{id}/flags")
    public ApiResponse<Void> flag(@PathVariable Long id, @Valid @RequestBody FlagRequest request) {
        flagService.flag(id, request.reason());
        return ApiResponse.ok("Bildiriminiz kaydedildi.", null);
    }

    @PostMapping
    public ResponseEntity<ApiResponse<ReportDetailResponse>> create(@Valid @RequestBody ReportCreateRequest request) {
        ReportDetailResponse created = reportService.create(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("İlan oluşturuldu.", created));
    }

    @PutMapping("/{id}")
    public ApiResponse<ReportDetailResponse> update(@PathVariable Long id,
                                                    @Valid @RequestBody ReportUpdateRequest request) {
        return ApiResponse.ok("İlan güncellendi.", reportService.update(id, request));
    }

    /** İlan sahibi veya yetkili yönetici ilanı kapatır. */
    @PatchMapping("/{id}/close")
    public ApiResponse<ReportDetailResponse> close(@PathVariable Long id) {
        return ApiResponse.ok("İlan kapatıldı.", reportService.close(id));
    }
}
