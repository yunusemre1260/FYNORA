package com.fynora.report.controller;

import com.fynora.common.dto.ApiResponse;
import com.fynora.report.dto.AdminStatsResponse;
import com.fynora.report.service.AdminStatsService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Yönetim paneli özet sayıları (SUPER_ADMIN veya kurum yöneticisi). */
@RestController
@RequestMapping("/api/admin/stats")
public class AdminStatsController {

    private final AdminStatsService statsService;

    public AdminStatsController(AdminStatsService statsService) {
        this.statsService = statsService;
    }

    @GetMapping
    public ApiResponse<AdminStatsResponse> stats() {
        return ApiResponse.ok(statsService.stats());
    }
}
