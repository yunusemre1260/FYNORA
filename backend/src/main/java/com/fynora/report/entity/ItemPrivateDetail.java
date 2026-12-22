package com.fynora.report.entity;

import com.fynora.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

/**
 * Bir bildirimin gizli detayları: yalnızca gerçek eşya sahibinin bilebileceği,
 * sahiplik doğrulamasında kullanılan bilgiler. Bu alanlar eşleştirme/arama
 * sonuçlarında asla gösterilmez; yalnızca yetkili personel talep değerlendirirken görür.
 */
@Entity
@Table(name = "item_private_details")
public class ItemPrivateDetail extends BaseEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_report_id", nullable = false, unique = true)
    private ItemReport itemReport;

    /** Eşyayı yalnızca sahibinin bilebileceği ayırt edici detaylar. */
    @Column(nullable = false, columnDefinition = "text")
    private String secretDetails;

    /** Doğrulama sırasında kullanıcıya yöneltilcek ipucu (isteğe bağlı). */
    @Column(length = 500)
    private String verificationHint;

    public ItemPrivateDetail() {
    }

    public ItemReport getItemReport() {
        return itemReport;
    }

    public void setItemReport(ItemReport itemReport) {
        this.itemReport = itemReport;
    }

    public String getSecretDetails() {
        return secretDetails;
    }

    public void setSecretDetails(String secretDetails) {
        this.secretDetails = secretDetails;
    }

    public String getVerificationHint() {
        return verificationHint;
    }

    public void setVerificationHint(String verificationHint) {
        this.verificationHint = verificationHint;
    }
}
