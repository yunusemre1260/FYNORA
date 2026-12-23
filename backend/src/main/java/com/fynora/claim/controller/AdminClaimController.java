package com.fynora.claim.controller;

import com.fynora.claim.dto.AdminClaimDetailResponse;
import com.fynora.claim.dto.AdminClaimSummaryResponse;
import com.fynora.claim.dto.ClaimDecisionRequest;
import com.fynora.claim.dto.HandoverRequest;
import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.claim.service.ClaimService;
import com.fynora.common.dto.ApiResponse;
import com.fynora.handover.service.HandoverService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sahiplik talebi ve teslim yönetimi uç noktaları.
 * Erişim: SUPER_ADMIN (tüm kurumlar) veya INSTITUTION_MANAGER (yalnızca kendi kurumu);
 * kapsam servis katmanında her istekte doğrulanır.
 */
@RestController
@RequestMapping("/api/admin/claims")
public class AdminClaimController {

    private final ClaimService claimService;
    private final HandoverService handoverService;

    public AdminClaimController(ClaimService claimService, HandoverService handoverService) {
        this.claimService = claimService;
        this.handoverService = handoverService;
    }

    @GetMapping
    public ApiResponse<Page<AdminClaimSummaryResponse>> list(
            @RequestParam(required = false) ClaimStatus status,
            @RequestParam(required = false) Long institutionId,
            @RequestParam(required = false) Long reportId,
            @PageableDefault(size = 20) Pageable pageable) {
        return ApiResponse.ok(claimService.listForAdmin(status, institutionId, reportId, pageable));
    }

    @GetMapping("/{id}")
    public ApiResponse<AdminClaimDetailResponse> detail(@PathVariable Long id) {
        return ApiResponse.ok(claimService.getAdminDetail(id));
    }

    @PatchMapping("/{id}/approve")
    public ApiResponse<AdminClaimDetailResponse> approve(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) ClaimDecisionRequest request) {
        return ApiResponse.ok("Sahiplik talebi onaylandı.",
                claimService.approve(id, request != null ? request.note() : null));
    }

    @PatchMapping("/{id}/reject")
    public ApiResponse<AdminClaimDetailResponse> reject(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) ClaimDecisionRequest request) {
        return ApiResponse.ok("Sahiplik talebi reddedildi.",
                claimService.reject(id, request != null ? request.note() : null));
    }

    /** Teslim edilmemiş onayı geri alır. */
    @PatchMapping("/{id}/revoke")
    public ApiResponse<AdminClaimDetailResponse> revoke(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) ClaimDecisionRequest request) {
        return ApiResponse.ok("Talebin onayı geri alındı.",
                claimService.revokeApproval(id, request != null ? request.note() : null));
    }

    /** Sahiplik doğrulaması yapılmış talebin teslimini tamamlar. */
    @PostMapping("/{id}/handover")
    public ApiResponse<AdminClaimDetailResponse> completeHandover(
            @PathVariable Long id,
            @Valid @RequestBody(required = false) HandoverRequest request) {
        return ApiResponse.ok("Teslim tamamlandı.",
                handoverService.completeHandover(id, request != null ? request.notes() : null));
    }
}
