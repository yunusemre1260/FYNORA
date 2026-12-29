package com.fynora.report.entity;

import com.fynora.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Bir bildirime eklenen eşya fotoğrafı. Dosyanın kendisi nesne deposunda tutulur;
 * bu varlık yalnızca depolama anahtarını ve meta verileri saklar.
 */
@Entity
@Table(name = "report_photos", indexes = {
        @jakarta.persistence.Index(name = "ix_report_photos_report", columnList = "item_report_id")
})
public class ReportPhoto extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_report_id", nullable = false)
    private ItemReport itemReport;

    /** Nesne deposundaki dosya yolu/anahtarı. */
    @Column(nullable = false, length = 500)
    private String storageKey;

    /** MIME türü (ör. image/jpeg). */
    @Column(length = 100)
    private String contentType;

    /** Fotoğrafların bildirim içindeki sırası. */
    @Column(name = "display_order", nullable = false)
    private Integer displayOrder;

    @Column(length = 255)
    private String caption;

    /** İlan listesindeki bulanık önizleme ({@code data:} adresi). Eski fotoğraflarda ve WEBP'de boştur. */
    @Column(columnDefinition = "text")
    private String preview;

    public ReportPhoto() {
    }

    public ItemReport getItemReport() {
        return itemReport;
    }

    public void setItemReport(ItemReport itemReport) {
        this.itemReport = itemReport;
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

    public Integer getDisplayOrder() {
        return displayOrder;
    }

    public void setDisplayOrder(Integer displayOrder) {
        this.displayOrder = displayOrder;
    }

    public String getCaption() {
        return caption;
    }

    public void setCaption(String caption) {
        this.caption = caption;
    }

    public String getPreview() {
        return preview;
    }

    public void setPreview(String preview) {
        this.preview = preview;
    }
}
