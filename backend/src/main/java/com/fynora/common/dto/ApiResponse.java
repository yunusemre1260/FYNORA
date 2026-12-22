package com.fynora.common.dto;

import java.time.Instant;

/**
 * Tüm başarılı API yanıtları için standart sarmalayıcı.
 *
 * <pre>{@code
 * {
 *   "success": true,
 *   "message": "...",
 *   "data": { ... },
 *   "timestamp": "2026-12-19T10:15:30Z"
 * }
 * }</pre>
 *
 * @param <T> yanıt gövdesinde taşınan verinin türü
 */
public record ApiResponse<T>(boolean success, String message, T data, Instant timestamp) {

    public static ApiResponse<Void> ok() {
        return new ApiResponse<>(true, null, null, Instant.now());
    }

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, null, data, Instant.now());
    }

    public static <T> ApiResponse<T> ok(String message, T data) {
        return new ApiResponse<>(true, message, data, Instant.now());
    }
}
