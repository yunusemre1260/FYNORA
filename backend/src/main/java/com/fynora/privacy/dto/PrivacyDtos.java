package com.fynora.privacy.dto;

import com.fynora.privacy.entity.PrivacyRequest;
import com.fynora.privacy.entity.PrivacyRequest.RequestStatus;
import com.fynora.privacy.entity.PrivacyRequest.RequestType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

/** KVKK uç noktalarının istek ve yanıt gövdeleri. */
public final class PrivacyDtos {

    /** Aydınlatma metni sürümü, yayımlandığı tarihtir. */
    public static final String VERSION_PATTERN = "\\d{4}-\\d{2}-\\d{2}(\\.\\d{1,2})?";

    private PrivacyDtos() {
    }

    public record NoticeRequest(
            @NotBlank(message = "Metin sürümü gereklidir.")
            @Pattern(regexp = VERSION_PATTERN, message = "Metin sürümü geçersiz.")
            String version) {
    }

    public record CreateRequest(
            @NotNull(message = "Başvuru türünü seçin.")
            RequestType type,
            @NotBlank(message = "Talebinizi kısaca açıklayın.")
            @Size(max = 2000, message = "Açıklama en fazla 2000 karakter olabilir.")
            String message) {
    }

    public record AnswerRequest(
            @NotNull(message = "Kabul veya ret seçin.")
            Boolean accepted,
            @NotBlank(message = "Yanıt boş bırakılamaz; ret kararında gerekçe yazılmalıdır.")
            @Size(max = 4000, message = "Yanıt en fazla 4000 karakter olabilir.")
            String answer) {
    }

    public record DeleteAccountRequest(
            @NotBlank(message = "Şifrenizi yazın.")
            @Size(max = 72, message = "Şifre en fazla 72 karakter olabilir.")
            String password) {
    }

    /** Başvuranın kendi başvurusu. */
    public record RequestResponse(Long id, RequestType type, String message, RequestStatus status, Instant createdAt,
                                  Instant dueAt, String answer, Instant answeredAt) {
        public static RequestResponse of(PrivacyRequest request) {
            return new RequestResponse(request.getId(), request.getType(), request.getMessage(), request.getStatus(),
                    request.getCreatedAt(), request.getDueAt(), request.getAnswer(), request.getAnsweredAt());
        }
    }

    /** Yalnızca SUPER_ADMIN; yanıt verebilmek için başvuranın kimliği yer alır. */
    public record AdminRequestResponse(RequestResponse request, Long userId, String fullName, String email) {
        public static AdminRequestResponse of(PrivacyRequest request) {
            return new AdminRequestResponse(RequestResponse.of(request), request.getUser().getId(),
                    request.getUser().getFullName(), request.getUser().getEmail());
        }
    }

    public record PrivacyOverview(String noticeVersion, Instant noticeShownAt, List<RequestResponse> requests) {
    }
}
