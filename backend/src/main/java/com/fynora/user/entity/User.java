package com.fynora.user.entity;

import com.fynora.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * Sistem kullanıcısı. Bir kullanıcı birden fazla kuruma üye olabilir;
 * kurum içi roller {@link com.fynora.institution.entity.InstitutionMembership}
 * üzerinden, sistem genelinde ayrıcalıklar {@link GlobalRole} üzerinden yönetilir.
 */
@Entity
@Table(name = "users", uniqueConstraints = {
        @UniqueConstraint(name = "uk_users_email", columnNames = "email")
})
public class User extends BaseEntity {

    /** Sistem genelindeki ayrıcalık seviyesi. */
    public enum GlobalRole {
        SUPER_ADMIN, USER
    }

    /** Hesap durumu. */
    public enum UserStatus {
        ACTIVE, SUSPENDED
    }

    @Column(nullable = false, length = 255)
    private String email;

    /** Bcrypt gibi bir algoritma ile üretilmiş özet; düz metin şifre asla saklanmaz. */
    @Column(nullable = false, length = 100)
    private String passwordHash;

    @Column(nullable = false, length = 150)
    private String fullName;

    @Column(length = 30)
    private String phone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private GlobalRole globalRole;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserStatus status;

    /** Bildirim e-postaları. Sütun sonradan eklendiği için boş olabilir; boş "açık" demektir. */
    @Column(name = "email_notifications")
    private Boolean emailNotifications;

    /** E-posta sahipliğinin kanıtlandığı an; boşsa adres doğrulanmamıştır ve bildirim e-postası gitmez. */
    @Column(name = "email_verified_at")
    private Instant emailVerifiedAt;

    /** Şifre değişince ilerler; bu andan önce verilmiş oturumlar reddedilir. Hiç değişmediyse boştur. */
    @Column(name = "sessions_valid_from")
    private Instant sessionsValidFrom;

    /** Kullanıcı hesabını sildiyse dolu; satır yalnızca bağlı kayıtlar için, kişisel veri olmadan kalır. */
    @Column(name = "deleted_at")
    private Instant deletedAt;

    public User() {
    }

    /** Kişisel verileri geri döndürülemez biçimde siler. Durum listesi veritabanında sabit olduğu için SUSPENDED kullanılır. */
    public void anonymize(String unusablePasswordHash) {
        email = "silinmis-" + getId() + "@fynora.invalid";
        fullName = "Silinmiş kullanıcı";
        phone = null;
        passwordHash = unusablePasswordHash;
        emailVerifiedAt = null;
        emailNotifications = false;
        status = UserStatus.SUSPENDED;
        deletedAt = Instant.now();
        endExistingSessions();
    }

    public Instant getDeletedAt() {
        return deletedAt;
    }

    public Instant getEmailVerifiedAt() {
        return emailVerifiedAt;
    }

    public boolean isEmailVerified() {
        return emailVerifiedAt != null;
    }

    public void markEmailVerified() {
        if (emailVerifiedAt == null) {
            emailVerifiedAt = Instant.now();
        }
    }

    public boolean isEmailNotificationsEnabled() {
        return !Boolean.FALSE.equals(emailNotifications);
    }

    public void setEmailNotificationsEnabled(boolean enabled) {
        this.emailNotifications = enabled;
    }

    /** Token zamanı saniye hassasiyetinde olduğundan saniyeye yuvarlanır. */
    public void endExistingSessions() {
        this.sessionsValidFrom = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    }

    public Instant getSessionsValidFrom() {
        return sessionsValidFrom;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) {
        this.phone = phone;
    }

    public GlobalRole getGlobalRole() {
        return globalRole;
    }

    public void setGlobalRole(GlobalRole globalRole) {
        this.globalRole = globalRole;
    }

    public UserStatus getStatus() {
        return status;
    }

    public void setStatus(UserStatus status) {
        this.status = status;
    }
}
