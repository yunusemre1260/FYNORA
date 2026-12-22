package com.fynora.notification.entity;

import com.fynora.common.entity.BaseEntity;
import com.fynora.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Bir kullanıcıya gönderilecek/gönderilen sistem bildirimi.
 * İlgili varlığa, genel amaçlı {@code referenceType} + {@code referenceId} çiftiyle bağlanır.
 */
@Entity
@Table(name = "notifications", indexes = {
        @Index(name = "ix_notifications_recipient_created", columnList = "recipient_id, created_at"),
        @Index(name = "ix_notifications_recipient_is_read", columnList = "recipient_id, is_read")
})
public class Notification extends BaseEntity {

    /** Bildirimin türü. */
    public enum NotificationType {
        MATCH_SUGGESTED, CLAIM_SUBMITTED, CLAIM_CREATED, CLAIM_APPROVED, CLAIM_REJECTED, CLAIM_CANCELLED,
        HANDOVER_COMPLETED, CLAIM_COMPLETED, SYSTEM
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recipient_id", nullable = false)
    private User recipient;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private NotificationType type;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "text")
    private String content;

    /**
     * Okunma durumu. Alan adı Spring Data'nın türetilmiş sorgu çözümlemesinde
     * property adı olarak kullanıldığı için {@code isRead} biçimindedir
     * (ör. {@code findByRecipientIdAndIsReadFalse}); veritabanı kolonu
     * {@code is_read} olarak kalır.
     */
    @Column(name = "is_read", nullable = false)
    private boolean isRead = false;

    private Instant readAt;

    /** İlgili varlığın türü (ör. "ItemReport", "OwnershipClaim"). */
    @Column(name = "reference_type", length = 50)
    private String referenceType;

    /** İlgili varlığın kimliği. */
    @Column(name = "reference_id")
    private Long referenceId;

    public Notification() {
    }

    public User getRecipient() {
        return recipient;
    }

    public void setRecipient(User recipient) {
        this.recipient = recipient;
    }

    public NotificationType getType() {
        return type;
    }

    public void setType(NotificationType type) {
        this.type = type;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public boolean isRead() {
        return isRead;
    }

    public void setRead(boolean isRead) {
        this.isRead = isRead;
    }

    public Instant getReadAt() {
        return readAt;
    }

    public void setReadAt(Instant readAt) {
        this.readAt = readAt;
    }

    public String getReferenceType() {
        return referenceType;
    }

    public void setReferenceType(String referenceType) {
        this.referenceType = referenceType;
    }

    public Long getReferenceId() {
        return referenceId;
    }

    public void setReferenceId(Long referenceId) {
        this.referenceId = referenceId;
    }
}
