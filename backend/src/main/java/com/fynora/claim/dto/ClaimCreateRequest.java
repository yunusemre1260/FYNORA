package com.fynora.claim.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * Sahiplik talebi oluşturma isteği. Talep sahibi daima oturum açmış kullanıcıdır.
 * Talep yalnızca yayındaki bir FOUND ilanı için ve o ilanın sahibi olmayan bir kullanıcı tarafından oluşturulabilir.
 */
public record ClaimCreateRequest(
        @NotNull(message = "İlan seçilmelidir.")
        Long itemReportId,

        Long matchSuggestionId,

        @NotBlank(message = "Sahiplik açıklaması boş bırakılamaz.")
        @Size(max = 4000, message = "Sahiplik açıklaması en fazla 4000 karakter olabilir.")
        String justification,

        @NotBlank(message = "Doğrulama bilgileri boş bırakılamaz.")
        @Size(max = 4000, message = "Doğrulama bilgileri en fazla 4000 karakter olabilir.")
        String verificationDetails,

        @Size(max = 5, message = "En fazla 5 metin kanıtı eklenebilir.")
        List<@Valid ClaimEvidenceTextRequest> evidences) {
}
