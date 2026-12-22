package com.fynora.security;

import com.fynora.user.entity.User;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.util.ReflectionTestUtils;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * JWT güvenlik zincirinin uçtan uca testi (veritabanı bağlantısı olmadan):
 * token olmadan korumalı erişim, geçerli/geçersiz token davranışı ve
 * rol talebinin {@code ROLE_*} yetkisine dönüşümü.
 */
@WebMvcTest(controllers = ProtectedTestController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789")
class JwtAuthenticationIntegrationTest {

    private static final String TEST_SECRET = "test-jwt-secret-key-for-fynora-tests-0123456789";

    @Autowired
    private MockMvc mockMvc;

    private final JwtService jwtService =
            new JwtService(new JwtProperties(TEST_SECRET, Duration.ofMinutes(60)));

    @Test
    void protectedEndpoint_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/test/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void adminEndpoint_withUserToken_returns403WithStandardErrorBody() throws Exception {
        String token = jwtService.generateAccessToken(user(7L, User.GlobalRole.USER));

        mockMvc.perform(get("/api/admin/users").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andExpect(jsonPath("$.message").value("Bu işlem için yetkiniz bulunmuyor."))
                .andExpect(jsonPath("$.path").value("/api/admin/users"));
    }

    @Test
    void adminEndpoint_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/admin/users"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void protectedEndpoint_withValidUserToken_returnsPrincipalAndAuthority() throws Exception {
        String token = jwtService.generateAccessToken(user(7L, User.GlobalRole.USER));

        mockMvc.perform(get("/api/test/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("7"))
                .andExpect(jsonPath("$.data.authorities", hasItem("ROLE_USER")));
    }

    @Test
    void protectedEndpoint_withSuperAdminToken_getsSuperAdminAuthority() throws Exception {
        String token = jwtService.generateAccessToken(user(1L, User.GlobalRole.SUPER_ADMIN));

        mockMvc.perform(get("/api/test/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.authorities", hasItem("ROLE_SUPER_ADMIN")));
    }

    @Test
    void protectedEndpoint_withTamperedToken_returns401() throws Exception {
        String token = jwtService.generateAccessToken(user(7L, User.GlobalRole.USER));
        String tampered = token.substring(0, token.length() - 4) + "AAAA";

        mockMvc.perform(get("/api/test/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + tampered))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedEndpoint_withGarbageToken_returns401() throws Exception {
        mockMvc.perform(get("/api/test/me").header(HttpHeaders.AUTHORIZATION, "Bearer bu-bir-token-degil"))
                .andExpect(status().isUnauthorized());
    }

    private static User user(long id, User.GlobalRole role) {
        User user = new User();
        user.setEmail("ali@example.com");
        user.setFullName("Ali Veli");
        user.setGlobalRole(role);
        user.setStatus(User.UserStatus.ACTIVE);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
