package com.fynora.report.dto;

import com.fynora.report.entity.ItemPrivateDetail;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ReportPhoto;
import java.util.List;

/**
 * İlan sahibine ve yetkili yöneticilere dönen genişletilmiş detay:
 * herkese açık detay + gizli sahiplik kanıtları + modereasyon notu.
 */
public record MyReportDetailResponse(
        ReportDetailResponse details,
        PrivateDetailResponse privateDetails,
        String moderationNote) {

    public static MyReportDetailResponse of(ItemReport report, List<ReportPhoto> photos) {
        List<PhotoResponse> photoResponses = photos.stream().map(PhotoResponse::of).toList();
        return new MyReportDetailResponse(
                ReportDetailResponse.ofPrivileged(report, photoResponses),
                PrivateDetailResponse.of(report.getPrivateDetail()),
                report.getModerationNote());
    }

    /** Gizli sahiplik doğrulama detayları; yalnızca sahibi/yetkili personel görür. */
    public record PrivateDetailResponse(String secretDetails, String verificationHint) {
        static PrivateDetailResponse of(ItemPrivateDetail detail) {
            if (detail == null) {
                return null;
            }
            return new PrivateDetailResponse(detail.getSecretDetails(), detail.getVerificationHint());
        }
    }
}
