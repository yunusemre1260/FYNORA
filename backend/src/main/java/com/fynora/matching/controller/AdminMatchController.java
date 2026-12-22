package com.fynora.matching.controller;

import com.fynora.common.dto.ApiResponse;
import com.fynora.matching.dto.AdminMatchResponse;
import com.fynora.matching.dto.MatchDecisionRequest;
import com.fynora.matching.entity.MatchSuggestion.MatchStatus;
import com.fynora.matching.service.MatchQueryService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Eşleşme önerilerinin yönetim uç noktaları.
 * Erişim: SUPER_ADMIN (tüm kurumlar) veya INSTITUTION_MANAGER (yalnızca kendi kurumu).
 */
@RestController
@RequestMapping("/api/admin/matches")
public class AdminMatchController {

    private final MatchQueryService matchQueryService;

    public AdminMatchController(MatchQueryService matchQueryService) {
        this.matchQueryService = matchQueryService;
    }

    @GetMapping
    public ApiResponse<Page<AdminMatchResponse>> list(
            @RequestParam(required = false) MatchStatus status,
            @RequestParam(required = false) Long institutionId,
            @PageableDefault(size = 20) Pageable pageable) {
        return ApiResponse.ok(matchQueryService.listForAdmin(status, institutionId, pageable));
    }

    @GetMapping("/{id}")
    public ApiResponse<AdminMatchResponse> detail(@PathVariable Long id) {
        return ApiResponse.ok(matchQueryService.getAdminDetail(id));
    }

    @PatchMapping("/{id}/dismiss")
    public ApiResponse<AdminMatchResponse> dismiss(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) MatchDecisionRequest request) {
        String note = request != null ? request.note() : null;
        return ApiResponse.ok("Eşleşme önerisi reddedildi.", matchQueryService.dismiss(id, note));
    }
}
