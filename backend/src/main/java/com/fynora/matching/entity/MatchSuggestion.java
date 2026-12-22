package com.fynora.matching.entity;

import com.fynora.common.entity.BaseEntity;
import com.fynora.report.entity.ItemReport;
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
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Sistem tarafından önerilen olası eşleşme: bir LOST ve bir FOUND bildirimi çifti.
 * Öneri, sahipliğin kanıtı değildir; sahiplik/teslimat süreçlerinde yalnızca referans olarak kullanılır.
 */
@Entity
@Table(name = "match_suggestions",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_matches_lost_found", columnNames = {"lost_report_id", "found_report_id"})
        },
        indexes = {
                @Index(name = "ix_matches_status", columnList = "status"),
                @Index(name = "ix_matches_lost_report", columnList = "lost_report_id"),
                @Index(name = "ix_matches_found_report", columnList = "found_report_id")
        })
public class MatchSuggestion extends BaseEntity {

    /** Eşleşme önerisinin durumu. */
    public enum MatchStatus {
        PENDING, ACCEPTED, REJECTED, EXPIRED
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "lost_report_id", nullable = false)
    private ItemReport lostReport;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "found_report_id", nullable = false)
    private ItemReport foundReport;

    /** 0 ile 1 arasında benzerlik puanı (kullanıcıya 0–100 olarak gösterilir). */
    @Column(nullable = false, precision = 5, scale = 4)
    private BigDecimal similarityScore;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private MatchStatus status;

    /** Öneriyi inceleyip reddeden yetkili kullanıcı (varsa). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decided_by")
    private User decidedBy;

    /** Karar zamanı (varsa). */
    private Instant decidedAt;

    /** Yönetici inceleme/ret notu (varsa). */
    @Column(length = 1000)
    private String decisionNote;

    /** Puanın kriter bazlı deterministik dökümü (ör. {@code CATEGORY=100.0/25;BRAND=NA/15;...}). */
    @Column(columnDefinition = "text")
    private String scoreBreakdown;

    /**
     * İyimser kilitleme sürümü. Yönetici kararı (`dismiss`) ile otomatik eşleştirme
     * güncellemesi aynı öneri üzerinde eşzamanlı çalışırsa eski sürüme dayanan yazma
     * reddedilir (lost update önlenir); {@code MatchDispatcher} bu çakışmayı yeni
     * transaction'da yeniden deneyerek güncel durumu okur (REJECTED/ACCEPTED korunur).
     */
    @Version
    @Column(nullable = false)
    private long version;

    public MatchSuggestion() {
    }

    public ItemReport getLostReport() {
        return lostReport;
    }

    public void setLostReport(ItemReport lostReport) {
        this.lostReport = lostReport;
    }

    public ItemReport getFoundReport() {
        return foundReport;
    }

    public void setFoundReport(ItemReport foundReport) {
        this.foundReport = foundReport;
    }

    public BigDecimal getSimilarityScore() {
        return similarityScore;
    }

    public void setSimilarityScore(BigDecimal similarityScore) {
        this.similarityScore = similarityScore;
    }

    public MatchStatus getStatus() {
        return status;
    }

    public void setStatus(MatchStatus status) {
        this.status = status;
    }

    public User getDecidedBy() {
        return decidedBy;
    }

    public void setDecidedBy(User decidedBy) {
        this.decidedBy = decidedBy;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }

    public void setDecidedAt(Instant decidedAt) {
        this.decidedAt = decidedAt;
    }

    public String getDecisionNote() {
        return decisionNote;
    }

    public void setDecisionNote(String decisionNote) {
        this.decisionNote = decisionNote;
    }

    public String getScoreBreakdown() {
        return scoreBreakdown;
    }

    public void setScoreBreakdown(String scoreBreakdown) {
        this.scoreBreakdown = scoreBreakdown;
    }

    public long getVersion() {
        return version;
    }
}
