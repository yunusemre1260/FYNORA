package com.fynora.privacy.entity;

import com.fynora.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * İmha kaydı (Silme Yönetmeliği m. 7/3). Silinen içeriğin kendisini tutmaz; yalnızca neyin, neden, kaç adet
 * silindiğini gösterir. Eski bir yedek geri yüklenirse silinmiş hesaplar {@code subjectUserId} ile yeniden silinebilir.
 */
@Entity
@Table(name = "disposal_records")
public class DisposalRecord extends BaseEntity {

    @Column(nullable = false, length = 40)
    private String category;

    @Column(nullable = false, length = 40)
    private String reason;

    @Column(name = "record_count", nullable = false)
    private int recordCount;

    @Column(name = "subject_user_id")
    private Long subjectUserId;

    protected DisposalRecord() {
    }

    public DisposalRecord(String category, String reason, int recordCount, Long subjectUserId) {
        this.category = category;
        this.reason = reason;
        this.recordCount = recordCount;
        this.subjectUserId = subjectUserId;
    }

    public String getCategory() {
        return category;
    }

    public String getReason() {
        return reason;
    }

    public int getRecordCount() {
        return recordCount;
    }

    public Long getSubjectUserId() {
        return subjectUserId;
    }
}
