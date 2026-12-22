package com.fynora.notification.controller;

import com.fynora.common.dto.ApiResponse;
import com.fynora.notification.dto.NotificationResponse;
import com.fynora.notification.dto.ReadAllResponse;
import com.fynora.notification.dto.UnreadCountResponse;
import com.fynora.notification.service.NotificationService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Oturum açmış kullanıcının kendi bildirim uç noktaları.
 * Tüm işlemler kullanıcının kendi bildirimleriyle sınırlıdır; başka kullanıcının bildirimine erişim engellenir.
 */
@RestController
@RequestMapping("/api/notifications")
public class NotificationController {

    private final NotificationService notificationService;

    public NotificationController(NotificationService notificationService) {
        this.notificationService = notificationService;
    }

    /** Kullanıcının bildirimleri (sayfalı, varsayılan olarak en yeni önce). */
    @GetMapping
    public ApiResponse<Page<NotificationResponse>> list(@PageableDefault(size = 20) Pageable pageable) {
        return ApiResponse.ok(notificationService.listMy(pageable));
    }

    @GetMapping("/unread-count")
    public ApiResponse<UnreadCountResponse> unreadCount() {
        return ApiResponse.ok(notificationService.unreadCount());
    }

    @PatchMapping("/{id}/read")
    public ApiResponse<NotificationResponse> markRead(@PathVariable Long id) {
        return ApiResponse.ok("Bildirim okundu olarak işaretlendi.", notificationService.markRead(id));
    }

    @PatchMapping("/read-all")
    public ApiResponse<ReadAllResponse> markAllRead() {
        return ApiResponse.ok("Tüm bildirimler okundu olarak işaretlendi.", notificationService.markAllRead());
    }
}
