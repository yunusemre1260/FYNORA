package com.fynora.privacy.entity;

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
import java.time.Duration;
import java.time.Instant;

/** KVKK m. 11 kapsamındaki başvuru. Yalnızca başvuran ve SUPER_ADMIN görebilir. */
@Entity
@Table(name = "privacy_requests", indexes = {
        @Index(name = "ix_privacy_requests_user", columnList = "user_id"),
        @Index(name = "ix_privacy_requests_status", columnList = "status")
})
public class PrivacyRequest extends BaseEntity {

    /** Kanun m. 13/2: başvuru en geç otuz gün içinde sonuçlandırılır. */
    public static final Duration ANSWER_PERIOD = Duration.ofDays(30);

    public enum RequestType {
        INFORMATION, CORRECTION, ERASURE, THIRD_PARTY_NOTICE, AUTOMATED_ANALYSIS_OBJECTION, DAMAGES
    }

    public enum RequestStatus {
        OPEN, ACCEPTED, REJECTED, WITHDRAWN
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private RequestType type;

    @Column(nullable = false, columnDefinition = "text")
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private RequestStatus status = RequestStatus.OPEN;

    @Column(name = "due_at", nullable = false)
    private Instant dueAt;

    @Column(columnDefinition = "text")
    private String answer;

    @Column(name = "answered_at")
    private Instant answeredAt;

    @Column(name = "answered_by")
    private Long answeredBy;

    protected PrivacyRequest() {
    }

    public PrivacyRequest(User user, RequestType type, String message, Instant now) {
        this.user = user;
        this.type = type;
        this.message = message;
        this.dueAt = now.plus(ANSWER_PERIOD);
    }

    public void close(RequestStatus result, String text, Long closedBy, Instant now) {
        this.status = result;
        this.answer = text;
        this.answeredBy = closedBy;
        this.answeredAt = now;
    }

    public User getUser() {
        return user;
    }

    public RequestType getType() {
        return type;
    }

    public String getMessage() {
        return message;
    }

    public RequestStatus getStatus() {
        return status;
    }

    public Instant getDueAt() {
        return dueAt;
    }

    public String getAnswer() {
        return answer;
    }

    public Instant getAnsweredAt() {
        return answeredAt;
    }

    public Long getAnsweredBy() {
        return answeredBy;
    }
}
