package com.fynora.claim.entity;

import com.fynora.common.entity.BaseEntity;
import com.fynora.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.Instant;

/** Kurum aracılığı olmadan yürüyen teslimin buluşma bilgisi. Talep silinince silinir. */
@Entity
@Table(name = "direct_handovers")
public class DirectHandover extends BaseEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "claim_id", nullable = false, unique = true)
    private OwnershipClaim claim;

    @Column(length = 100)
    private String place;

    @Column(name = "meeting_at")
    private Instant meetingAt;

    /** Son öneriyi yapan taraf; öneriyi diğer taraf kabul eder. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "proposed_by")
    private User proposedBy;

    @Column(name = "accepted_at")
    private Instant acceptedAt;

    /** Buluşma kabul edilince üretilir ve yalnızca talep sahibine gösterilir. */
    @Column(length = 4)
    private String code;

    @Column(name = "finder_problem", length = 500)
    private String finderProblem;

    @Column(name = "claimant_problem", length = 500)
    private String claimantProblem;

    protected DirectHandover() {
    }

    public DirectHandover(OwnershipClaim claim) {
        this.claim = claim;
    }

    public void propose(String place, Instant meetingAt, User proposedBy) {
        this.place = place;
        this.meetingAt = meetingAt;
        this.proposedBy = proposedBy;
        this.acceptedAt = null;
        this.code = null;
    }

    public void accept(String code, Instant now) {
        this.acceptedAt = now;
        this.code = code;
    }

    /** Onay düşünce buluşma geçersizdir; bildirilen sorunlar kalır. */
    public void clearMeeting() {
        propose(null, null, null);
    }

    public OwnershipClaim getClaim() {
        return claim;
    }

    public String getPlace() {
        return place;
    }

    public Instant getMeetingAt() {
        return meetingAt;
    }

    public User getProposedBy() {
        return proposedBy;
    }

    public Instant getAcceptedAt() {
        return acceptedAt;
    }

    public String getCode() {
        return code;
    }

    public String getFinderProblem() {
        return finderProblem;
    }

    public void setFinderProblem(String finderProblem) {
        this.finderProblem = finderProblem;
    }

    public String getClaimantProblem() {
        return claimantProblem;
    }

    public void setClaimantProblem(String claimantProblem) {
        this.claimantProblem = claimantProblem;
    }
}
