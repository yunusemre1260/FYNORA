package com.fynora.institution.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Kayıtlı bir kullanıcıyı e-postasıyla kurum yöneticisi yapma isteği. */
public record ManagerAssignRequest(
        @NotBlank(message = "E-posta boş bırakılamaz.")
        @Email(message = "Geçerli bir e-posta adresi giriniz.")
        @Size(max = 255, message = "E-posta en fazla 255 karakter olabilir.")
        String email) {
}
