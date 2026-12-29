package com.fynora.report.dto;

import com.fynora.category.entity.Category;
import com.fynora.institution.entity.Institution;
import com.fynora.report.entity.ItemReport;
import java.time.Instant;

/**
 * Herkese açık ilan listesi öğesi. Yalnızca güvenli alanlar içerir; gizli detay,
 * ilan sahibinin kişisel bilgileri veya modereasyon notu içermez.
 */
public record ReportSummaryResponse(
        Long id,
        ItemReport.ReportType type,
        String title,
        Long categoryId,
        String categoryName,
        Long subCategoryId,
        String subCategoryName,
        Long institutionId,
        String institutionName,
        String brand,
        String color,
        String location,
        Instant incidentAt,
        ItemReport.ReportStatus status,
        Instant createdAt,
        Instant publishedAt,
        /** Bulanık önizleme; yalnızca herkese açık listede doldurulur. */
        String previewImage) {

    public static ReportSummaryResponse of(ItemReport report) {
        Category category = report.getCategory();
        Category subCategory = report.getSubCategory();
        Institution institution = report.getInstitution();
        return new ReportSummaryResponse(
                report.getId(),
                report.getType(),
                report.getTitle(),
                category != null ? category.getId() : null,
                category != null ? category.getName() : null,
                subCategory != null ? subCategory.getId() : null,
                subCategory != null ? subCategory.getName() : null,
                institution != null ? institution.getId() : null,
                institution != null ? institution.getName() : null,
                report.getBrand(),
                report.getColor(),
                report.getLocation(),
                report.getIncidentAt(),
                report.getStatus(),
                report.getCreatedAt(),
                report.getPublishedAt(),
                null);
    }

    public ReportSummaryResponse withPreviewImage(String preview) {
        return new ReportSummaryResponse(id, type, title, categoryId, categoryName, subCategoryId, subCategoryName,
                institutionId, institutionName, brand, color, location, incidentAt, status, createdAt, publishedAt,
                preview);
    }
}
