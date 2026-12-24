package com.fynora.institution.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Kurum oluşturma/güncelleme isteği (yalnızca SUPER_ADMIN). */
public record InstitutionRequest(
        @NotBlank(message = "Kurum adı boş bırakılamaz.")
        @Size(max = 200, message = "Kurum adı en fazla 200 karakter olabilir.")
        String name,

        @NotBlank(message = "Kurum kodu boş bırakılamaz.")
        @Pattern(regexp = "\\s*[A-Za-z0-9-]{2,50}\\s*",
                message = "Kurum kodu 2-50 karakter olmalı; yalnızca İngilizce harf, rakam ve tire içerebilir.")
        String code,

        @Email(message = "Geçerli bir iletişim e-postası giriniz.")
        @Size(max = 255, message = "İletişim e-postası en fazla 255 karakter olabilir.")
        String contactEmail,

        /** Eşyaların teslim alındığı yer ve saatler; yalnızca talebi onaylanan kişiye gösterilir. */
        @Size(max = 500, message = "Teslim noktası en fazla 500 karakter olabilir.")
        String address) {
}
