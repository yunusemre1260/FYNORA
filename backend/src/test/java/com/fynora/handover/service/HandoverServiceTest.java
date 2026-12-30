package com.fynora.handover.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fynora.claim.dto.AdminClaimDetailResponse;
import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.claim.repository.ClaimEvidenceRepository;
import com.fynora.claim.repository.OwnershipClaimRepository;
import com.fynora.claim.service.ClaimAccessService;
import com.fynora.claim.service.ClaimResponseMapper;
import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.fynora.handover.entity.Handover;
import com.fynora.handover.entity.Handover.HandoverStatus;
import com.fynora.handover.repository.HandoverRepository;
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
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class HandoverServiceTest {

    @Mock
    private OwnershipClaimRepository claimRepository;
    @Mock
    private HandoverRepository handoverRepository;
    @Mock
    private ItemReportRepository reportRepository;
    @Mock
    private MatchSuggestionRepository matchRepository;
    @Mock
    private ClaimEvidenceRepository evidenceRepository;
    @Mock
    private ClaimAccessService accessService;
    @Mock
    private CurrentUserService currentUserService;
    @Mock
    private com.fynora.notification.service.NotificationService notificationService;

    private HandoverService handoverService;

    @BeforeEach
    void setUp() {
        ClaimResponseMapper mapper = new ClaimResponseMapper(evidenceRepository, handoverRepository,
                org.mockito.Mockito.mock(com.fynora.claim.repository.DirectHandoverRepository.class));
        handoverService = new HandoverService(claimRepository, handoverRepository, reportRepository, matchRepository,
                accessService, mapper, currentUserService, notificationService);
        lenient().when(evidenceRepository.findByClaimIdOrderByIdAsc(anyLong())).thenReturn(List.of());
    }

    @Test
    void completeHandover_approvedClaim_completesClaimClosesReportAndAcceptsSuggestion() {
        User manager = sampleUser(9L);
        User claimant = sampleUser(7L);
        User reporter = sampleUser(8L);
        ItemReport report = sampleReport(10L, ReportStatus.PUBLISHED);
        report.setReporter(reporter);
        OwnershipClaim claim = sampleClaim(50L, claimant, report, ClaimStatus.APPROVED);
        MatchSuggestion linked = sampleSuggestion(20L, sampleReport(11L, ReportStatus.PUBLISHED), report, MatchStatus.PENDING);
        linked.getLostReport().setReporter(claimant);
        claim.setMatchSuggestion(linked);
        // Başka kullanıcının aynı ilana ait PENDING önerisi: kabul edilmemeli, EXPIRED olmalı.
        MatchSuggestion otherPendingSuggestion = sampleSuggestion(21L, sampleReport(12L, ReportStatus.PUBLISHED),
                report, MatchStatus.PENDING);
        otherPendingSuggestion.getLostReport().setReporter(sampleUser(6L));
        // Yönetici tarafından reddedilmiş öneri: kararı ve meta verisi korunmalı.
        MatchSuggestion rejectedSuggestion = sampleSuggestion(22L, sampleReport(13L, ReportStatus.PUBLISHED),
                report, MatchStatus.REJECTED);
        rejectedSuggestion.getLostReport().setReporter(sampleUser(5L));
        User rejectingManager = sampleUser(4L);
        rejectedSuggestion.setDecidedBy(rejectingManager);
        rejectedSuggestion.setDecisionNote("yanlış eşleşme");
        java.time.Instant rejectedAt = java.time.Instant.parse("2026-12-02T10:00:00Z");
        rejectedSuggestion.setDecidedAt(rejectedAt);
        // Kapanan kayıp ilanının başka buluntuyla bekleyen önerisi de düşmeli.
        MatchSuggestion lostElsewhere = sampleSuggestion(23L, linked.getLostReport(),
                sampleReport(14L, ReportStatus.PUBLISHED), MatchStatus.PENDING);
        when(matchRepository.findByLostReportIdAndStatus(11L, MatchStatus.PENDING)).thenReturn(List.of(lostElsewhere));
        OwnershipClaim otherPending = sampleClaim(51L, sampleUser(6L), report, ClaimStatus.PENDING);
        OwnershipClaim otherApproved = sampleClaim(52L, sampleUser(5L), report, ClaimStatus.APPROVED);

        when(currentUserService.requireCurrentUser()).thenReturn(manager);
        when(claimRepository.findReportIdForClaim(50L)).thenReturn(Optional.of(10L));
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(report));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));
        when(handoverRepository.existsByClaimId(50L)).thenReturn(false);
        java.util.concurrent.atomic.AtomicReference<Handover> savedHolder = new java.util.concurrent.atomic.AtomicReference<>();
        when(handoverRepository.saveAndFlush(any(Handover.class))).thenAnswer(inv -> {
            Handover handover = inv.getArgument(0);
            ReflectionTestUtils.setField(handover, "id", 300L);
            savedHolder.set(handover);
            return handover;
        });
        when(handoverRepository.findByClaimId(50L)).thenAnswer(inv -> Optional.ofNullable(savedHolder.get()));
        when(matchRepository.findWithReportersByFoundReportId(10L))
                .thenReturn(List.of(linked, otherPendingSuggestion, rejectedSuggestion));
        when(matchRepository.findByFoundReportIdAndStatus(10L, MatchStatus.PENDING))
                .thenReturn(List.of(otherPendingSuggestion));
        when(claimRepository.findByItemReportId(10L)).thenReturn(List.of(claim, otherPending, otherApproved));

        AdminClaimDetailResponse response = handoverService.completeHandover(50L, "  karşılıklı tutanak  ");

        assertThat(claim.getStatus()).isEqualTo(ClaimStatus.COMPLETED);
        assertThat(report.getStatus()).isEqualTo(ReportStatus.CLOSED);
        assertThat(linked.getStatus()).isEqualTo(MatchStatus.ACCEPTED);
        assertThat(linked.getLostReport().getStatus()).isEqualTo(ReportStatus.CLOSED);
        assertThat(lostElsewhere.getStatus()).isEqualTo(MatchStatus.EXPIRED);
        assertThat(otherPendingSuggestion.getLostReport().getStatus()).isEqualTo(ReportStatus.PUBLISHED);
        assertThat(otherPendingSuggestion.getStatus()).isEqualTo(MatchStatus.EXPIRED);
        assertThat(rejectedSuggestion.getStatus()).isEqualTo(MatchStatus.REJECTED);
        assertThat(rejectedSuggestion.getDecidedBy()).isSameAs(rejectingManager);
        assertThat(rejectedSuggestion.getDecidedAt()).isEqualTo(rejectedAt);
        assertThat(rejectedSuggestion.getDecisionNote()).isEqualTo("yanlış eşleşme");
        assertThat(otherPending.getStatus()).isEqualTo(ClaimStatus.REJECTED);
        assertThat(otherApproved.getStatus()).isEqualTo(ClaimStatus.REJECTED);
        assertThat(response.status()).isEqualTo(ClaimStatus.COMPLETED);
        assertThat(response.evidences()).isEmpty();
        assertThat(response.handover()).isNotNull();
        assertThat(response.handover().status()).isEqualTo(HandoverStatus.COMPLETED);
        assertThat(response.handover().handedOverAt()).isNotNull();
        assertThat(response.handover().notes()).isEqualTo("karşılıklı tutanak");
        assertThat(response.handover().performedBy()).isEqualTo(9L);
        assertThat(response.handover().receivedBy()).isEqualTo(7L);
        assertThat(response.handover().confirmationCode()).isNotBlank();
        verify(claimRepository).flush();
        verify(notificationService).notifyHandoverCompleted(claim);
        verify(notificationService).notifyClaimAutoRejected(otherPending, true);
        verify(notificationService).notifyClaimAutoRejected(otherApproved, true);
    }

    @Test
    void completeHandover_ownClaim_isForbidden() {
        User manager = sampleUser(9L);
        OwnershipClaim claim = sampleClaim(50L, manager, sampleReport(10L, ReportStatus.PUBLISHED),
                ClaimStatus.APPROVED);
        when(currentUserService.requireCurrentUser()).thenReturn(manager);
        when(claimRepository.findReportIdForClaim(50L)).thenReturn(Optional.of(10L));
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(claim.getItemReport()));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));

        assertThatThrownBy(() -> handoverService.completeHandover(50L, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
        verify(handoverRepository, never()).saveAndFlush(any());
    }

    @Test
    void completeHandover_whenClaimNotApproved_isRejected() {
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L), sampleReport(10L, ReportStatus.PUBLISHED),
                ClaimStatus.PENDING);
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(9L));
        when(claimRepository.findReportIdForClaim(50L)).thenReturn(Optional.of(10L));
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(claim.getItemReport()));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));

        assertThatThrownBy(() -> handoverService.completeHandover(50L, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
        verify(handoverRepository, never()).saveAndFlush(any());
        assertThat(claim.getStatus()).isEqualTo(ClaimStatus.PENDING);
    }

    @Test
    void completeHandover_forClaimAlreadyCompleted_isRejected() {
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L), sampleReport(10L, ReportStatus.CLOSED),
                ClaimStatus.COMPLETED);
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(9L));
        when(claimRepository.findReportIdForClaim(50L)).thenReturn(Optional.of(10L));
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(claim.getItemReport()));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));

        assertThatThrownBy(() -> handoverService.completeHandover(50L, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
    }

    @Test
    void completeHandover_byManagerOfAnotherInstitution_isForbidden() {
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L), sampleReport(10L, ReportStatus.PUBLISHED),
                ClaimStatus.APPROVED);
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(9L));
        when(claimRepository.findReportIdForClaim(50L)).thenReturn(Optional.of(10L));
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(claim.getItemReport()));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));
        doThrow(ApiException.forbidden("Bu talep üzerinde yönetim yetkiniz yok."))
                .when(accessService).assertCanManageClaim(any(), any());

        assertThatThrownBy(() -> handoverService.completeHandover(50L, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
        verify(handoverRepository, never()).saveAndFlush(any());
    }

    @Test
    void completeHandover_whenReportNotPublished_returnsConflict() {
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L), sampleReport(10L, ReportStatus.CLOSED),
                ClaimStatus.APPROVED);
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(9L));
        when(claimRepository.findReportIdForClaim(50L)).thenReturn(Optional.of(10L));
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(claim.getItemReport()));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));
        when(handoverRepository.existsByClaimId(50L)).thenReturn(false);

        assertThatThrownBy(() -> handoverService.completeHandover(50L, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
        verify(handoverRepository, never()).saveAndFlush(any());
    }

    @Test
    void completeHandover_whenHandoverAlreadyExists_returnsConflict() {
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L), sampleReport(10L, ReportStatus.PUBLISHED),
                ClaimStatus.APPROVED);
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(9L));
        when(claimRepository.findReportIdForClaim(50L)).thenReturn(Optional.of(10L));
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(claim.getItemReport()));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));
        when(handoverRepository.existsByClaimId(50L)).thenReturn(true);

        assertThatThrownBy(() -> handoverService.completeHandover(50L, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
    }

    @Test
    void completeHandover_notesTooLong_isRejectedAtServiceLayer() {
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L), sampleReport(10L, ReportStatus.PUBLISHED),
                ClaimStatus.APPROVED);
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(9L));
        when(claimRepository.findReportIdForClaim(50L)).thenReturn(Optional.of(10L));
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(claim.getItemReport()));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));
        when(handoverRepository.existsByClaimId(50L)).thenReturn(false);

        assertThatThrownBy(() -> handoverService.completeHandover(50L, "a".repeat(1001)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void completeHandover_doesNotAcceptSuggestionsOfOtherUsers() {
        User manager = sampleUser(9L);
        User claimant = sampleUser(7L);
        ItemReport report = sampleReport(10L, ReportStatus.PUBLISHED);
        OwnershipClaim claim = sampleClaim(50L, claimant, report, ClaimStatus.APPROVED);
        MatchSuggestion otherUserSuggestion = sampleSuggestion(21L, sampleReport(12L, ReportStatus.PUBLISHED),
                report, MatchStatus.PENDING);
        otherUserSuggestion.getLostReport().setReporter(sampleUser(6L));
        // Talebin sahibine ait olsa bile önceden EXPIRED olmuş öneri kabul edilmemelidir.
        MatchSuggestion expiredRelated = sampleSuggestion(22L, sampleReport(13L, ReportStatus.PUBLISHED),
                report, MatchStatus.EXPIRED);
        expiredRelated.getLostReport().setReporter(claimant);
        when(currentUserService.requireCurrentUser()).thenReturn(manager);
        when(claimRepository.findReportIdForClaim(50L)).thenReturn(Optional.of(10L));
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(report));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));
        when(handoverRepository.existsByClaimId(50L)).thenReturn(false);
        when(handoverRepository.saveAndFlush(any(Handover.class))).thenAnswer(inv -> inv.getArgument(0));
        when(handoverRepository.findByClaimId(50L)).thenReturn(Optional.empty());
        when(matchRepository.findWithReportersByFoundReportId(10L))
                .thenReturn(List.of(otherUserSuggestion, expiredRelated));
        when(matchRepository.findByFoundReportIdAndStatus(10L, MatchStatus.PENDING))
                .thenReturn(List.of(otherUserSuggestion));
        when(claimRepository.findByItemReportId(10L)).thenReturn(List.of(claim));

        handoverService.completeHandover(50L, null);

        // Başka kullanıcının eşleşmesi kabul edilmez; ilan kapatıldığı için EXPIRED olur.
        assertThat(otherUserSuggestion.getStatus()).isEqualTo(MatchStatus.EXPIRED);
        // Daha önce EXPIRED olmuş ilgili eşleşme de ACCEPTED'a çevrilmez.
        assertThat(expiredRelated.getStatus()).isEqualTo(MatchStatus.EXPIRED);
    }

    @Test
    void completeHandover_withoutLinkedMatch_closesTheOnlyMatchingLostReport() {
        MatchSuggestion only = sampleSuggestion(20L, sampleReport(11L, ReportStatus.PUBLISHED), null, MatchStatus.PENDING);

        completeWithSuggestions(only);

        assertThat(only.getStatus()).isEqualTo(MatchStatus.ACCEPTED);
        assertThat(only.getLostReport().getStatus()).isEqualTo(ReportStatus.CLOSED);
    }

    @Test
    void completeHandover_withTwoMatchingLostReports_leavesBothOpen() {
        // Hangi kayıp ilanının teslim edildiği bilinemez; yanlış ilan kapatılmamalıdır.
        MatchSuggestion first = sampleSuggestion(20L, sampleReport(11L, ReportStatus.PUBLISHED), null, MatchStatus.PENDING);
        MatchSuggestion second = sampleSuggestion(21L, sampleReport(13L, ReportStatus.PUBLISHED), null, MatchStatus.PENDING);

        completeWithSuggestions(first, second);

        assertThat(first.getLostReport().getStatus()).isEqualTo(ReportStatus.PUBLISHED);
        assertThat(second.getLostReport().getStatus()).isEqualTo(ReportStatus.PUBLISHED);
    }

    /** Eşleşmeye bağlı olmayan talebi, sahibinin verilen eşleşmeleri varken teslim eder. */
    private void completeWithSuggestions(MatchSuggestion... suggestions) {
        User claimant = sampleUser(7L);
        ItemReport report = sampleReport(10L, ReportStatus.PUBLISHED);
        OwnershipClaim claim = sampleClaim(50L, claimant, report, ClaimStatus.APPROVED);
        for (MatchSuggestion suggestion : suggestions) {
            suggestion.setFoundReport(report);
            suggestion.getLostReport().setReporter(claimant);
        }
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(9L));
        when(claimRepository.findReportIdForClaim(50L)).thenReturn(Optional.of(10L));
        when(reportRepository.findForClaimUpdateById(10L)).thenReturn(Optional.of(report));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));
        when(handoverRepository.saveAndFlush(any(Handover.class))).thenAnswer(inv -> inv.getArgument(0));
        when(matchRepository.findWithReportersByFoundReportId(10L)).thenReturn(List.of(suggestions));

        handoverService.completeHandover(50L, null);
    }

    private static OwnershipClaim sampleClaim(Long id, User claimant, ItemReport report, ClaimStatus status) {
        OwnershipClaim claim = new OwnershipClaim();
        ReflectionTestUtils.setField(claim, "id", id);
        claim.setClaimant(claimant);
        claim.setItemReport(report);
        claim.setStatus(status);
        claim.setJustification("açıklama");
        claim.setVerificationDetails("doğrulama");
        return claim;
    }

    private static ItemReport sampleReport(Long id, ReportStatus status) {
        ItemReport report = new ItemReport();
        ReflectionTestUtils.setField(report, "id", id);
        report.setTitle("İlan " + id);
        report.setType(id % 2 == 0 ? ReportType.FOUND : ReportType.LOST);
        report.setStatus(status);
        return report;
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

    private static User sampleUser(Long id) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", id);
        user.setFullName("Kullanıcı " + id);
        user.setEmail("user" + id + "@example.com");
        user.setGlobalRole(User.GlobalRole.USER);
        return user;
    }
}
