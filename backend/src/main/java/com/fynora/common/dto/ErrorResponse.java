package com.fynora.common.dto;

import com.fynora.common.exception.ErrorCode;
import java.time.Instant;
import java.util.Map;

/**
 * Tüm hata yanıtları için standart gövde.
 *
 * <pre>{@code
 * {
 *   "success": false,
 *   "code": "VALIDATION_ERROR",
 *   "message": "İstek doğrulaması başarısız.",
 *   "fieldErrors": { "email": "geçerli bir e-posta giriniz" },
 *   "path": "/api/...",
 *   "timestamp": "2026-12-19T10:15:30Z"
 * }
 * }</pre>
 *
 * @param fieldErrors alan bazlı doğrulama hataları; yoksa {@code null}
 */
public record ErrorResponse(
        boolean success,
        String code,
        String message,
        Map<String, String> fieldErrors,
        String path,
        Instant timestamp) {

    public static ErrorResponse of(ErrorCode errorCode, String message, String path) {
        return new ErrorResponse(false, errorCode.name(), message, null, path, Instant.now());
    }

    public static ErrorResponse of(ErrorCode errorCode, String message, Map<String, String> fieldErrors, String path) {
        return new ErrorResponse(false, errorCode.name(), message, fieldErrors, path, Instant.now());
    }
}
