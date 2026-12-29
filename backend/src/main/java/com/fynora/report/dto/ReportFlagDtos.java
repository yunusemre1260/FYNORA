package com.fynora.report.dto;

import com.fynora.report.entity.ReportFlag;
import com.fynora.report.entity.ReportFlag.FlagReason;
import com.fynora.report.entity.ReportFlag.FlagStatus;
import jakarta.validation.constraints.NotNull;
import java.time.Instant;

/** İlan bildirme isteği ve yönetici yanıtları. Serbest metin alınmaz; yeni kişisel veri toplanmasın. */
public final class ReportFlagDtos {

    private ReportFlagDtos() {
    }

    public record FlagRequest(@NotNull(message = "Bir sebep seçin.") FlagReason reason) {
    }

    /** Yalnızca ilanı yönetebilen yöneticiye döner. */
    public record FlagResponse(FlagReason reason, FlagStatus status, String flaggedBy, boolean counted,
                               Instant createdAt) {

        public static FlagResponse of(ReportFlag flag) {
            return new FlagResponse(flag.getReason(), flag.getStatus(), flag.getUser().getFullName(),
                    flag.isCounted(), flag.getCreatedAt());
        }
    }

    public record FlaggedReportResponse(ReportSummaryResponse report, long flagCount) {
    }
}
