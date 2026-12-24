package com.fynora.institution.dto;

import com.fynora.institution.entity.Institution;
import java.util.List;

/** Yönetim ekranı için kurum ve yöneticileri (yalnızca SUPER_ADMIN görür). */
public record AdminInstitutionResponse(
        Long id,
        String name,
        String code,
        String contactEmail,
        String address,
        boolean active,
        List<InstitutionManagerResponse> managers) {

    public static AdminInstitutionResponse of(Institution institution, List<InstitutionManagerResponse> managers) {
        return new AdminInstitutionResponse(
                institution.getId(),
                institution.getName(),
                institution.getCode(),
                institution.getContactEmail(),
                institution.getAddress(),
                institution.getStatus() == Institution.InstitutionStatus.ACTIVE,
                managers);
    }
}
