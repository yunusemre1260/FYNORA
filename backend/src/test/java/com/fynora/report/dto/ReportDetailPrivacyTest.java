package com.fynora.report.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.fynora.report.entity.ItemReport;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Ayırt edici özelliklerin yalnızca sahip/yönetici yanıtında yer aldığını doğrular. */
class ReportDetailPrivacyTest {

    private static final String SECRET = "İç dikişi kırmızı";

    @Test
    void publicDetail_hidesDistinguishingFeatures() {
        ReportDetailResponse response = ReportDetailResponse.of(report(), List.of());

        assertThat(response.distinguishingFeatures()).isNull();
        assertThat(response.toString()).doesNotContain(SECRET);
        assertThat(response.title()).isEqualTo("Bulunan cüzdan");
    }

    @Test
    void ownerAndManagerDetail_includesDistinguishingFeatures() {
        MyReportDetailResponse response = MyReportDetailResponse.of(report(), List.of());

        assertThat(response.details().distinguishingFeatures()).isEqualTo(SECRET);
    }

    private static ItemReport report() {
        ItemReport report = new ItemReport();
        report.setType(ItemReport.ReportType.FOUND);
        report.setStatus(ItemReport.ReportStatus.PUBLISHED);
        report.setTitle("Bulunan cüzdan");
        report.setDescription("Kütüphanede bulundu.");
        report.setDistinguishingFeatures(SECRET);
        return report;
    }
}
