package com.fynora.notification.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fynora.common.exception.ApiException;
import com.fynora.notification.dto.NotificationResponse;
import com.fynora.notification.dto.ReadAllResponse;
import com.fynora.notification.dto.UnreadCountResponse;
import com.fynora.notification.entity.Notification.NotificationType;
import com.fynora.notification.service.NotificationService;
import com.fynora.security.SecurityConfig;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = NotificationController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789")
class NotificationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private NotificationService notificationService;

    @Test
    void listNotifications_withoutAuthentication_returns401() throws Exception {
        mockMvc.perform(get("/api/notifications"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @WithMockUser(roles = "USER")
    @Test
    void listNotifications_returnsOwnPageWithoutSensitiveFields() throws Exception {
        when(notificationService.listMy(any(Pageable.class))).thenReturn(new PageImpl<>(List.of(
                new NotificationResponse(100L, NotificationType.CLAIM_APPROVED, "Sahiplik talebiniz onaylandı",
                        "Sahiplik talebiniz onaylandı. Teslim henüz tamamlanmadı; ...",
                        false, null, "OwnershipClaim", 50L, Instant.parse("2026-12-01T10:00:00Z")))));

        mockMvc.perform(get("/api/notifications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].id").value(100))
                .andExpect(jsonPath("$.data.content[0].type").value("CLAIM_APPROVED"))
                .andExpect(jsonPath("$.data.content[0].read").value(false))
                .andExpect(jsonPath("$.data.content[0].referenceType").value("OwnershipClaim"))
                .andExpect(jsonPath("$.data.content[0].referenceId").value(50))
                .andExpect(jsonPath("$.data.content[0].recipient").doesNotExist())
                .andExpect(jsonPath("$.data.content[0].email").doesNotExist())
                .andExpect(jsonPath("$.data.content[0].passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data.content[0].verificationDetails").doesNotExist())
                .andExpect(jsonPath("$.data.content[0].confirmationCode").doesNotExist());
    }

    @WithMockUser(roles = "USER")
    @Test
    void unreadCount_returnsCount() throws Exception {
        when(notificationService.unreadCount()).thenReturn(new UnreadCountResponse(5L));

        mockMvc.perform(get("/api/notifications/unread-count"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.unreadCount").value(5));
    }

    @WithMockUser(roles = "USER")
    @Test
    void markRead_returnsUpdatedNotification() throws Exception {
        when(notificationService.markRead(100L)).thenReturn(new NotificationResponse(100L, NotificationType.SYSTEM,
                "Başlık", "İçerik", true, Instant.parse("2026-12-01T11:00:00Z"), null, null,
                Instant.parse("2026-12-01T10:00:00Z")));

        mockMvc.perform(patch("/api/notifications/100/read"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.read").value(true))
                .andExpect(jsonPath("$.data.readAt").exists());
    }

    @WithMockUser(roles = "USER")
    @Test
    void markAllRead_returnsUpdatedCount() throws Exception {
        when(notificationService.markAllRead()).thenReturn(new ReadAllResponse(3));

        mockMvc.perform(patch("/api/notifications/read-all"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.updatedCount").value(3));
    }

    @WithMockUser(roles = "USER")
    @Test
    void listNotifications_unsupportedSortField_returns400() throws Exception {
        when(notificationService.listMy(any(Pageable.class)))
                .thenThrow(ApiException.badRequest("Geçersiz sıralama alanı: content"));

        mockMvc.perform(get("/api/notifications").param("sort", "content"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }
}
