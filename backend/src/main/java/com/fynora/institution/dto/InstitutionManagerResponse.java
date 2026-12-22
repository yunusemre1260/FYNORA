package com.fynora.institution.dto;

import com.fynora.user.entity.User;

/** Kurum yöneticisi özeti (yalnızca SUPER_ADMIN görür). */
public record InstitutionManagerResponse(Long userId, String fullName, String email) {

    public static InstitutionManagerResponse of(User user) {
        return new InstitutionManagerResponse(user.getId(), user.getFullName(), user.getEmail());
    }
}
