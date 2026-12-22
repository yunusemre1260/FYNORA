package com.fynora.institution.dto;

import com.fynora.institution.entity.Institution;

/** Herkese açık kurum seçeneği: yalnızca kimlik ve ad (iletişim bilgisi içermez). */
public record InstitutionOptionResponse(Long id, String name) {

    public static InstitutionOptionResponse of(Institution institution) {
        return new InstitutionOptionResponse(institution.getId(), institution.getName());
    }
}
