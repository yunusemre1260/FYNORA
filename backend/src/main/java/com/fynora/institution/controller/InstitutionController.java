package com.fynora.institution.controller;

import com.fynora.common.dto.ApiResponse;
import com.fynora.institution.dto.InstitutionOptionResponse;
import com.fynora.institution.service.InstitutionService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Herkese açık kurum listesi (yalnızca aktif kurumların kimliği ve adı). */
@RestController
@RequestMapping("/api/institutions")
public class InstitutionController {

    private final InstitutionService institutionService;

    public InstitutionController(InstitutionService institutionService) {
        this.institutionService = institutionService;
    }

    @GetMapping
    public ApiResponse<List<InstitutionOptionResponse>> list() {
        return ApiResponse.ok(institutionService.listActive());
    }
}
