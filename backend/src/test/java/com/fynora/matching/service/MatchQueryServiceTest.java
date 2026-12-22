package com.fynora.matching.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.fynora.institution.entity.Institution;
import com.fynora.institution.entity.InstitutionMembership;
import com.fynora.institution.repository.InstitutionMembershipRepository;
import com.fynora.institution.service.InstitutionAccessService;
import com.fynora.matching.dto.AdminMatchResponse;
import com.fynora.matching.dto.MatchDetailResponse;
import com.fynora.matching.dto.MatchSummaryResponse;
import com.fynora.matching.entity.MatchSuggestion;
import com.fynora.matching.entity.MatchSuggestion.MatchStatus;
import com.fynora.matching.repository.MatchSuggestionRepository;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.report.repository.ReportPhotoRepository;
import com.fynora.security.CurrentUserService;
import com.fynora.user.entity.User;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
class MatchQueryServiceTest {

    @Mock
    private MatchSuggestionRepository matchRepository;
    @Mock
    private ItemReportRepository reportRepository;
    @Mock
    private ReportPhotoRepository photoRepository;
    @Mock
    private InstitutionMembershipRepository membershipRepository;
    @Mock
    private CurrentUserService currentUserService;

    private MatchQueryService queryService;

    @BeforeEach
    void setUp() {
        queryService = new MatchQueryService(matchRepository, reportRepository, photoRepository,
                new InstitutionAccessService(membershipRepository), currentUserService);
    }

    // --- İlan sahibi ---

    @Test
    void listForMyReport_returnsOnlyVisibleSuggestionsSortedByRepository() {
        User owner = user(7L, User.GlobalRole.USER);
        ItemReport ownLost = report(10L, owner, ReportType.LOST, 3L);
        ItemReport counterFound = report(11L, user(8L, User.GlobalRole.USER), ReportType.FOUND, 3L);
        MatchSuggestion pending = suggestion(100L, ownLost, counterFound, new BigDecimal("0.9000"), MatchStatus.PENDING);
        MatchSuggestion accepted = suggestion(101L, ownLost, counterFound, new BigDecimal("0.8000"), MatchStatus.ACCEPTED);
        MatchSuggestion expired = suggestion(102L, ownLost, counterFound, new BigDecimal("0.7000"), MatchStatus.EXPIRED);
        MatchSuggestion rejected = suggestion(103L, ownLost, counterFound, new BigDecimal("0.7000"), MatchStatus.REJECTED);
        when(currentUserService.requireCurrentUser()).thenReturn(owner);
        when(reportRepository.findById(10L)).thenReturn(Optional.of(ownLost));
        when(matchRepository.findByLostReportIdOrFoundReportIdOrderBySimilarityScoreDesc(10L, 10L))
                .thenReturn(List.of(pending, accepted, expired, rejected));

        List<MatchSummaryResponse> result = queryService.listForMyReport(10L);

        assertThat(result).extracting(MatchSummaryResponse::id).containsExactly(100L, 101L);
        assertThat(result.get(0).counterReportId()).isEqualTo(11L);
        assertThat(result.get(0).counterReportTitle()).isEqualTo("Buluntu ilan 11");
        assertThat(result.get(0).scorePercent()).isEqualTo(90);
        assertThat(result.get(0).confidenceLabel()).isEqualTo("HIGH");
    }

