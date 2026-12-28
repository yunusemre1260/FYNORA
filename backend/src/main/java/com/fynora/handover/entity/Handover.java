package com.fynora.handover.entity;

import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.common.entity.BaseEntity;
import com.fynora.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Eşyanın teslim edildiği işlemin kaydı. Onaylanmış bir sahiplik talebinden
 * sonra, kurum yetkilisi kontrolünde oluşturulur.
 */
@Entity
@Table(name = "handovers")
public class Handover extends BaseEntity {

    /** Teslim işleminin durumu. */
    public enum HandoverStatus {
        COMPLETED, CANCELLED
    }

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "claim_id", nullable = false, unique = true)
    private OwnershipClaim claim;

    /** Teslimatı yapan yetkili kullanıcı (personel/yönetici). */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "performed_by", nullable = false)
    private User performedBy;

    /** Eşyayı teslim alan kullanıcı (talep sahibi). */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "received_by", nullable = false)
    private User receivedBy;

    @Column(name = "handed_over_at", nullable = false)
    private Instant handedOverAt;

    /** Teslimatın fiziksel onayı için kullanılan tek kullanımlık kod. */
    @Column(length = 64)
    private String confirmationCode;

    @Column(columnDefinition = "text")
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private HandoverStatus status;

    /**
     * Yalnızca teslim alan kişi hesabını silerse doldurulur; teslimin kime yapıldığı ispatlanabilsin diye saklama
     * süresi boyunca kalır. Erişimi sınırlıdır: hiçbir API yanıtında dönmez.
     */
    @Column(name = "received_by_name", length = 150)
    private String receivedByName;

    public Handover() {
    }

    public String getReceivedByName() {
        return receivedByName;
    }

    public void setReceivedByName(String receivedByName) {
        this.receivedByName = receivedByName;
    }

    public OwnershipClaim getClaim() {
        return claim;
    }

    public void setClaim(OwnershipClaim claim) {
        this.claim = claim;
    }

    public User getPerformedBy() {
        return performedBy;
    }

    public void setPerformedBy(User performedBy) {
        this.performedBy = performedBy;
    }

    public User getReceivedBy() {
        return receivedBy;
    }

    public void setReceivedBy(User receivedBy) {
        this.receivedBy = receivedBy;
    }

    public Instant getHandedOverAt() {
        return handedOverAt;
    }

    public void setHandedOverAt(Instant handedOverAt) {
        this.handedOverAt = handedOverAt;
    }

    public String getConfirmationCode() {
        return confirmationCode;
    }

    public void setConfirmationCode(String confirmationCode) {
        this.confirmationCode = confirmationCode;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = notes;
    }

    public HandoverStatus getStatus() {
        return status;
    }

    public void setStatus(HandoverStatus status) {
        this.status = status;
    }
}
