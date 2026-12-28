package com.fynora.claim.entity;

import com.fynora.common.entity.BaseEntity;
import com.fynora.institution.entity.Institution;
import com.fynora.matching.entity.MatchSuggestion;
import com.fynora.report.entity.ItemReport;
import com.fynora.user.entity.User;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Bir kullanıcının, bulunan bir eşya bildirimine ("FOUND") karşı
 * sahiplik talebi. Talep, kurum yöneticisi/onaylayıcısı tarafından değerlendirilir.
 */
@Entity
@Table(name = "ownership_claims",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_claims_claimant_report", columnNames = {"claimant_id", "item_report_id"})
        },
        indexes = {
                @jakarta.persistence.Index(name = "ix_claims_status", columnList = "status"),
                @jakarta.persistence.Index(name = "ix_claims_institution", columnList = "institution_id")
        })
public class OwnershipClaim extends BaseEntity {

    /** Talebin durumu: COMPLETED yalnızca teslim tamamlandığında alınır. */
    public enum ClaimStatus {
        PENDING, APPROVED, REJECTED, CANCELLED, COMPLETED
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "claimant_id", nullable = false)
    private User claimant;

    /** Sahipliği talep edilen eşya bildirimi (genellikle FOUND türünde). */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_report_id", nullable = false)
    private ItemReport itemReport;

    /** Talebi tetikleyen eşleşme önerisi (varsa). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "match_suggestion_id")
    private MatchSuggestion matchSuggestion;

    /** Talebin oluşturulduğu andaki ilgili kurum (ilanın kurumundan alınır; genel ilanlarda null). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "institution_id")
    private Institution institution;

    /** Eşyanın kendisine ait olduğunu destekleyen açıklama. */
    @Column(nullable = false, columnDefinition = "text")
    private String justification;

    /** Yalnızca sahibinin bilebileceği özel doğrulama bilgileri; yalnızca sahibi ve yetkili yöneticiler görür. */
    @Column(columnDefinition = "text")
    private String verificationDetails;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ClaimStatus status;

    /** Talebi değerlendiren yetkili kullanıcı. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decided_by")
    private User decidedBy;

    @Column(columnDefinition = "text")
    private String decisionNote;

    private Instant decidedAt;

    @OneToMany(mappedBy = "claim", cascade = CascadeType.ALL, fetch = FetchType.LAZY, orphanRemoval = true)
    private List<ClaimEvidence> evidence = new ArrayList<>();

    /**
     * İyimser kilitleme sürümü. Eşzamanlı bir durum değişikliği (ör. kullanıcı iptali ile yönetici
     * onayı/teslimi) eski sürüme dayanan yazmayı Hibernate seviyesinde reddeder; servis katmanı
     * bu çakışmayı 409 Conflict olarak raporlar (terminal durumlar körlemesine ezilmez).
     */
    @Version
    @Column(nullable = false)
    private long version;

    /** İçindeki kişisel veri silindiyse dolu; satır bağlı kayıtlar için kalır. */
    @Column(name = "anonymized_at")
    private Instant anonymizedAt;

    public OwnershipClaim() {
    }

    public Instant getAnonymizedAt() {
        return anonymizedAt;
    }

    public void setAnonymizedAt(Instant anonymizedAt) {
        this.anonymizedAt = anonymizedAt;
    }

    public User getClaimant() {
        return claimant;
    }

    public void setClaimant(User claimant) {
        this.claimant = claimant;
    }

    public ItemReport getItemReport() {
        return itemReport;
    }

    public void setItemReport(ItemReport itemReport) {
        this.itemReport = itemReport;
    }

    public MatchSuggestion getMatchSuggestion() {
        return matchSuggestion;
    }

    public void setMatchSuggestion(MatchSuggestion matchSuggestion) {
        this.matchSuggestion = matchSuggestion;
    }

    public Institution getInstitution() {
        return institution;
    }

    public void setInstitution(Institution institution) {
        this.institution = institution;
    }

    public String getJustification() {
        return justification;
    }

    public void setJustification(String justification) {
        this.justification = justification;
    }

    public String getVerificationDetails() {
        return verificationDetails;
    }

    public void setVerificationDetails(String verificationDetails) {
        this.verificationDetails = verificationDetails;
    }

    public ClaimStatus getStatus() {
        return status;
    }

    public void setStatus(ClaimStatus status) {
        this.status = status;
    }

    public User getDecidedBy() {
        return decidedBy;
    }

    public void setDecidedBy(User decidedBy) {
        this.decidedBy = decidedBy;
    }

    public String getDecisionNote() {
        return decisionNote;
    }

    public void setDecisionNote(String decisionNote) {
        this.decisionNote = decisionNote;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public void setDecidedAt(Instant decidedAt) {
        this.decidedAt = decidedAt;
    }

    public List<ClaimEvidence> getEvidence() {
        return evidence;
    }

    public void setEvidence(List<ClaimEvidence> evidence) {
        this.evidence = evidence;
    }

    public long getVersion() {
        return version;
    }
}
