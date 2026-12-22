package com.fynora.category.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fynora.category.dto.CategoryResponse;
import com.fynora.category.service.CategoryService;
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

@WebMvcTest(controllers = {CategoryController.class, AdminCategoryController.class})
@Import(SecurityConfig.class)
@TestPropertySource(properties = "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789")
class CategoryControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CategoryService categoryService;

    @Test
    void listCategories_isPublicAndReturnsTree() throws Exception {
        when(categoryService.listActiveTree()).thenReturn(List.of(
                new CategoryResponse(1L, "Elektronik", null, null, true, List.of())));

        mockMvc.perform(get("/api/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].name").value("Elektronik"));
    }

    @WithMockUser(roles = "SUPER_ADMIN")
    @Test
    void superAdmin_canCreateCategory() throws Exception {
        when(categoryService.create(any())).thenReturn(
                new CategoryResponse(5L, "Yeni", "açıklama", null, true, List.of()));

        mockMvc.perform(post("/api/admin/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Yeni\",\"description\":\"açıklama\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(5));
    }

    @WithMockUser(roles = "USER")
    @Test
    void regularUser_cannotCreateCategory_returns403WithStandardBody() throws Exception {
        mockMvc.perform(post("/api/admin/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Yeni\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @WithMockUser(roles = "INSTITUTION_MANAGER")
    @Test
    void institutionManager_cannotManageCategories_returns403() throws Exception {
        mockMvc.perform(patch("/api/admin/categories/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @WithMockUser(roles = "SUPER_ADMIN")
    @Test
    void superAdmin_canDeactivateCategory() throws Exception {
        when(categoryService.changeStatus(eq(1L), eq(false))).thenReturn(
                new CategoryResponse(1L, "Elektronik", null, null, false, List.of()));

        mockMvc.perform(patch("/api/admin/categories/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.active").value(false));
    }

    @WithMockUser(roles = "SUPER_ADMIN")
    @Test
    void createCategory_blankName_returns400() throws Exception {
        mockMvc.perform(post("/api/admin/categories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.name").exists());
    }
}
