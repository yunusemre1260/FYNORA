package com.fynora.claim.controller;

import com.fynora.claim.dto.ClaimCreateRequest;
import com.fynora.claim.dto.ClaimEvidenceResponse;
import com.fynora.claim.dto.ClaimSummaryResponse;
import com.fynora.claim.dto.MyClaimDetailResponse;
import com.fynora.claim.service.ClaimEvidenceService;
import com.fynora.claim.service.ClaimEvidenceService.EvidenceContent;
import com.fynora.claim.service.ClaimService;
import com.fynora.common.dto.ApiResponse;
import jakarta.validation.Valid;
import java.time.Duration;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Talep sahibinin sahiplik talebi uç noktaları. Tüm işlemler yalnızca kendi talepleri üzerinde geçerlidir.
 */
@RestController
@RequestMapping("/api/claims")
public class ClaimController {

    private final ClaimService claimService;
    private final ClaimEvidenceService evidenceService;

    public ClaimController(ClaimService claimService, ClaimEvidenceService evidenceService) {
        this.claimService = claimService;
        this.evidenceService = evidenceService;
    }

    @PostMapping
    public ResponseEntity<ApiResponse<MyClaimDetailResponse>> create(@Valid @RequestBody ClaimCreateRequest request) {
        MyClaimDetailResponse created = claimService.create(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Sahiplik talebi oluşturuldu.", created));
    }

    @GetMapping("/my")
    public ApiResponse<Page<ClaimSummaryResponse>> myClaims(@PageableDefault(size = 20) Pageable pageable) {
        return ApiResponse.ok(claimService.listMy(pageable));
    }

    @GetMapping("/my/{id}")
    public ApiResponse<MyClaimDetailResponse> myClaim(@PathVariable Long id) {
        return ApiResponse.ok(claimService.getMyClaim(id));
    }

    @PatchMapping("/{id}/cancel")
    public ApiResponse<MyClaimDetailResponse> cancel(@PathVariable Long id) {
        return ApiResponse.ok("Sahiplik talebi iptal edildi.", claimService.cancel(id));
    }

    /** Talebe dosya kanıtı ekler (yalnızca bekleyen talepler, sahibi tarafından). */
    @PostMapping(path = "/{id}/evidences", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ClaimEvidenceResponse>> addEvidence(
            @PathVariable Long id,
            @RequestPart("file") MultipartFile file,
            @RequestParam String description) {
        ClaimEvidenceResponse evidence = evidenceService.addFileEvidence(id, file, description);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Kanıt eklendi.", evidence));
    }

    /** Kanıt dosyasını indirir; yalnızca talep sahibi ve yetkili yönetim erişebilir. */
    @GetMapping("/{id}/evidences/{evidenceId}")
    public ResponseEntity<byte[]> downloadEvidence(@PathVariable Long id, @PathVariable Long evidenceId) {
        EvidenceContent content = evidenceService.loadEvidence(id, evidenceId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(content.contentType()))
                .contentLength(content.bytes().length)
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                .cacheControl(CacheControl.maxAge(Duration.ofMinutes(10)).cachePrivate())
                .body(content.bytes());
    }
}
