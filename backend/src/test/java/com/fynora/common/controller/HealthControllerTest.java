package com.fynora.common.controller;

import com.fynora.security.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * /api/health endpoint'i ve varsayılan güvenlik davranışının testi.
 */
@WebMvcTest(HealthController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789")
class HealthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void health_isPubliclyAccessible_andReturnsUp() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.status").value("UP"))
                .andExpect(jsonPath("$.data.application").value("fynora-backend"))
                .andExpect(jsonPath("$.timestamp").exists());
    }

    @Test
    void health_postMethod_withoutToken_isUnauthorized() throws Exception {
        // /api/health yalnızca GET için herkese açıktır; stateless JWT mimarisinde
        // CSRF koruması kapalıdır, kimlik doğrulaması olmayan POST 401 döner.
        mockMvc.perform(post("/api/health"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void unprotectedRequest_toOtherPaths_requiresAuthentication() throws Exception {
        // Kimlik doğrulaması olmadan /api/health dışındaki yollar 401 dönmelidir.
        mockMvc.perform(get("/api/some-protected-resource"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }
}

