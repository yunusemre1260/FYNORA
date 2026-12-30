package com.fynora.claim.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fynora.claim.dto.AdminClaimDetailResponse;
import com.fynora.claim.dto.ClaimCreateRequest;
import com.fynora.claim.dto.ClaimEvidenceTextRequest;
import com.fynora.claim.dto.MyClaimDetailResponse;
import com.fynora.claim.entity.ClaimEvidence;
import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.claim.repository.ClaimEvidenceRepository;
import com.fynora.claim.repository.OwnershipClaimRepository;
import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.fynora.handover.repository.HandoverRepository;
import com.fynora.institution.entity.Institution;
import com.fynora.matching.entity.MatchSuggestion;
import com.fynora.matching.entity.MatchSuggestion.MatchStatus;
import com.fynora.matching.repository.MatchSuggestionRepository;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.security.CurrentUserService;
import com.fynora.user.entity.User;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ClaimServiceTest {

    @Mock
    private OwnershipClaimRepository claimRepository;
    @Mock
    private ClaimEvidenceRepository evidenceRepository;
    @Mock
    private HandoverRepository handoverRepository;
    @Mock
    private ItemReportRepository reportRepository;
    @Mock
    private MatchSuggestionRepository matchRepository;
    @Mock
    private ClaimAccessService accessService;
    @Mock
    private CurrentUserService currentUserService;
    @Mock
    private com.fynora.notification.service.NotificationService notificationService;

    private ClaimService claimService;

    @BeforeEach
    void setUp() {
        ClaimResponseMapper mapper = new ClaimResponseMapper(evidenceRepository, handoverRepository,
                org.mockito.Mockito.mock(com.fynora.claim.repository.DirectHandoverRepository.class));
        claimService = new ClaimService(claimRepository, evidenceRepository, reportRepository, matchRepository,
                accessService, mapper, currentUserService, notificationService,
                org.mockito.Mockito.mock(com.fynora.claim.repository.DirectHandoverRepository.class),
                org.mockito.Mockito.mock(com.fynora.report.service.ListingRules.class));
        lenient().when(evidenceRepository.findByClaimIdOrderByIdAsc(anyLong())).thenReturn(List.of());
        lenient().when(handoverRepository.findByClaimId(anyLong())).thenReturn(Optional.empty());
        lenient().when(evidenceRepository.findByClaimId(anyLong())).thenReturn(List.of());
    }

    // --- Oluşturma ---

    @Test
    void create_validFoundReport_savesPendingClaimWithInstitutionAndEvidences() {
        User claimant = sampleUser(7L, User.GlobalRole.USER);
        Institution institution = sampleInstitution(3L);
        ItemReport found = sampleReport(10L, ReportType.FOUND, ReportStatus.PUBLISHED, sampleUser(8L, User.GlobalRole.USER), institution);
        when(currentUserService.requireCurrentUser()).thenReturn(claimant);
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(found));
        when(claimRepository.findByClaimantIdAndItemReportId(7L, 10L)).thenReturn(Optional.empty());
        when(claimRepository.saveAndFlush(any(OwnershipClaim.class))).thenAnswer(inv -> {
            OwnershipClaim claim = inv.getArgument(0);
            ReflectionTestUtils.setField(claim, "id", 100L);
            return claim;
        });

        MyClaimDetailResponse response = claimService.create(new ClaimCreateRequest(
                10L, null, "  Cüzdan bana ait  ", "İç dikişi kırmızı, kart bölmesi yırtık",
                List.of(new ClaimEvidenceTextRequest("Satın alma fişi"))));

        ArgumentCaptor<OwnershipClaim> captor = ArgumentCaptor.forClass(OwnershipClaim.class);
        verify(claimRepository).saveAndFlush(captor.capture());
        OwnershipClaim saved = captor.getValue();
        assertThat(saved.getClaimant()).isSameAs(claimant);
        assertThat(saved.getStatus()).isEqualTo(ClaimStatus.PENDING);
        assertThat(saved.getInstitution()).isSameAs(institution);
        assertThat(saved.getJustification()).isEqualTo("Cüzdan bana ait");
        assertThat(saved.getVerificationDetails()).isEqualTo("İç dikişi kırmızı, kart bölmesi yırtık");
        assertThat(response.id()).isEqualTo(100L);
        assertThat(response.status()).isEqualTo(ClaimStatus.PENDING);
        verify(evidenceRepository).save(any(ClaimEvidence.class));
        verify(evidenceRepository).flush();
    }

    @Test
    void create_forLostReport_isRejected() {
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(7L, User.GlobalRole.USER));
        when(reportRepository.findForClaimUpdateById(10L))
                .thenReturn(Optional.of(sampleReport(10L, ReportType.LOST, ReportStatus.PUBLISHED, sampleUser(8L, User.GlobalRole.USER), null)));

        assertThatThrownBy(() -> claimService.create(createRequest(10L, null)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void create_forNonPublishedReport_returnsConflict() {
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(7L, User.GlobalRole.USER));
        when(reportRepository.findForClaimUpdateById(10L))
                .thenReturn(Optional.of(sampleReport(10L, ReportType.FOUND, ReportStatus.CLOSED, sampleUser(8L, User.GlobalRole.USER), null)));

        assertThatThrownBy(() -> claimService.create(createRequest(10L, null)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
    }

    @Test
    void create_onOwnReport_returnsConflict() {
        User claimant = sampleUser(7L, User.GlobalRole.USER);
        when(currentUserService.requireCurrentUser()).thenReturn(claimant);
        when(reportRepository.findForClaimUpdateById(10L))
                .thenReturn(Optional.of(sampleReport(10L, ReportType.FOUND, ReportStatus.PUBLISHED, claimant, null)));

        assertThatThrownBy(() -> claimService.create(createRequest(10L, null)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
    }

    @Test
    void create_whenActiveClaimAlreadyExists_returnsConflict() {
        User claimant = sampleUser(7L, User.GlobalRole.USER);
        ItemReport found = sampleReport(10L, ReportType.FOUND, ReportStatus.PUBLISHED, sampleUser(8L, User.GlobalRole.USER), null);
        when(currentUserService.requireCurrentUser()).thenReturn(claimant);
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(found));
        when(claimRepository.findByClaimantIdAndItemReportId(7L, 10L))
                .thenReturn(Optional.of(sampleClaim(50L, claimant, found, null, ClaimStatus.PENDING)));

        assertThatThrownBy(() -> claimService.create(createRequest(10L, null)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
        verify(claimRepository, never()).saveAndFlush(any());
    }

    @Test
    void create_withSuggestionBelongingToClaimantsLostReport_linksSuggestion() {
        User claimant = sampleUser(7L, User.GlobalRole.USER);
        ItemReport found = sampleReport(10L, ReportType.FOUND, ReportStatus.PUBLISHED, sampleUser(8L, User.GlobalRole.USER), null);
        ItemReport lost = sampleReport(11L, ReportType.LOST, ReportStatus.PUBLISHED, claimant, null);
        MatchSuggestion suggestion = sampleSuggestion(20L, lost, found, MatchStatus.PENDING);
        when(currentUserService.requireCurrentUser()).thenReturn(claimant);
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(found));
        when(claimRepository.findByClaimantIdAndItemReportId(7L, 10L)).thenReturn(Optional.empty());
        when(matchRepository.findById(20L)).thenReturn(Optional.of(suggestion));
        when(claimRepository.saveAndFlush(any(OwnershipClaim.class))).thenAnswer(inv -> inv.getArgument(0));

        MyClaimDetailResponse response = claimService.create(createRequest(10L, 20L));

        assertThat(response.matchSuggestionId()).isEqualTo(20L);
    }

    @Test
    void create_withoutSuggestionId_linksClaimantsBestUsableMatch() {
        User claimant = sampleUser(7L, User.GlobalRole.USER);
        ItemReport found = sampleReport(10L, ReportType.FOUND, ReportStatus.PUBLISHED, sampleUser(8L, User.GlobalRole.USER), null);
        MatchSuggestion weaker = sampleSuggestion(20L,
                sampleReport(11L, ReportType.LOST, ReportStatus.PUBLISHED, claimant, null), found, MatchStatus.PENDING);
        weaker.setSimilarityScore(new BigDecimal("0.7000"));
        MatchSuggestion best = sampleSuggestion(21L,
                sampleReport(13L, ReportType.LOST, ReportStatus.PUBLISHED, claimant, null), found, MatchStatus.PENDING);
        MatchSuggestion expired = sampleSuggestion(22L,
                sampleReport(15L, ReportType.LOST, ReportStatus.PUBLISHED, claimant, null), found, MatchStatus.EXPIRED);
        expired.setSimilarityScore(new BigDecimal("0.9900"));
        MatchSuggestion someoneElses = sampleSuggestion(23L, sampleReport(17L, ReportType.LOST, ReportStatus.PUBLISHED,
                sampleUser(9L, User.GlobalRole.USER), null), found, MatchStatus.PENDING);
        someoneElses.setSimilarityScore(new BigDecimal("1.0000"));
        when(currentUserService.requireCurrentUser()).thenReturn(claimant);
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(found));
        when(claimRepository.findByClaimantIdAndItemReportId(7L, 10L)).thenReturn(Optional.empty());
        when(matchRepository.findWithReportersByFoundReportId(10L))
                .thenReturn(List.of(weaker, someoneElses, best, expired));
        when(claimRepository.saveAndFlush(any(OwnershipClaim.class))).thenAnswer(inv -> inv.getArgument(0));

        assertThat(claimService.create(createRequest(10L, null)).matchSuggestionId()).isEqualTo(21L);
    }

    @Test
    void create_withSuggestionOfAnotherUser_isRejected() {
        User claimant = sampleUser(7L, User.GlobalRole.USER);
        ItemReport found = sampleReport(10L, ReportType.FOUND, ReportStatus.PUBLISHED, sampleUser(8L, User.GlobalRole.USER), null);
        ItemReport otherLost = sampleReport(11L, ReportType.LOST, ReportStatus.PUBLISHED, sampleUser(9L, User.GlobalRole.USER), null);
        when(currentUserService.requireCurrentUser()).thenReturn(claimant);
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(found));
        when(claimRepository.findByClaimantIdAndItemReportId(7L, 10L)).thenReturn(Optional.empty());
        when(matchRepository.findById(20L)).thenReturn(Optional.of(sampleSuggestion(20L, otherLost, found, MatchStatus.PENDING)));

        assertThatThrownBy(() -> claimService.create(createRequest(10L, 20L)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void create_withExpiredSuggestion_isRejected() {
        User claimant = sampleUser(7L, User.GlobalRole.USER);
        ItemReport found = sampleReport(10L, ReportType.FOUND, ReportStatus.PUBLISHED, sampleUser(8L, User.GlobalRole.USER), null);
        ItemReport lost = sampleReport(11L, ReportType.LOST, ReportStatus.PUBLISHED, claimant, null);
        when(currentUserService.requireCurrentUser()).thenReturn(claimant);
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(found));
        when(claimRepository.findByClaimantIdAndItemReportId(7L, 10L)).thenReturn(Optional.empty());
        when(matchRepository.findById(20L)).thenReturn(Optional.of(sampleSuggestion(20L, lost, found, MatchStatus.EXPIRED)));

        assertThatThrownBy(() -> claimService.create(createRequest(10L, 20L)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    // --- Sahip erişimi ---

    @Test
    void getMyClaim_byAnotherUser_isForbidden() {
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L, User.GlobalRole.USER),
                sampleReport(10L, ReportType.FOUND, ReportStatus.PUBLISHED, sampleUser(8L, User.GlobalRole.USER), null),
                null, ClaimStatus.PENDING);
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(9L, User.GlobalRole.USER));
        when(claimRepository.findById(50L)).thenReturn(Optional.of(claim));

        assertThatThrownBy(() -> claimService.getMyClaim(50L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    void cancel_byOwner_movesPendingToCancelled() {
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L, User.GlobalRole.USER),
                sampleReport(10L, ReportType.FOUND, ReportStatus.PUBLISHED, sampleUser(8L, User.GlobalRole.USER), null),
                null, ClaimStatus.PENDING);
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(7L, User.GlobalRole.USER));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));

        MyClaimDetailResponse response = claimService.cancel(50L);

        assertThat(response.status()).isEqualTo(ClaimStatus.CANCELLED);
        assertThat(claim.getStatus()).isEqualTo(ClaimStatus.CANCELLED);
    }

    @Test
    void cancel_byAnotherUser_isForbidden() {
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L, User.GlobalRole.USER),
                sampleReport(10L, ReportType.FOUND, ReportStatus.PUBLISHED, sampleUser(8L, User.GlobalRole.USER), null),
                null, ClaimStatus.PENDING);
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(9L, User.GlobalRole.USER));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));

        assertThatThrownBy(() -> claimService.cancel(50L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    void cancel_onCompletedClaim_returnsConflict() {
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L, User.GlobalRole.USER),
                sampleReport(10L, ReportType.FOUND, ReportStatus.CLOSED, sampleUser(8L, User.GlobalRole.USER), null),
                null, ClaimStatus.COMPLETED);
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(7L, User.GlobalRole.USER));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));

        assertThatThrownBy(() -> claimService.cancel(50L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
    }

    // --- Yönetim ---

    @Test
    void approve_pendingClaim_approvesAndRejectsOtherPendingClaims() {
        User manager = sampleUser(9L, User.GlobalRole.USER);
        User claimant = sampleUser(7L, User.GlobalRole.USER);
        Institution institution = sampleInstitution(3L);
        ItemReport report = sampleReport(10L, ReportType.FOUND, ReportStatus.PUBLISHED, sampleUser(8L, User.GlobalRole.USER), institution);
        OwnershipClaim claim = sampleClaim(50L, claimant, report, institution, ClaimStatus.PENDING);
        OwnershipClaim other = sampleClaim(51L, sampleUser(6L, User.GlobalRole.USER), report, institution, ClaimStatus.PENDING);
        when(currentUserService.requireCurrentUser()).thenReturn(manager);
        when(claimRepository.findReportIdForClaim(50L)).thenReturn(Optional.of(10L));
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(report));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));
        when(claimRepository.existsByItemReportIdAndStatus(10L, ClaimStatus.APPROVED)).thenReturn(false);
        when(claimRepository.existsByItemReportIdAndStatus(10L, ClaimStatus.COMPLETED)).thenReturn(false);
        when(claimRepository.findByItemReportId(10L)).thenReturn(List.of(claim, other));

        AdminClaimDetailResponse response = claimService.approve(50L, "  uygun  ");

        assertThat(response.status()).isEqualTo(ClaimStatus.APPROVED);
        assertThat(response.decidedBy()).isEqualTo(9L);
        assertThat(response.decisionNote()).isEqualTo("uygun");
        assertThat(other.getStatus()).isEqualTo(ClaimStatus.REJECTED);
        assertThat(other.getDecisionNote()).contains("otomatik");
        verify(claimRepository).flush();
        verify(notificationService).notifyClaimApproved(claim);
        verify(notificationService).notifyClaimAutoRejected(other, false);
    }

    @Test
    void approve_whenAnotherApprovedClaimExists_returnsConflict() {
        User manager = sampleUser(9L, User.GlobalRole.USER);
        ItemReport report = sampleReport(10L, ReportType.FOUND, ReportStatus.PUBLISHED, sampleUser(8L, User.GlobalRole.USER), null);
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L, User.GlobalRole.USER), report, null, ClaimStatus.PENDING);
        when(currentUserService.requireCurrentUser()).thenReturn(manager);
        when(claimRepository.findReportIdForClaim(50L)).thenReturn(Optional.of(10L));
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(report));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));
        when(claimRepository.existsByItemReportIdAndStatus(10L, ClaimStatus.APPROVED)).thenReturn(true);

        assertThatThrownBy(() -> claimService.approve(50L, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
        assertThat(claim.getStatus()).isEqualTo(ClaimStatus.PENDING);
    }

    @Test
    void approve_whenReportNotPublished_returnsConflict() {
        User manager = sampleUser(9L, User.GlobalRole.USER);
        ItemReport closed = sampleReport(10L, ReportType.FOUND, ReportStatus.CLOSED, sampleUser(8L, User.GlobalRole.USER), null);
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L, User.GlobalRole.USER), closed, null, ClaimStatus.PENDING);
        when(currentUserService.requireCurrentUser()).thenReturn(manager);
        when(claimRepository.findReportIdForClaim(50L)).thenReturn(Optional.of(10L));
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(closed));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));

        assertThatThrownBy(() -> claimService.approve(50L, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
    }

    @Test
    void approve_noteTooLong_isRejectedAtServiceLayer() {
        User manager = sampleUser(9L, User.GlobalRole.USER);
        ItemReport report = sampleReport(10L, ReportType.FOUND, ReportStatus.PUBLISHED, sampleUser(8L, User.GlobalRole.USER), null);
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L, User.GlobalRole.USER), report, null, ClaimStatus.PENDING);
        when(currentUserService.requireCurrentUser()).thenReturn(manager);
        when(claimRepository.findReportIdForClaim(50L)).thenReturn(Optional.of(10L));
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(report));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));

        assertThatThrownBy(() -> claimService.approve(50L, "a".repeat(1001)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void reject_pendingClaim_setsRejectedWithDecisionInfo() {
        User manager = sampleUser(9L, User.GlobalRole.USER);
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L, User.GlobalRole.USER),
                sampleReport(10L, ReportType.FOUND, ReportStatus.PUBLISHED, sampleUser(8L, User.GlobalRole.USER), null),
                null, ClaimStatus.PENDING);
        when(currentUserService.requireCurrentUser()).thenReturn(manager);
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));

        AdminClaimDetailResponse response = claimService.reject(50L, "kanıt yetersiz");

        assertThat(response.status()).isEqualTo(ClaimStatus.REJECTED);
        assertThat(response.decisionNote()).isEqualTo("kanıt yetersiz");
        assertThat(claim.getDecidedAt()).isNotNull();
    }

    @Test
    void reject_nonPendingClaim_returnsConflict() {
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L, User.GlobalRole.USER),
                sampleReport(10L, ReportType.FOUND, ReportStatus.PUBLISHED, sampleUser(8L, User.GlobalRole.USER), null),
                null, ClaimStatus.APPROVED);
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(9L, User.GlobalRole.USER));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));

        assertThatThrownBy(() -> claimService.reject(50L, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
    }

    @Test
    void approve_ownClaim_isForbiddenAndStaysPending() {
        User manager = sampleUser(9L, User.GlobalRole.USER);
        ItemReport report = sampleReport(10L, ReportType.FOUND, ReportStatus.PUBLISHED,
                sampleUser(8L, User.GlobalRole.USER), null);
        OwnershipClaim claim = sampleClaim(50L, manager, report, null, ClaimStatus.PENDING);
        when(currentUserService.requireCurrentUser()).thenReturn(manager);
        when(claimRepository.findReportIdForClaim(50L)).thenReturn(Optional.of(10L));
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(report));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));

        assertThatThrownBy(() -> claimService.approve(50L, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
        assertThat(claim.getStatus()).isEqualTo(ClaimStatus.PENDING);
    }

    @Test
    void revokeApproval_rejectsClaimAndReopensOnlyAutoRejectedClaims() {
        ItemReport report = sampleReport(10L, ReportType.FOUND, ReportStatus.PUBLISHED,
                sampleUser(8L, User.GlobalRole.USER), null);
        OwnershipClaim approved = sampleClaim(50L, sampleUser(7L, User.GlobalRole.USER), report, null,
                ClaimStatus.APPROVED);
        OwnershipClaim autoRejected = sampleClaim(51L, sampleUser(6L, User.GlobalRole.USER), report, null,
                ClaimStatus.REJECTED);
        autoRejected.setDecisionNote(ClaimService.AUTO_REJECT_NOTE);
        OwnershipClaim manuallyRejected = sampleClaim(52L, sampleUser(5L, User.GlobalRole.USER), report, null,
                ClaimStatus.REJECTED);
        manuallyRejected.setDecisionNote("kanıt yetersiz");
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(9L, User.GlobalRole.USER));
        when(claimRepository.findReportIdForClaim(50L)).thenReturn(Optional.of(10L));
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(report));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(approved));
        when(claimRepository.findByItemReportId(10L))
                .thenReturn(List.of(approved, autoRejected, manuallyRejected));

        AdminClaimDetailResponse response = claimService.revokeApproval(50L, "teslim almaya gelmedi");

        assertThat(response.status()).isEqualTo(ClaimStatus.REJECTED);
        assertThat(autoRejected.getStatus()).isEqualTo(ClaimStatus.PENDING);
        assertThat(autoRejected.getDecisionNote()).isNull();
        assertThat(manuallyRejected.getStatus()).isEqualTo(ClaimStatus.REJECTED);
        verify(notificationService).notifyClaimRejected(approved);
    }

    @Test
    void revokeApproval_onPendingClaim_returnsConflict() {
        ItemReport report = sampleReport(10L, ReportType.FOUND, ReportStatus.PUBLISHED,
                sampleUser(8L, User.GlobalRole.USER), null);
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L, User.GlobalRole.USER), report, null,
                ClaimStatus.PENDING);
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(9L, User.GlobalRole.USER));
        when(claimRepository.findReportIdForClaim(50L)).thenReturn(Optional.of(10L));
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(report));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));

        assertThatThrownBy(() -> claimService.revokeApproval(50L, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
    }

    @Test
    void getAdminDetail_callsAccessCheck_whenForbiddenPropagates() {
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L, User.GlobalRole.USER),
                sampleReport(10L, ReportType.FOUND, ReportStatus.PUBLISHED, sampleUser(8L, User.GlobalRole.USER), sampleInstitution(3L)),
                sampleInstitution(3L), ClaimStatus.PENDING);
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(9L, User.GlobalRole.USER));
        when(claimRepository.findById(50L)).thenReturn(Optional.of(claim));
        org.mockito.Mockito.doThrow(ApiException.forbidden("Bu talep üzerinde yönetim yetkiniz yok."))
                .when(accessService).assertCanManageClaim(any(), any());

        assertThatThrownBy(() -> claimService.getAdminDetail(50L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listForAdmin_usesScopeAndValidatesSort() {
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(1L, User.GlobalRole.SUPER_ADMIN));
        when(accessService.resolveScope(any(), any())).thenReturn(null);
        when(claimRepository.findAll(any(Specification.class), any(Pageable.class))).thenReturn(new PageImpl<>(List.of()));

        Page<?> result = claimService.listForAdmin(null, null, null, PageRequest.of(0, 20));

        assertThat(result.getTotalElements()).isZero();
        assertThatThrownBy(() -> claimService.listForAdmin(null, null, null,
                PageRequest.of(0, 20, Sort.by("verificationDetails"))))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    // --- Servis katmanı doğrulama ve çakışma yönetimi (6.2) ---

    @Test
    void create_blankOrTooLongTextFields_areRejectedAtServiceLayer() {
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(7L, User.GlobalRole.USER));

        assertThatThrownBy(() -> claimService.create(new ClaimCreateRequest(10L, null, "   ", "doğrulama",
                List.of())))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThatThrownBy(() -> claimService.create(new ClaimCreateRequest(10L, null, "açıklama", "  ",
                List.of())))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThatThrownBy(() -> claimService.create(new ClaimCreateRequest(10L, null, "a".repeat(4001),
                "doğrulama", List.of())))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
        verify(reportRepository, never()).findForClaimUpdateById(anyLong());
    }

    @Test
    void create_blankOrTooLongEvidenceDescription_isRejectedAtServiceLayer() {
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(7L, User.GlobalRole.USER));

        assertThatThrownBy(() -> claimService.create(new ClaimCreateRequest(10L, null, "açıklama", "doğrulama",
                List.of(new ClaimEvidenceTextRequest("   ")))))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThatThrownBy(() -> claimService.create(new ClaimCreateRequest(10L, null, "açıklama", "doğrulama",
                List.of(new ClaimEvidenceTextRequest("b".repeat(1001))))))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
        verify(reportRepository, never()).findForClaimUpdateById(anyLong());
    }

    @Test
    void create_afterCancelledClaim_returnsConflictConsistentWithUniquePolicy() {
        User claimant = sampleUser(7L, User.GlobalRole.USER);
        ItemReport found = sampleReport(10L, ReportType.FOUND, ReportStatus.PUBLISHED,
                sampleUser(8L, User.GlobalRole.USER), null);
        when(currentUserService.requireCurrentUser()).thenReturn(claimant);
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(found));
        when(claimRepository.findByClaimantIdAndItemReportId(7L, 10L))
                .thenReturn(Optional.of(sampleClaim(50L, claimant, found, null, ClaimStatus.CANCELLED)));

        assertThatThrownBy(() -> claimService.create(new ClaimCreateRequest(10L, null, "açıklama",
                "doğrulama", List.of())))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
    }

    @Test
    void approve_optimisticLockConflictOnFlush_returnsConflictInsteadOfSuccess() {
        User manager = sampleUser(9L, User.GlobalRole.USER);
        ItemReport report = sampleReport(10L, ReportType.FOUND, ReportStatus.PUBLISHED,
                sampleUser(8L, User.GlobalRole.USER), null);
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L, User.GlobalRole.USER), report, null, ClaimStatus.PENDING);
        when(currentUserService.requireCurrentUser()).thenReturn(manager);
        when(claimRepository.findReportIdForClaim(50L)).thenReturn(Optional.of(10L));
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(report));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));
        when(claimRepository.existsByItemReportIdAndStatus(10L, ClaimStatus.APPROVED)).thenReturn(false);
        when(claimRepository.existsByItemReportIdAndStatus(10L, ClaimStatus.COMPLETED)).thenReturn(false);
        when(claimRepository.findByItemReportId(10L)).thenReturn(List.of(claim));
        org.mockito.Mockito.doThrow(new org.springframework.orm.ObjectOptimisticLockingFailureException(
                "OwnershipClaim", 50L)).when(claimRepository).flush();

        assertThatThrownBy(() -> claimService.approve(50L, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
    }

    // --- Yardımcılar ---

    private static ClaimCreateRequest createRequest(Long reportId, Long suggestionId) {
        return new ClaimCreateRequest(reportId, suggestionId, "Cüzdan bana ait",
                "İç dikişi kırmızı", List.of());
    }

    private static MatchSuggestion sampleSuggestion(Long id, ItemReport lost, ItemReport found, MatchStatus status) {
        MatchSuggestion suggestion = new MatchSuggestion();
        ReflectionTestUtils.setField(suggestion, "id", id);
        suggestion.setLostReport(lost);
        suggestion.setFoundReport(found);
        suggestion.setSimilarityScore(new BigDecimal("0.9000"));
        suggestion.setStatus(status);
        return suggestion;
    }

    private static OwnershipClaim sampleClaim(Long id, User claimant, ItemReport report, Institution institution,
                                        ClaimStatus status) {
        OwnershipClaim claim = new OwnershipClaim();
        ReflectionTestUtils.setField(claim, "id", id);
        claim.setClaimant(claimant);
        claim.setItemReport(report);
        claim.setInstitution(institution);
        claim.setStatus(status);
        claim.setJustification("açıklama");
        claim.setVerificationDetails("doğrulama");
        return claim;
    }

    private static ItemReport sampleReport(Long id, ReportType type, ReportStatus status, User reporter, Institution institution) {
        ItemReport report = new ItemReport();
        ReflectionTestUtils.setField(report, "id", id);
        report.setType(type);
        report.setStatus(status);
        report.setReporter(reporter);
        report.setInstitution(institution);
        report.setTitle("İlan " + id);
        return report;
    }

    private static Institution sampleInstitution(Long id) {
        Institution institution = new Institution();
        ReflectionTestUtils.setField(institution, "id", id);
        institution.setName("Kurum " + id);
        return institution;
    }

    private static User sampleUser(Long id, User.GlobalRole role) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", id);
        user.setFullName("Kullanıcı " + id);
        user.setEmail("user" + id + "@example.com");
        user.setGlobalRole(role);
        return user;
    }
}
