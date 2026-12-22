package com.fynora.common.controller;

import com.fynora.common.dto.ApiResponse;
import com.fynora.common.dto.HealthResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Basit sağlık kontrolü endpoint'i. Veritabanı durumundan bağımsız olarak
 * uygulamanın ayakta olduğunu doğrulamak için kullanılır.
 */
@RestController
@RequestMapping("/api/health")
public class HealthController {

    @GetMapping
    public ApiResponse<HealthResponse> health() {
        return ApiResponse.ok(HealthResponse.up());
    }
}
