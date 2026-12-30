package com.fynora.report.dto;

import com.fynora.category.entity.Category;
import com.fynora.institution.entity.Institution;
import com.fynora.report.entity.ItemReport;
import java.time.Instant;
import java.util.List;

/**
 * Herkese açık ilan detayı. İlan sahibinin e-postası/telefonu, şifre özeti,
 * gizli doğrulama detayları ve modereasyon notları bu yanıtta kesinlikle yer almaz.
 *
 * <p>{@code distinguishingFeatures} sahiplik doğrulamasında kullanıldığı için hassastır: {@link #of} ile
 * üretilen herkese açık yanıtta daima {@code null}'dır; yalnızca {@link #ofPrivileged} ile (ilan sahibi ve
 * yetkili yönetici) doldurulur.</p>
 */
public record ReportDetailResponse(
        Long id,
        ItemReport.ReportType type,
        String title,
        String description,
        Long categoryId,
        String categoryName,
        Long subCategoryId,
        String subCategoryName,
        Long institutionId,
        String institutionName,
        String brand,
        String color,
        String model,
        String distinguishingFeatures,
        String location,
        Instant incidentAt,
        ItemReport.ReportStatus status,
        Instant createdAt,
        Instant updatedAt,
        Instant publishedAt,
        List<PhotoResponse> photos,
        /** Yalnızca kurumsuz buluntu ilanında dolu; bırakılan yer burada dönmez. */
        ItemReport.HandoverMode handoverMode,
        String ownerQuestion) {

    public ReportDetailResponse(Long id, ItemReport.ReportType type, String title, String description, Long categoryId,
                                String categoryName, Long subCategoryId, String subCategoryName, Long institutionId,
                                String institutionName, String brand, String color, String model,
                                String distinguishingFeatures, String location, Instant incidentAt,
                                ItemReport.ReportStatus status, Instant createdAt, Instant updatedAt,
                                Instant publishedAt, List<PhotoResponse> photos) {
        this(id, type, title, description, categoryId, categoryName, subCategoryId, subCategoryName, institutionId,
                institutionName, brand, color, model, distinguishingFeatures, location, incidentAt, status, createdAt,
                updatedAt, publishedAt, photos, null, null);
    }

    /** Herkese açık yanıt: ayırt edici özellikleri içermez. */
    public static ReportDetailResponse of(ItemReport report, List<PhotoResponse> photos) {
        return build(report, photos, null);
    }

    /** Yalnızca ilan sahibi ve yetkili yönetici için: ayırt edici özellikler dahil. */
    public static ReportDetailResponse ofPrivileged(ItemReport report, List<PhotoResponse> photos) {
        return build(report, photos, report.getDistinguishingFeatures());
    }

    private static ReportDetailResponse build(ItemReport report, List<PhotoResponse> photos,
                                              String distinguishingFeatures) {
        Category category = report.getCategory();
        Category subCategory = report.getSubCategory();
        Institution institution = report.getInstitution();
        return new ReportDetailResponse(
                report.getId(),
                report.getType(),
                report.getTitle(),
                report.getDescription(),
                category != null ? category.getId() : null,
                category != null ? category.getName() : null,
                subCategory != null ? subCategory.getId() : null,
                subCategory != null ? subCategory.getName() : null,
                institution != null ? institution.getId() : null,
                institution != null ? institution.getName() : null,
                report.getBrand(),
                report.getColor(),
                report.getModel(),
                distinguishingFeatures,
                report.getLocation(),
                report.getIncidentAt(),
                report.getStatus(),
                report.getCreatedAt(),
                report.getUpdatedAt(),
                report.getPublishedAt(),
                photos,
                report.getHandoverMode(),
                report.getOwnerQuestion());
    }
}
