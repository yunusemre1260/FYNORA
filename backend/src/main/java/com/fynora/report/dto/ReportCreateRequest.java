package com.fynora.report.dto;

import com.fynora.report.entity.ItemReport;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/**
 * Yeni ilan oluşturma isteği.
 * İlan sahibi (reporter), ilan durumu ve yönetici rolleri istekten kabul edilmez;
 * her zaman sunucu tarafında belirlenir.
 */
public record ReportCreateRequest(
        @NotBlank(message = "Başlık boş bırakılamaz.")
        @Size(max = 200, message = "Başlık en fazla 200 karakter olabilir.")
        String title,

        @NotBlank(message = "Açıklama boş bırakılamaz.")
        @Size(max = 5000, message = "Açıklama en fazla 5000 karakter olabilir.")
        String description,

        @NotNull(message = "Kategori seçilmelidir.")
        Long categoryId,

        Long subCategoryId,

        @NotNull(message = "Rapor türü (LOST/FOUND) belirtilmelidir.")
        ItemReport.ReportType type,

        @NotNull(message = "Olay tarihi zorunludur.")
        Instant incidentAt,

        @NotBlank(message = "Konum boş bırakılamaz.")
        @Size(max = 255, message = "Konum en fazla 255 karakter olabilir.")
        String location,

        @Size(max = 100, message = "Marka en fazla 100 karakter olabilir.")
        String brand,

        @Size(max = 100, message = "Renk en fazla 100 karakter olabilir.")
        String color,

        @Size(max = 100, message = "Model en fazla 100 karakter olabilir.")
        String model,

        @Size(max = 2000, message = "Ayırt edici özellikler en fazla 2000 karakter olabilir.")
        String distinguishingFeatures,

        Long institutionId,

        ItemReport.HandoverMode handoverMode,

        String dropOffPlace,

        String ownerQuestion,

        /** Elden verilecek eşyada kimlik, kart, para veya değerli eşya olmadığının beyanı. */
        Boolean noValuables) {

    public ReportCreateRequest(String title, String description, Long categoryId, Long subCategoryId,
                               ItemReport.ReportType type, Instant incidentAt, String location, String brand,
                               String color, String model, String distinguishingFeatures, Long institutionId) {
        this(title, description, categoryId, subCategoryId, type, incidentAt, location, brand, color, model,
                distinguishingFeatures, institutionId, null, null, null, null);
    }
}
