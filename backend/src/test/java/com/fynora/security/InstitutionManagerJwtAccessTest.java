package com.fynora.security;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fynora.institution.service.InstitutionAccessService;
import com.fynora.user.entity.User;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Kurum yöneticisinin GERÇEK token ile (rolü elle verilmeden) yönetim uçlarına erişebildiğini doğrular.
 */
@WebMvcTest(controllers = ProtectedTestController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789")
class InstitutionManagerJwtAccessTest {

    private static final String TEST_SECRET = "test-jwt-secret-key-for-fynora-tests-0123456789";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private InstitutionAccessService institutionAccessService;

    private final JwtService jwtService = new JwtService(new JwtProperties(TEST_SECRET, Duration.ofMinutes(60)));

    @Test
    void manager_getsManagerAuthority_andPassesAdminGate() throws Exception {
        when(institutionAccessService.hasAnyManagerRole(7L)).thenReturn(true);

        mockMvc.perform(get("/api/test/me").header(HttpHeaders.AUTHORIZATION, bearer(7L)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.authorities", hasItem("ROLE_INSTITUTION_MANAGER")));
        // Güvenlik kapısı geçilir; bu test diliminde controller olmadığı için 404 beklenir (403 değil).
        mockMvc.perform(get("/api/admin/claims").header(HttpHeaders.AUTHORIZATION, bearer(7L)))
                .andExpect(status().isNotFound());
    }

    @Test
    void manager_cannotAccessCentralCategoryManagement() throws Exception {
        when(institutionAccessService.hasAnyManagerRole(7L)).thenReturn(true);

        mockMvc.perform(get("/api/admin/categories").header(HttpHeaders.AUTHORIZATION, bearer(7L)))
                .andExpect(status().isForbidden());
    }

    @Test
    void ordinaryUser_isStillForbidden() throws Exception {
        when(institutionAccessService.hasAnyManagerRole(8L)).thenReturn(false);

        mockMvc.perform(get("/api/test/me").header(HttpHeaders.AUTHORIZATION, bearer(8L)))
                .andExpect(jsonPath("$.data.authorities", not(hasItem("ROLE_INSTITUTION_MANAGER"))));
        mockMvc.perform(get("/api/admin/claims").header(HttpHeaders.AUTHORIZATION, bearer(8L)))
                .andExpect(status().isForbidden());
    }

    private String bearer(Long userId) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", userId);
        user.setEmail("user" + userId + "@example.com");
        user.setGlobalRole(User.GlobalRole.USER);
        return "Bearer " + jwtService.generateAccessToken(user);
    }
}
