package com.fynora.notification.service;

/**
 * Bildirim kaydı oluşturulamadığında fırlatılan istisna. Olay türü ve referans bilgisini (hassas
 * kullanıcı verisi olmadan) taşır; ana iş transaction'ı bu istisna ile rollback olur ve çağıran
 * katmanlar (ör. eşleştirme dispatcher'ı) hatanın bildirim kaynaklı olduğunu ayırt edip loglayabilir.
 */
public class NotificationCreationException extends RuntimeException {

    private final String notificationType;
    private final String referenceType;
    private final Long referenceId;

    public NotificationCreationException(String notificationType, String referenceType, Long referenceId,
                                         Throwable cause) {
        super("Bildirim oluşturulamadı (type=" + notificationType + ", referenceType=" + referenceType
                + ", referenceId=" + referenceId + ")", cause);
        this.notificationType = notificationType;
        this.referenceType = referenceType;
        this.referenceId = referenceId;
    }

    public String getNotificationType() {
        return notificationType;
    }

    public String getReferenceType() {
        return referenceType;
    }

    public Long getReferenceId() {
        return referenceId;
    }
}
