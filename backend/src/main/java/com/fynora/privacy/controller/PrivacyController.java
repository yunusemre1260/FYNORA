package com.fynora.privacy.controller;

import com.fynora.common.dto.ApiResponse;
import com.fynora.privacy.dto.PrivacyDtos.AdminRequestResponse;
import com.fynora.privacy.dto.PrivacyDtos.AnswerRequest;
import com.fynora.privacy.dto.PrivacyDtos.CreateRequest;
import com.fynora.privacy.dto.PrivacyDtos.DeleteAccountRequest;
import com.fynora.privacy.dto.PrivacyDtos.NoticeRequest;
import com.fynora.privacy.dto.PrivacyDtos.PrivacyOverview;
import com.fynora.privacy.dto.PrivacyDtos.RequestResponse;
import com.fynora.privacy.service.AccountDeletionService;
import com.fynora.privacy.service.PersonalDataExportService;
import com.fynora.privacy.service.PrivacyService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Kullanıcının kişisel verileri üzerindeki hakları ve başvuruların SUPER_ADMIN tarafından yanıtlanması. */
@RestController
@RequestMapping("/api")
public class PrivacyController {

    private final PrivacyService privacyService;
    private final PersonalDataExportService exportService;
    private final AccountDeletionService deletionService;

    public PrivacyController(PrivacyService privacyService, PersonalDataExportService exportService,
                             AccountDeletionService deletionService) {
        this.privacyService = privacyService;
        this.exportService = exportService;
        this.deletionService = deletionService;
    }

    @GetMapping("/users/me/privacy")
    public ApiResponse<PrivacyOverview> overview() {
        return ApiResponse.ok("Kişisel veri bilgileri.", privacyService.overview());
    }

    /** Metnin gösterildiğini kaydeder; onay veya açık rıza anlamına gelmez. */
    @PostMapping("/users/me/privacy/notice")
    public ApiResponse<Void> noticeShown(@Valid @RequestBody NoticeRequest request) {
        privacyService.noticeShown(request.version());
        return ApiResponse.ok("Kaydedildi.", null);
    }

    @PostMapping("/users/me/privacy/requests")
    public ResponseEntity<ApiResponse<RequestResponse>> createRequest(@Valid @RequestBody CreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok("Başvurunuz alındı.",
                privacyService.createRequest(request.type(), request.message())));
    }

    @GetMapping("/users/me/privacy/export")
    public ResponseEntity<ApiResponse<Map<String, Object>>> export() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ApiResponse.ok("Kişisel verileriniz.", exportService.exportOwnData()));
    }

    @PostMapping("/users/me/delete")
    public ApiResponse<Void> deleteAccount(@Valid @RequestBody DeleteAccountRequest request) {
        deletionService.deleteOwnAccount(request.password());
        return ApiResponse.ok("Hesabınız silindi.", null);
    }

    @GetMapping("/admin/privacy-requests")
    public ApiResponse<List<AdminRequestResponse>> list(@RequestParam(defaultValue = "true") boolean open) {
        return ApiResponse.ok("KVKK başvuruları.", privacyService.listForAdmin(open));
    }

    @PostMapping("/admin/privacy-requests/{id}/answer")
    public ApiResponse<AdminRequestResponse> answer(@PathVariable Long id, @Valid @RequestBody AnswerRequest request) {
        return ApiResponse.ok("Başvuru yanıtlandı.",
                privacyService.answer(id, request.accepted(), request.answer()));
    }
}
