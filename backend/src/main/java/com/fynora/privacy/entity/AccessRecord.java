package com.fynora.privacy.entity;

import com.fynora.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/** Bir yöneticinin tek bir kişiye ait kayda erişimi veya o kayıt üzerindeki işlemi. İçerik ve IP tutulmaz. */
@Entity
@Table(name = "admin_access_records", indexes = @Index(name = "ix_access_records_created", columnList = "created_at"))
public class AccessRecord extends BaseEntity {

    @Column(name = "actor_id", nullable = false)
    private Long actorId;

    @Column(nullable = false, length = 10)
    private String method;

    @Column(nullable = false, length = 200)
    private String path;

    @Column(nullable = false)
    private int status;

    protected AccessRecord() {
    }

    public AccessRecord(Long actorId, String method, String path, int status) {
        this.actorId = actorId;
        this.method = method;
        this.path = path;
        this.status = status;
    }

    public Long getActorId() {
        return actorId;
    }

    public String getMethod() {
        return method;
    }

    public String getPath() {
        return path;
    }

    public int getStatus() {
        return status;
    }
}
