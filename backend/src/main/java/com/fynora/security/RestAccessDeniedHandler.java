package com.fynora.security;

import tools.jackson.databind.ObjectMapper;
import com.fynora.common.dto.ErrorResponse;
import com.fynora.common.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;

/**
 * Kimlik doğrulaması yapılmış ancak yetkisi yetersiz isteklere, varsayılan boş/HTML
 * yanıt yerine standart {@link ErrorResponse} JSON'u döner (HTTP 403).
 */
public class RestAccessDeniedHandler implements AccessDeniedHandler {

    private final ObjectMapper objectMapper;

    public RestAccessDeniedHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response,
                       AccessDeniedException accessDeniedException) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        ErrorResponse errorResponse = ErrorResponse.of(
                ErrorCode.FORBIDDEN,
                "Bu işlem için yetkiniz bulunmuyor.",
                request.getRequestURI());
        objectMapper.writeValue(response.getOutputStream(), errorResponse);
    }
}
