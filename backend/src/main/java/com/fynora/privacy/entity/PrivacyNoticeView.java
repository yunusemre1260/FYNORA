package com.fynora.privacy.entity;

import com.fynora.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Aydınlatma metninin hangi sürümünün kullanıcıya ne zaman gösterildiği. Yalnızca bilgilendirmenin kanıtıdır;
 * <b>açık rıza değildir</b> ve hiçbir işlemin koşulu olarak kullanılmaz.
 */
@Entity
@Table(name = "privacy_notice_views", indexes = @Index(name = "ix_notice_views_user", columnList = "user_id"))
public class PrivacyNoticeView extends BaseEntity {

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false, length = 20)
    private String version;

    @Column(name = "shown_at", nullable = false)
    private Instant shownAt;

    protected PrivacyNoticeView() {
    }

    public PrivacyNoticeView(Long userId, String version, Instant shownAt) {
        this.userId = userId;
        this.version = version;
        this.shownAt = shownAt;
    }

    public Long getUserId() {
        return userId;
    }

    public String getVersion() {
        return version;
    }

    public Instant getShownAt() {
        return shownAt;
    }
}
