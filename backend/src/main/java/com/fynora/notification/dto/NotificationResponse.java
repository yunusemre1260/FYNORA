package com.fynora.notification.dto;

import com.fynora.notification.entity.Notification;
import com.fynora.notification.entity.Notification.NotificationType;
import java.time.Instant;

/**
 * Kullanıcıya dönen bildirim özeti. Alıcının veya başka kullanıcıların kişisel bilgileri,
 * iletişim bilgileri ve hassas süreç verileri bu yanıtta yer almaz.
 */
public record NotificationResponse(
        Long id,
        NotificationType type,
        String title,
        String content,
        boolean read,
        Instant readAt,
        String referenceType,
        Long referenceId,
        Instant createdAt) {

    public static NotificationResponse of(Notification notification) {
        return new NotificationResponse(
                notification.getId(),
                notification.getType(),
                notification.getTitle(),
                notification.getContent(),
                notification.isRead(),
                notification.getReadAt(),
                notification.getReferenceType(),
                notification.getReferenceId(),
                notification.getCreatedAt());
    }
}
