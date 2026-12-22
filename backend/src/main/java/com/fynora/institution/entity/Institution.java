package com.fynora.institution.entity;

import com.fynora.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * Kurum (üniversite vb.). Çok kurumlu mimarinin kök varlığıdır;
 * tüm bildirimler bir kuruma bağlıdır.
 */
@Entity
@Table(name = "institutions", uniqueConstraints = {
        @UniqueConstraint(name = "uk_institutions_code", columnNames = "code")
})
public class Institution extends BaseEntity {

    public enum InstitutionStatus {
        ACTIVE, INACTIVE
    }

    @Column(nullable = false, length = 200)
    private String name;

    /** Kısa, benzersiz kurum kodu (ör. "itu"). */
    @Column(nullable = false, length = 50)
    private String code;

    @Column(length = 1000)
    private String description;

    @Column(length = 255)
    private String contactEmail;

    @Column(length = 30)
    private String contactPhone;

    @Column(length = 500)
    private String address;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InstitutionStatus status;

    public Institution() {
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getContactEmail() {
        return contactEmail;
    }

    public void setContactEmail(String contactEmail) {
        this.contactEmail = contactEmail;
    }

    public String getContactPhone() {
        return contactPhone;
    }

    public void setContactPhone(String contactPhone) {
        this.contactPhone = contactPhone;
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = address;
    }

    public InstitutionStatus getStatus() {
        return status;
    }

    public void setStatus(InstitutionStatus status) {
        this.status = status;
    }
}
