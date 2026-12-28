package com.fynora.privacy.entity;

import com.fynora.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Kaydı silinmiş ama depodan henüz kaldırılmamış dosya. Depo o an kapalıysa dosya unutulmaz, yeniden denenir. */
@Entity
@Table(name = "discarded_files")
public class DiscardedFile extends BaseEntity {

    @Column(name = "storage_key", nullable = false, length = 500)
    private String storageKey;

    protected DiscardedFile() {
    }

    public DiscardedFile(String storageKey) {
        this.storageKey = storageKey;
    }

    public String getStorageKey() {
        return storageKey;
    }
}
