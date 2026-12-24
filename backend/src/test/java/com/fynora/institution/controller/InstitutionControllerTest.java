package com.fynora.institution.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fynora.institution.dto.AdminInstitutionResponse;
import com.fynora.institution.dto.InstitutionOptionResponse;
import com.fynora.institution.service.InstitutionService;
import com.fynora.security.SecurityConfig;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {InstitutionController.class, AdminInstitutionController.class})
@Import(SecurityConfig.class)
@TestPropertySource(properties = "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789")
class InstitutionControllerTest {

    private static final String VALID_BODY = "{\"name\":\"Tarsus\",\"code\":\"tarsus\"}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private InstitutionService institutionService;

    @Test
    void publicList_isOpenAndExposesOnlyIdAndName() throws Exception {
        when(institutionService.listActive()).thenReturn(List.of(new InstitutionOptionResponse(1L, "Tarsus")));

        mockMvc.perform(get("/api/institutions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].name").value("Tarsus"))
                .andExpect(jsonPath("$.data[0].contactEmail").doesNotExist());
    }

    @WithMockUser(roles = "SUPER_ADMIN")
    @Test
    void superAdmin_canCreateInstitution() throws Exception {
        when(institutionService.create(any())).thenReturn(
                new AdminInstitutionResponse(1L, "Tarsus", "tarsus", null, null, true, List.of()));

        mockMvc.perform(post("/api/admin/institutions")
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(1));
    }

    @WithMockUser(roles = "SUPER_ADMIN")
    @Test
    void invalidCode_isRejected() throws Exception {
        mockMvc.perform(post("/api/admin/institutions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Tarsus\",\"code\":\"kod bosluklu\"}"))
                .andExpect(status().isBadRequest());
        verify(institutionService, never()).create(any());
    }

    @WithMockUser(roles = "INSTITUTION_MANAGER")
    @Test
    void institutionManager_cannotAssignManagers() throws Exception {
        mockMvc.perform(post("/api/admin/institutions/1/managers")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"email\":\"a@example.com\"}"))
                .andExpect(status().isForbidden());
        verify(institutionService, never()).assignManager(any(), any());
    }

    @Test
    void anonymous_cannotListAdminInstitutions() throws Exception {
        mockMvc.perform(get("/api/admin/institutions")).andExpect(status().isUnauthorized());
    }
}
