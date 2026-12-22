package com.fynora.institution.entity;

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
import jakarta.persistence.UniqueConstraint;

/**
 * Bir kullanıcının bir kurumdaki üyeliği ve kurum içi rolü.
 * Aynı kullanıcı birden fazla kuruma, farklı rollerle üye olabilir.
 */
@Entity
@Table(name = "institution_memberships",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_memberships_user_institution", columnNames = {"user_id", "institution_id"})
        },
        indexes = {
                @Index(name = "ix_memberships_institution", columnList = "institution_id")
        })
public class InstitutionMembership extends BaseEntity {

    /** Kurum içi rol. */
    public enum InstitutionRole {
        INSTITUTION_MANAGER, STAFF, MEMBER
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "institution_id", nullable = false)
    private Institution institution;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private InstitutionRole role;

    public InstitutionMembership() {
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public Institution getInstitution() {
        return institution;
    }

    public void setInstitution(Institution institution) {
        this.institution = institution;
    }

    public InstitutionRole getRole() {
        return role;
    }

    public void setRole(InstitutionRole role) {
        this.role = role;
    }
}
