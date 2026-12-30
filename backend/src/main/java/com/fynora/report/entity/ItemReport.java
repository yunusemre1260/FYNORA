package com.fynora.report.entity;

import com.fynora.category.entity.Category;
import com.fynora.common.entity.BaseEntity;
import com.fynora.institution.entity.Institution;
import com.fynora.user.entity.User;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Kayıp ya da bulunan eşya bildirimi. Sistemin çekirdek varlığıdır.
 * Bir kuruma, bir bildiren kullanıcıya ve bir kategoriye bağlıdır.
 */
@Entity
@Table(name = "item_reports", indexes = {
        @Index(name = "ix_item_reports_institution", columnList = "institution_id"),
        @Index(name = "ix_item_reports_status", columnList = "status"),
        @Index(name = "ix_item_reports_category", columnList = "category_id"),
        @Index(name = "ix_item_reports_sub_category", columnList = "sub_category_id")
})
public class ItemReport extends BaseEntity {

    /** Bildirim türü. */
    public enum ReportType {
        LOST, FOUND
    }

    /**
     * İlan yaşam döngüsü.
     * <ul>
     *   <li>{@code PENDING_REVIEW}: şüpheli bulunan, yönetici incelemesi bekleyen ilan</li>
     *   <li>{@code PUBLISHED}: herkese açık yayındaki ilan</li>
     *   <li>{@code REJECTED}: yönetici tarafından reddedilen ilan</li>
     *   <li>{@code CLOSED}: sahibi/yetkili tarafından kapatılan ilan</li>
     *   <li>{@code ARCHIVED}: arşivlenmiş, salt okunur ilan</li>
     * </ul>
     */
    public enum ReportStatus {
        PENDING_REVIEW, PUBLISHED, REJECTED, CLOSED, ARCHIVED
    }

    /** Kurumu olmayan buluntu ilanında teslim yolu; boşsa talebe yönetici karar verir. */
    public enum HandoverMode {
        SECURITY_DESK, IN_PERSON
    }

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private ReportType type;

    /** İlan opsiyonel olarak bir kuruma bağlanabilir; kurum üyeliği olmayan kullanıcılar genel ilan açabilir. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "institution_id")
    private Institution institution;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reporter_id", nullable = false)
    private User reporter;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "text")
    private String description;

    /** Eşyanın kaybolduğu ya da bulunduğu yer. */
    @Column(nullable = false, length = 255)
    private String location;

    /** Eşyanın kaybolduğu / bulunduğu anın kullanıcı tarafından bildirilen tarihi. */
    @Column(name = "incident_at", nullable = false)
    private Instant incidentAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sub_category_id")
    private Category subCategory;

    @Column(length = 100)
    private String brand;

    @Column(length = 100)
    private String color;

    @Column(length = 100)
    private String model;

    /** Eşyayı tanımlayan genel (herkese açık) ayırt edici özellikler. */
    @Column(columnDefinition = "text")
    private String distinguishingFeatures;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReportStatus status;

    /** İlanın yayına alındığı an; hiç yayınlanmadıysa null. */
    private Instant publishedAt;

    /** Kurum içi inceleme/modereasyon notu; herkese açık yanıtlarda asla yer almaz. */
    @Column(columnDefinition = "text")
    private String moderationNote;

    @OneToOne(mappedBy = "itemReport", cascade = CascadeType.ALL, fetch = FetchType.LAZY, orphanRemoval = true)
    private ItemPrivateDetail privateDetail;

    @OneToMany(mappedBy = "itemReport", cascade = CascadeType.ALL, fetch = FetchType.LAZY, orphanRemoval = true)
    private List<ReportPhoto> photos = new ArrayList<>();

    @Enumerated(EnumType.STRING)
    @Column(name = "handover_mode", length = 20)
    private HandoverMode handoverMode;

    /** Eşyanın bırakıldığı yer; herkese açık yanıtta yer almaz, cevabı kabul edilen kişiye gösterilir. */
    @Column(name = "drop_off_place", length = 200)
    private String dropOffPlace;

    /** Yalnızca gerçek sahibin cevaplayabileceği soru; soru herkese açıktır, cevap bulan kişiye gider. */
    @Column(name = "owner_question", length = 300)
    private String ownerQuestion;

    /** İçindeki kişisel veri silindiyse dolu; satır bağlı kayıtlar için kalır. */
    @Column(name = "anonymized_at")
    private Instant anonymizedAt;

    public ItemReport() {
    }

    public boolean isDirectHandover() {
        return handoverMode != null;
    }

    public HandoverMode getHandoverMode() {
        return handoverMode;
    }

    public void setHandoverMode(HandoverMode handoverMode) {
        this.handoverMode = handoverMode;
    }

    public String getDropOffPlace() {
        return dropOffPlace;
    }

    public void setDropOffPlace(String dropOffPlace) {
        this.dropOffPlace = dropOffPlace;
    }

    public String getOwnerQuestion() {
        return ownerQuestion;
    }

    public void setOwnerQuestion(String ownerQuestion) {
        this.ownerQuestion = ownerQuestion;
    }

    public Instant getAnonymizedAt() {
        return anonymizedAt;
    }

    public void setAnonymizedAt(Instant anonymizedAt) {
        this.anonymizedAt = anonymizedAt;
    }

    public ReportType getType() {
        return type;
    }

    public void setType(ReportType type) {
        this.type = type;
    }

    public Institution getInstitution() {
        return institution;
    }

    public void setInstitution(Institution institution) {
        this.institution = institution;
    }

    public User getReporter() {
        return reporter;
    }

    public void setReporter(User reporter) {
        this.reporter = reporter;
    }

    public Category getCategory() {
        return category;
    }

    public void setCategory(Category category) {
        this.category = category;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getLocation() {
        return location;
    }

    public void setLocation(String location) {
        this.location = location;
    }

    public Instant getIncidentAt() {
        return incidentAt;
    }

    public void setIncidentAt(Instant incidentAt) {
        this.incidentAt = incidentAt;
    }

    public Category getSubCategory() {
        return subCategory;
    }

    public void setSubCategory(Category subCategory) {
        this.subCategory = subCategory;
    }

    public String getBrand() {
        return brand;
    }

    public void setBrand(String brand) {
        this.brand = brand;
    }

    public String getColor() {
        return color;
    }

    public void setColor(String color) {
        this.color = color;
    }

    public String getModel() {
        return model;
    }

    public void setModel(String model) {
        this.model = model;
    }

    public String getDistinguishingFeatures() {
        return distinguishingFeatures;
    }

    public void setDistinguishingFeatures(String distinguishingFeatures) {
        this.distinguishingFeatures = distinguishingFeatures;
    }

    public ReportStatus getStatus() {
        return status;
    }

    public void setStatus(ReportStatus status) {
        this.status = status;
    }

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public void setPublishedAt(Instant publishedAt) {
        this.publishedAt = publishedAt;
    }

    public String getModerationNote() {
        return moderationNote;
    }

    public void setModerationNote(String moderationNote) {
        this.moderationNote = moderationNote;
    }

    public ItemPrivateDetail getPrivateDetail() {
        return privateDetail;
    }

    public void setPrivateDetail(ItemPrivateDetail privateDetail) {
        this.privateDetail = privateDetail;
    }

    public List<ReportPhoto> getPhotos() {
        return photos;
    }

    public void setPhotos(List<ReportPhoto> photos) {
        this.photos = photos;
    }
}
