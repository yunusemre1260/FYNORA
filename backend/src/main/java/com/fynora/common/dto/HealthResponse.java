package com.fynora.common.dto;

/**
 * {@code GET /api/health} yanıt gövdesi.
 */
public record HealthResponse(String status, String application) {

    public static final String STATUS_UP = "UP";

    public static HealthResponse up() {
        return new HealthResponse(STATUS_UP, "fynora-backend");
    }
}