    @Test
    void listForMyReport_byAnotherUser_isForbidden() {
        User stranger = user(8L, User.GlobalRole.USER);
        ItemReport own = report(10L, user(7L, User.GlobalRole.USER), ReportType.LOST, null);
        when(currentUserService.requireCurrentUser()).thenReturn(stranger);
        when(reportRepository.findById(10L)).thenReturn(Optional.of(own));

        assertThatThrownBy(() -> queryService.listForMyReport(10L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    void listForMyReport_missingReport_returnsNotFound() {
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(reportRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> queryService.listForMyReport(99L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void getMyMatchDetail_returnsCounterReportPublicDetailAndBreakdown() {
        User owner = user(7L, User.GlobalRole.USER);
        ItemReport ownFound = report(11L, owner, ReportType.FOUND, 3L);
        ItemReport counterLost = report(10L, user(8L, User.GlobalRole.USER), ReportType.LOST, 3L);
        MatchSuggestion pending = suggestion(100L, counterLost, ownFound, new BigDecimal("0.9000"), MatchStatus.PENDING);
        when(currentUserService.requireCurrentUser()).thenReturn(owner);
        when(reportRepository.findById(11L)).thenReturn(Optional.of(ownFound));
        when(matchRepository.findById(100L)).thenReturn(Optional.of(pending));
        when(photoRepository.findByItemReportIdOrderByDisplayOrderAsc(10L)).thenReturn(List.of());

        MatchDetailResponse result = queryService.getMyMatchDetail(11L, 100L);

        assertThat(result.match().reportId()).isEqualTo(11L);
        assertThat(result.counterReport().id()).isEqualTo(10L);
        assertThat(result.breakdown()).extracting("criterion").contains("CATEGORY");
    }

    @Test
    void getMyMatchDetail_forOtherReportsMatch_returnsNotFound() {
        User owner = user(7L, User.GlobalRole.USER);
        ItemReport ownFound = report(11L, owner, ReportType.FOUND, 3L);
        MatchSuggestion otherPair = suggestion(100L,
                report(10L, user(9L, User.GlobalRole.USER), ReportType.LOST, null),
                report(12L, user(8L, User.GlobalRole.USER), ReportType.FOUND, null),
                new BigDecimal("0.9000"), MatchStatus.PENDING);
        when(currentUserService.requireCurrentUser()).thenReturn(owner);
        when(reportRepository.findById(11L)).thenReturn(Optional.of(ownFound));
        when(matchRepository.findById(100L)).thenReturn(Optional.of(otherPair));

        assertThatThrownBy(() -> queryService.getMyMatchDetail(11L, 100L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void getMyMatchDetail_expiredSuggestion_isHiddenFromOwner() {
        User owner = user(7L, User.GlobalRole.USER);
        ItemReport ownFound = report(11L, owner, ReportType.FOUND, null);
        ItemReport counterLost = report(10L, user(8L, User.GlobalRole.USER), ReportType.LOST, null);
        MatchSuggestion expired = suggestion(100L, counterLost, ownFound, new BigDecimal("0.9000"), MatchStatus.EXPIRED);
        when(currentUserService.requireCurrentUser()).thenReturn(owner);
        when(reportRepository.findById(11L)).thenReturn(Optional.of(ownLost(ownFound)));
        when(matchRepository.findById(100L)).thenReturn(Optional.of(expired));

        assertThatThrownBy(() -> queryService.getMyMatchDetail(11L, 100L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
    }

    // --- Yönetim ---

    @Test
    @SuppressWarnings("unchecked")
    void listForAdmin_superAdmin_hasUnscopedAccess() {
        when(currentUserService.requireCurrentUser()).thenReturn(user(1L, User.GlobalRole.SUPER_ADMIN));
        when(matchRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        Page<AdminMatchResponse> result = queryService.listForAdmin(null, null, PageRequest.of(0, 20));

        assertThat(result.getTotalElements()).isZero();
        verify(membershipRepository, never()).findByUserIdAndRole(anyLong(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void listForAdmin_institutionManager_scopedToManagedInstitutions() {
        Institution institution = institution(3L);
        when(currentUserService.requireCurrentUser()).thenReturn(user(9L, User.GlobalRole.USER));
        when(membershipRepository.findByUserIdAndRole(9L, InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER))
                .thenReturn(List.of(membership(institution, InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER)));
        ItemReport lost = report(10L, user(7L, User.GlobalRole.USER), ReportType.LOST, 3L);
        lost.setInstitution(institution);
        ItemReport found = report(11L, user(8L, User.GlobalRole.USER), ReportType.FOUND, 3L);
        found.setInstitution(institution);
        MatchSuggestion suggestion = suggestion(100L, lost, found, new BigDecimal("0.9000"), MatchStatus.PENDING);
        when(matchRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(suggestion)));

        Page<AdminMatchResponse> result = queryService.listForAdmin(MatchStatus.PENDING, null, PageRequest.of(0, 20));

        assertThat(result.getContent()).hasSize(1);
        assertThat(result.getContent().get(0).lostReport().institutionId()).isEqualTo(3L);
        assertThat(result.getContent().get(0).breakdown()).isNotEmpty();
    }

    @Test
    void listForAdmin_institutionManager_foreignInstitutionFilter_isForbidden() {
        when(currentUserService.requireCurrentUser()).thenReturn(user(9L, User.GlobalRole.USER));
        when(membershipRepository.findByUserIdAndRole(9L, InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER))
                .thenReturn(List.of(membership(institution(3L), InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER)));

        assertThatThrownBy(() -> queryService.listForAdmin(null, 4L, PageRequest.of(0, 20)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    void listForAdmin_regularUserWithoutManagerRole_isForbidden() {
        when(currentUserService.requireCurrentUser()).thenReturn(user(8L, User.GlobalRole.USER));
        when(membershipRepository.findByUserIdAndRole(8L, InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER))
                .thenReturn(List.of());

        assertThatThrownBy(() -> queryService.listForAdmin(null, null, PageRequest.of(0, 20)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    void listForAdmin_invalidSortField_isRejected() {
        when(currentUserService.requireCurrentUser()).thenReturn(user(1L, User.GlobalRole.SUPER_ADMIN));

        assertThatThrownBy(() -> queryService.listForAdmin(null, null,
                PageRequest.of(0, 20, Sort.by("decisionNote"))))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void getAdminDetail_byManagerOfAnotherInstitution_isForbidden() {
        Institution institution = institution(3L);
        MatchSuggestion suggestion = suggestion(100L,
                reportWithInstitution(10L, institution),
                reportWithInstitution(11L, institution),
                new BigDecimal("0.9000"), MatchStatus.PENDING);
        when(currentUserService.requireCurrentUser()).thenReturn(user(9L, User.GlobalRole.USER));
        when(matchRepository.findById(100L)).thenReturn(Optional.of(suggestion));
        when(membershipRepository.findByUserIdAndInstitutionId(9L, 3L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> queryService.getAdminDetail(100L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    void dismiss_pendingSuggestion_marksRejectedWithDecisionMetadata() {
        User manager = user(9L, User.GlobalRole.USER);
        Institution institution = institution(3L);
        MatchSuggestion suggestion = suggestion(100L, reportWithInstitution(10L, institution),
                reportWithInstitution(11L, null), new BigDecimal("0.7500"), MatchStatus.PENDING);
        when(currentUserService.requireCurrentUser()).thenReturn(manager);
        when(matchRepository.findForUpdateById(100L)).thenReturn(Optional.of(suggestion));
        when(membershipRepository.findByUserIdAndInstitutionId(9L, 3L))
                .thenReturn(Optional.of(membership(institution, InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER)));

        AdminMatchResponse response = queryService.dismiss(100L, "  yanlış eşleşme  ");

        assertThat(response.status()).isEqualTo(MatchStatus.REJECTED);
        assertThat(response.decidedBy()).isEqualTo(9L);
        assertThat(response.decidedAt()).isNotNull();
        assertThat(response.decisionNote()).isEqualTo("yanlış eşleşme");
        verify(matchRepository).flush();
    }

    @Test
    void dismiss_nonPendingSuggestion_returnsConflict() {
        User manager = user(9L, User.GlobalRole.USER);
        Institution institution = institution(3L);
        MatchSuggestion suggestion = suggestion(100L, reportWithInstitution(10L, institution),
                reportWithInstitution(11L, null), new BigDecimal("0.7500"), MatchStatus.ACCEPTED);
        when(currentUserService.requireCurrentUser()).thenReturn(manager);
        when(matchRepository.findForUpdateById(100L)).thenReturn(Optional.of(suggestion));
        when(membershipRepository.findByUserIdAndInstitutionId(9L, 3L))
                .thenReturn(Optional.of(membership(institution, InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER)));

        assertThatThrownBy(() -> queryService.dismiss(100L, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
        assertThat(suggestion.getStatus()).isEqualTo(MatchStatus.ACCEPTED);
    }

    @Test
    void dismiss_noteLongerThan1000Characters_isRejectedAtServiceLayer() {
        User manager = user(9L, User.GlobalRole.USER);
        Institution institution = institution(3L);
        MatchSuggestion suggestion = suggestion(100L, reportWithInstitution(10L, institution),
                reportWithInstitution(11L, null), new BigDecimal("0.7500"), MatchStatus.PENDING);
        when(currentUserService.requireCurrentUser()).thenReturn(manager);
        when(matchRepository.findForUpdateById(100L)).thenReturn(Optional.of(suggestion));
        when(membershipRepository.findByUserIdAndInstitutionId(9L, 3L))
                .thenReturn(Optional.of(membership(institution, InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER)));
        String tooLongNote = "a".repeat(1001);

        assertThatThrownBy(() -> queryService.dismiss(100L, tooLongNote))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
        assertThat(suggestion.getStatus()).isEqualTo(MatchStatus.PENDING);
        verify(matchRepository, never()).flush();
    }

    @Test
    void dismiss_noteExactly1000Characters_isAccepted() {
        User manager = user(9L, User.GlobalRole.USER);
        Institution institution = institution(3L);
        MatchSuggestion suggestion = suggestion(100L, reportWithInstitution(10L, institution),
                reportWithInstitution(11L, null), new BigDecimal("0.7500"), MatchStatus.PENDING);
        when(currentUserService.requireCurrentUser()).thenReturn(manager);
        when(matchRepository.findForUpdateById(100L)).thenReturn(Optional.of(suggestion));
        when(membershipRepository.findByUserIdAndInstitutionId(9L, 3L))
                .thenReturn(Optional.of(membership(institution, InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER)));
        String maxNote = "b".repeat(1000);

        AdminMatchResponse response = queryService.dismiss(100L, " " + maxNote + " ");

        assertThat(response.status()).isEqualTo(MatchStatus.REJECTED);
        assertThat(response.decisionNote()).hasSize(1000);
    }

    // --- Yardımcılar ---

    private static ItemReport ownLost(ItemReport report) {
        return report;
    }

    private static MatchSuggestion suggestion(Long id, ItemReport lost, ItemReport found, BigDecimal similarity,
                                              MatchStatus status) {
        MatchSuggestion suggestion = new MatchSuggestion();
        ReflectionTestUtils.setField(suggestion, "id", id);
        suggestion.setLostReport(lost);
        suggestion.setFoundReport(found);
        suggestion.setSimilarityScore(similarity);
        suggestion.setScoreBreakdown("CATEGORY=100.0/25;BRAND=NA/15");
        suggestion.setStatus(status);
        ReflectionTestUtils.setField(suggestion, "createdAt", Instant.parse("2026-12-01T10:00:00Z"));
        ReflectionTestUtils.setField(suggestion, "updatedAt", Instant.parse("2026-12-01T10:00:00Z"));
        return suggestion;
    }

    private static ItemReport report(Long id, User reporter, ReportType type, Long institutionId) {
        ItemReport report = new ItemReport();
        ReflectionTestUtils.setField(report, "id", id);
        report.setReporter(reporter);
        report.setType(type);
        report.setTitle((type == ReportType.LOST ? "Kayıp ilan " : "Buluntu ilan ") + id);
        report.setStatus(ReportStatus.PUBLISHED);
        if (institutionId != null) {
            report.setInstitution(institution(institutionId));
        }
        return report;
    }

    private static ItemReport reportWithInstitution(Long id, Institution institution) {
        ItemReport report = report(id, user(7L, User.GlobalRole.USER), ReportType.LOST, null);
        report.setInstitution(institution);
        return report;
    }

    private static User user(Long id, User.GlobalRole role) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", id);
        user.setGlobalRole(role);
        return user;
    }

    private static Institution institution(Long id) {
        Institution institution = new Institution();
        ReflectionTestUtils.setField(institution, "id", id);
        return institution;
    }

    private static InstitutionMembership membership(Institution institution,
                                                     InstitutionMembership.InstitutionRole role) {
        InstitutionMembership membership = new InstitutionMembership();
        membership.setInstitution(institution);
        membership.setRole(role);
        return membership;
    }
}
