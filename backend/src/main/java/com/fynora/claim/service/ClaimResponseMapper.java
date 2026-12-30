package com.fynora.claim.service;

import com.fynora.user.entity.User;
import com.fynora.claim.repository.DirectHandoverRepository;
import com.fynora.claim.entity.DirectHandover;
import com.fynora.claim.dto.DirectHandoverDtos.MeetingResponse;
import com.fynora.claim.dto.DirectHandoverDtos.FinderClaimResponse;
import com.fynora.claim.dto.DirectHandoverDtos.DirectInfo;
import com.fynora.claim.dto.DirectHandoverDtos.AdminDirectInfo;
import com.fynora.claim.dto.AdminClaimDetailResponse;
import com.fynora.claim.dto.ClaimEvidenceResponse;
import com.fynora.claim.dto.HandoverResponse;
import com.fynora.claim.dto.MyClaimDetailResponse;
import com.fynora.claim.dto.OwnerHandoverResponse;
import com.fynora.claim.entity.ClaimEvidence;
import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.claim.repository.ClaimEvidenceRepository;
import com.fynora.handover.entity.Handover;
import com.fynora.handover.repository.HandoverRepository;
import com.fynora.report.entity.ItemReport;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Talep entity'lerinin güvenli DTO'larına dönüşümü. Özel doğrulama bilgileri/kanıtlar
 * yalnızca sahibi ({@link #toMyDetail}) ve yetkili yönetim ({@link #toAdminDetail}) DTO'larında yer alır.
 */
@Service
public class ClaimResponseMapper {

    private final ClaimEvidenceRepository evidenceRepository;
    private final HandoverRepository handoverRepository;
    private final DirectHandoverRepository directRepository;

    public ClaimResponseMapper(ClaimEvidenceRepository evidenceRepository, HandoverRepository handoverRepository,
                               DirectHandoverRepository directRepository) {
        this.evidenceRepository = evidenceRepository;
        this.handoverRepository = handoverRepository;
        this.directRepository = directRepository;
    }

    @Transactional(readOnly = true)
    public MyClaimDetailResponse toMyDetail(OwnershipClaim claim) {
        ItemReport report = claim.getItemReport();
        return new MyClaimDetailResponse(
                claim.getId(),
                claim.getStatus(),
                report.getId(),
                report.getTitle(),
                report.getType(),
                report.getStatus(),
                claim.getInstitution() != null ? claim.getInstitution().getId() : null,
                claim.getInstitution() != null ? claim.getInstitution().getName() : null,
                claim.getStatus() == ClaimStatus.APPROVED && claim.getInstitution() != null
                        ? claim.getInstitution().getAddress() : null,
                claim.getMatchSuggestion() != null ? claim.getMatchSuggestion().getId() : null,
                claim.getJustification(),
                claim.getVerificationDetails(),
                loadEvidences(claim.getId()),
                claim.getDecidedAt(),
                claim.getDecisionNote(),
                handoverRepository.findByClaimId(claim.getId()).map(ClaimResponseMapper::toOwnerHandover).orElse(null),
                claim.getCreatedAt(),
                claim.getUpdatedAt(),
                toDirectInfo(claim));
    }

    @Transactional(readOnly = true)
    public AdminClaimDetailResponse toAdminDetail(OwnershipClaim claim) {
        ItemReport report = claim.getItemReport();
        BigDecimal matchScore = claim.getMatchSuggestion() != null
                ? claim.getMatchSuggestion().getSimilarityScore() : null;
        return new AdminClaimDetailResponse(
                claim.getId(),
                claim.getStatus(),
                claim.getClaimant().getId(),
                claim.getClaimant().getFullName(),
                report.getId(),
                report.getTitle(),
                report.getType(),
                report.getStatus(),
                report.getReporter() != null ? report.getReporter().getId() : null,
                claim.getInstitution() != null ? claim.getInstitution().getId() : null,
                claim.getInstitution() != null ? claim.getInstitution().getName() : null,
                claim.getMatchSuggestion() != null ? claim.getMatchSuggestion().getId() : null,
                matchScore,
                claim.getJustification(),
                claim.getVerificationDetails(),
                loadEvidences(claim.getId()),
                claim.getDecidedBy() != null ? claim.getDecidedBy().getId() : null,
                claim.getDecidedAt(),
                claim.getDecisionNote(),
                handoverRepository.findByClaimId(claim.getId()).map(ClaimResponseMapper::toAdminHandover).orElse(null),
                claim.getCreatedAt(),
                claim.getUpdatedAt(),
                toAdminDirectInfo(claim));
    }

    /** Bulan kişinin gördüğü cevap: talep sahibinin adı ve teslim kodu yoktur. */
    @Transactional(readOnly = true)
    public FinderClaimResponse toFinderClaim(OwnershipClaim claim, User finder) {
        DirectHandover direct = directRepository.findByClaimId(claim.getId()).orElse(null);
        boolean open = claim.getStatus() == ClaimStatus.PENDING || claim.getStatus() == ClaimStatus.APPROVED;
        return new FinderClaimResponse(claim.getId(), claim.getStatus(), open ? claim.getJustification() : null,
                open ? claim.getVerificationDetails() : null, claim.getCreatedAt(),
                toMeeting(claim, direct, finder, false), direct != null && direct.getFinderProblem() != null);
    }

    private DirectInfo toDirectInfo(OwnershipClaim claim) {
        ItemReport report = claim.getItemReport();
        if (!report.isDirectHandover()) {
            return null;
        }
        DirectHandover direct = directRepository.findByClaimId(claim.getId()).orElse(null);
        return new DirectInfo(report.getHandoverMode(), report.getOwnerQuestion(),
                claim.getStatus() == ClaimStatus.APPROVED ? report.getDropOffPlace() : null,
                toMeeting(claim, direct, claim.getClaimant(), true),
                direct != null && direct.getClaimantProblem() != null);
    }

    private AdminDirectInfo toAdminDirectInfo(OwnershipClaim claim) {
        ItemReport report = claim.getItemReport();
        if (!report.isDirectHandover()) {
            return null;
        }
        DirectHandover direct = directRepository.findByClaimId(claim.getId()).orElseGet(() -> new DirectHandover(claim));
        return new AdminDirectInfo(report.getHandoverMode(), report.getOwnerQuestion(), report.getDropOffPlace(),
                direct.getPlace(), direct.getMeetingAt(), direct.getAcceptedAt() != null, direct.getFinderProblem(),
                direct.getClaimantProblem());
    }

    private static MeetingResponse toMeeting(OwnershipClaim claim, DirectHandover direct, User viewer,
                                             boolean withCode) {
        if (direct == null || direct.getPlace() == null || claim.getStatus() != ClaimStatus.APPROVED) {
            return null;
        }
        return new MeetingResponse(direct.getPlace(), direct.getMeetingAt(),
                direct.getProposedBy() != null && direct.getProposedBy().getId().equals(viewer.getId()),
                direct.getAcceptedAt() != null, withCode ? direct.getCode() : null);
    }

    public List<ClaimEvidenceResponse> loadEvidences(Long claimId) {
        return evidenceRepository.findByClaimIdOrderByIdAsc(claimId).stream()
                .map(evidence -> toEvidenceResponse(claimId, evidence))
                .toList();
    }

    public ClaimEvidenceResponse toEvidenceResponse(Long claimId, ClaimEvidence evidence) {
        boolean file = evidence.getStorageKey() != null && !evidence.getStorageKey().isBlank();
        return new ClaimEvidenceResponse(
                evidence.getId(),
                evidence.getDescription(),
                evidence.getContentType(),
                file,
                file ? "/api/claims/" + claimId + "/evidences/" + evidence.getId() : null);
    }

    /** Talep sahibine yalnızca güvenli teslim özeti döner (not, personel bilgisi, onay kodu yok). */
    private static OwnerHandoverResponse toOwnerHandover(Handover handover) {
        return new OwnerHandoverResponse(
                handover.getId(),
                handover.getStatus(),
                handover.getHandedOverAt());
    }

    /** Yetkili yönetim yanıtı: yönetici notları ve fiziksel teslim onay kodu dahil. */
    private static HandoverResponse toAdminHandover(Handover handover) {
        return new HandoverResponse(
                handover.getId(),
                handover.getStatus(),
                handover.getHandedOverAt(),
                handover.getNotes(),
                handover.getPerformedBy() != null ? handover.getPerformedBy().getId() : null,
                handover.getReceivedBy() != null ? handover.getReceivedBy().getId() : null,
                handover.getConfirmationCode());
    }
}
