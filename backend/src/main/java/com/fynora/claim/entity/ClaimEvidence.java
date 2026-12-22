package com.fynora.claim.entity;

import com.fynora.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Bir sahiplik talebine eklenen kanıt: açıklama metni ve/veya dosya
 * (ör. eşyanın fotoğrafı, satış fişi). Dosyalar nesne deposunda tutulur.
 */
@Entity
@Table(name = "claim_evidences", indexes = {
        @jakarta.persistence.Index(name = "ix_claim_evidences_claim", columnList = "claim_id")
})
public class ClaimEvidence extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "claim_id", nullable = false)
    private OwnershipClaim claim;

    /** Kanıt açıklaması (eşyayı tanımladığını gösteren metin). */
    @Column(nullable = false, columnDefinition = "text")
    private String description;

    /** Kanıt dosyasının nesne deposundaki anahtarı (metin kanıtlarında boş). */
    @Column(length = 500)
    private String storageKey;

    /** Kanıt dosyasının MIME türü (ör. image/png). */
    @Column(length = 100)
    private String contentType;

    public ClaimEvidence() {
    }

    public OwnershipClaim getClaim() {
        return claim;
    }

    public void setClaim(OwnershipClaim claim) {
        this.claim = claim;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getStorageKey() {
        return storageKey;
    }

    public void setStorageKey(String storageKey) {
        this.storageKey = storageKey;
    }

    public String getContentType() {
        return contentType;
    }

    public void setContentType(String contentType) {
        this.contentType = contentType;
    }
}
