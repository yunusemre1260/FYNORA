package com.fynora.institution.controller;

import com.fynora.common.dto.ApiResponse;
import com.fynora.institution.dto.AdminInstitutionResponse;
import com.fynora.institution.dto.InstitutionRequest;
import com.fynora.institution.dto.InstitutionStatusRequest;
import com.fynora.institution.dto.ManagerAssignRequest;
import com.fynora.institution.service.InstitutionService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Kurum ve kurum yöneticisi yönetimi. Yalnızca SUPER_ADMIN ({@code SecurityConfig}). */
@RestController
@RequestMapping("/api/admin/institutions")
public class AdminInstitutionController {

    private final InstitutionService institutionService;

    public AdminInstitutionController(InstitutionService institutionService) {
        this.institutionService = institutionService;
    }

    @GetMapping
    public ApiResponse<List<AdminInstitutionResponse>> list() {
        return ApiResponse.ok(institutionService.listAllForAdmin());
    }

    @PostMapping
    public ResponseEntity<ApiResponse<AdminInstitutionResponse>> create(
            @Valid @RequestBody InstitutionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Kurum oluşturuldu.", institutionService.create(request)));
    }

    @PutMapping("/{id}")
    public ApiResponse<AdminInstitutionResponse> update(@PathVariable Long id,
                                                        @Valid @RequestBody InstitutionRequest request) {
        return ApiResponse.ok("Kurum güncellendi.", institutionService.update(id, request));
    }

    @PatchMapping("/{id}/status")
    public ApiResponse<AdminInstitutionResponse> changeStatus(@PathVariable Long id,
                                                              @Valid @RequestBody InstitutionStatusRequest request) {
        return ApiResponse.ok("Kurum durumu güncellendi.", institutionService.changeStatus(id, request.active()));
    }

    @PostMapping("/{id}/managers")
    public ApiResponse<AdminInstitutionResponse> assignManager(@PathVariable Long id,
                                                               @Valid @RequestBody ManagerAssignRequest request) {
        return ApiResponse.ok("Kurum yöneticisi atandı.", institutionService.assignManager(id, request.email()));
    }

    @DeleteMapping("/{id}/managers/{userId}")
    public ApiResponse<AdminInstitutionResponse> removeManager(@PathVariable Long id, @PathVariable Long userId) {
        return ApiResponse.ok("Yöneticilik kaldırıldı.", institutionService.removeManager(id, userId));
    }
}
