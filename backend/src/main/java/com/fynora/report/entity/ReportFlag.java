package com.fynora.report.entity;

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

/** Bir kullanıcının yayındaki ilanı sorunlu olarak bildirmesi. Kimin bildirdiğini yalnızca yetkili yönetici görür. */
@Entity
@Table(name = "report_flags", indexes = {
        @Index(name = "ix_report_flags_report", columnList = "item_report_id"),
        @Index(name = "ix_report_flags_user", columnList = "user_id")
})
public class ReportFlag extends BaseEntity {

    public enum FlagReason {
        /** İlan gerçek değil. Doğruluğunu sistem bilemeyeceği için ilanı kendiliğinden gizlemez. */
        FAKE(false),
        PERSONAL_DATA(true),
        INAPPROPRIATE(true);

        private final boolean hides;

        FlagReason(boolean hides) {
            this.hides = hides;
        }

        /** Beklemenin birine zarar verebileceği sebepler: yeterli bildirimde ilan karar verilene kadar gizlenir. */
        public boolean hides() {
            return hides;
        }
    }

    public enum FlagStatus {
        OPEN, UPHELD, DISMISSED
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_report_id", nullable = false)
    private ItemReport itemReport;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FlagReason reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private FlagStatus status = FlagStatus.OPEN;

    /** Önceki bildirimleri sürekli haksız bulunan kişinin bildirimi kaydedilir ama eşiğe sayılmaz. */
    @Column(nullable = false)
    private boolean counted;

    /** Karardan sonra ilanın içeriği değişti; bu karar yeni içeriği bağlamaz. */
    @Column(nullable = false)
    private boolean stale;

    @Column(name = "decided_at")
    private Instant decidedAt;

    protected ReportFlag() {
    }

    public ReportFlag(ItemReport itemReport, User user, FlagReason reason, boolean counted) {
        this.itemReport = itemReport;
        this.user = user;
        this.reason = reason;
        this.counted = counted;
    }

    public ItemReport getItemReport() {
        return itemReport;
    }

    public User getUser() {
        return user;
    }

    public FlagReason getReason() {
        return reason;
    }

    public FlagStatus getStatus() {
        return status;
    }

    public boolean isCounted() {
        return counted;
    }

    public boolean isStale() {
        return stale;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }
}
