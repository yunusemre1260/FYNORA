package com.fynora.security;

import com.fynora.common.dto.ApiResponse;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Yalnızca test amaçlı: korumalı bir endpoint üzerinden JWT güvenlik zincirinin
 * (token yok / geçerli token / geçersiz token) uçtan uca doğrulanmasını sağlar.
 * Ana kaynaklarda değildir; {@code JwtAuthenticationIntegrationTest} ile kullanılır.
 */
@RestController
public class ProtectedTestController {

    @GetMapping("/api/test/me")
    public ApiResponse<Map<String, Object>> me(Authentication authentication) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("name", authentication.getName());
        body.put("authorities", authentication.getAuthorities().stream().map(Object::toString).toList());
        return ApiResponse.ok(body);
    }
}
