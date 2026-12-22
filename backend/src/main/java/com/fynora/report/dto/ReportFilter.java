package com.fynora.report.dto;

import com.fynora.report.entity.ItemReport;
import java.time.Instant;

/**
 * Herkese açık ilan arama filtreleri. Tüm alanlar opsiyoneldir.
 */
public record ReportFilter(
        ItemReport.ReportType type,
        Long categoryId,
        Long subCategoryId,
        Long institutionId,
        String location,
        String brand,
        String color,
        Instant incidentFrom,
        Instant incidentTo,
        ItemReport.ReportStatus status,
        String q) {
}
