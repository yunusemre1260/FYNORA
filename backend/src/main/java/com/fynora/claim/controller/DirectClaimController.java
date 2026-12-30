package com.fynora.claim.controller;

import com.fynora.claim.dto.DirectHandoverDtos.DropOffRequest;
import com.fynora.claim.dto.DirectHandoverDtos.CodeRequest;
import com.fynora.claim.dto.DirectHandoverDtos.FinderClaimResponse;
import com.fynora.claim.dto.DirectHandoverDtos.MeetingRequest;
import com.fynora.claim.dto.DirectHandoverDtos.ProblemRequest;
import com.fynora.claim.dto.MyClaimDetailResponse;
import com.fynora.claim.service.DirectClaimService;
import com.fynora.common.dto.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Kurumsuz ilanlarda bulan kişi ile eşya sahibinin teslim adımları. */
@RestController
public class DirectClaimController {

    private final DirectClaimService service;

    public DirectClaimController(DirectClaimService service) {
        this.service = service;
    }

    @GetMapping("/api/reports/my/{reportId}/claims")
    public ApiResponse<List<FinderClaimResponse>> claims(@PathVariable Long reportId) {
        return ApiResponse.ok(service.listForFinder(reportId));
    }

    @PatchMapping("/api/reports/my/{reportId}/drop-off")
    public ApiResponse<Void> dropOff(@PathVariable Long reportId, @Valid @RequestBody DropOffRequest request) {
        service.dropOff(reportId, request.place());
        return ApiResponse.ok("Eşyanın bırakıldığı yer kaydedildi.", null);
    }

    @PatchMapping("/api/claims/{id}/finder/accept")
    public ApiResponse<FinderClaimResponse> accept(@PathVariable Long id) {
        return ApiResponse.ok("Cevap kabul edildi.", service.accept(id));
    }

    @PatchMapping("/api/claims/{id}/finder/reject")
    public ApiResponse<FinderClaimResponse> reject(@PathVariable Long id) {
        return ApiResponse.ok("Cevap reddedildi.", service.reject(id));
    }

    @PatchMapping("/api/claims/{id}/finder/revoke")
    public ApiResponse<FinderClaimResponse> revoke(@PathVariable Long id) {
        return ApiResponse.ok("Kabul geri alındı.", service.revoke(id));
    }

    @PutMapping("/api/claims/{id}/meeting")
    public ApiResponse<Void> propose(@PathVariable Long id, @Valid @RequestBody MeetingRequest request) {
        service.propose(id, request.place(), request.meetingAt());
        return ApiResponse.ok("Buluşma önerildi.", null);
    }

    @PatchMapping("/api/claims/{id}/meeting/accept")
    public ApiResponse<Void> acceptMeeting(@PathVariable Long id, @Valid @RequestBody MeetingRequest request) {
        service.acceptMeeting(id, request.place(), request.meetingAt());
        return ApiResponse.ok("Buluşma kabul edildi.", null);
    }

    @PostMapping("/api/claims/{id}/finder/complete")
    public ApiResponse<FinderClaimResponse> complete(@PathVariable Long id, @Valid @RequestBody CodeRequest request) {
        return ApiResponse.ok("Teslim tamamlandı.", service.completeWithCode(id, request.code()));
    }

    @PostMapping("/api/claims/{id}/received")
    public ApiResponse<MyClaimDetailResponse> received(@PathVariable Long id) {
        return ApiResponse.ok("Teslim tamamlandı.", service.confirmReceived(id));
    }

    @PostMapping("/api/claims/{id}/problem")
    public ApiResponse<Void> problem(@PathVariable Long id, @Valid @RequestBody ProblemRequest request) {
        service.reportProblem(id, request.note());
        return ApiResponse.ok("Sorun yöneticiye iletildi.", null);
    }
}
