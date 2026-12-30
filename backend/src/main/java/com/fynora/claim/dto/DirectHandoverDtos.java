package com.fynora.claim.dto;

import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.report.entity.ItemReport.HandoverMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/** Bulan kişi ile eşya sahibi arasındaki teslimin istek ve yanıtları. İki tarafın da adı ve iletişim bilgisi yoktur. */
public final class DirectHandoverDtos {

    private DirectHandoverDtos() {
    }

    /** @param code yalnızca eşya sahibine döner; bulan kişi teslim sırasında sahibinden öğrenir */
    public record MeetingResponse(String place, Instant meetingAt, boolean proposedByMe, boolean accepted,
                                  String code) {
    }

    /** @param dropOffPlace yalnızca sahiplik kabul edildikten sonra dolu döner */
    public record DirectInfo(HandoverMode mode, String question, String dropOffPlace, MeetingResponse meeting,
                             boolean problemReported) {
    }

    /** Bulan kişinin gördüğü cevap. Kabul edilmeyen kişinin yazdıkları karardan sonra gösterilmez. */
    public record FinderClaimResponse(Long id, ClaimStatus status, String lostInfo, String answer, Instant createdAt,
                                      MeetingResponse meeting, boolean problemReported) {
    }

    /** Yönetici için: buluşma ve tarafların bildirdiği sorunlar. */
    public record AdminDirectInfo(HandoverMode mode, String question, String dropOffPlace, String place,
                                  Instant meetingAt, boolean accepted, String finderProblem, String claimantProblem) {
    }

    /** Hem öneri hem kabul için: kabul eden taraf ekranda gördüğü yer ve saati geri gönderir. */
    public record MeetingRequest(
            @NotBlank(message = "Buluşma yerini seçin.") @Size(max = 100) String place,
            @NotNull(message = "Buluşma saatini seçin.") Instant meetingAt) {
    }

    public record DropOffRequest(
            @NotBlank(message = "Eşyayı nereye bıraktığınızı yazın.")
            @Size(max = 200, message = "Yer bilgisi en fazla 200 karakter olabilir.") String place) {
    }

    public record CodeRequest(
            @NotNull(message = "Kodu yazın.") @Pattern(regexp = "\\d{4}", message = "Kod 4 rakamdan oluşur.")
            String code) {
    }

    public record ProblemRequest(
            @NotBlank(message = "Sorunu kısaca yazın.")
            @Size(max = 500, message = "Açıklama en fazla 500 karakter olabilir.") String note) {
    }
}
