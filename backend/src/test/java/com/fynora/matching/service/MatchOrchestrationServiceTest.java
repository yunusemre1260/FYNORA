package com.fynora.matching.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fynora.category.entity.Category;
import com.fynora.category.repository.CategoryRepository;
import com.fynora.institution.entity.Institution;
import com.fynora.matching.config.MatchingProperties;
import com.fynora.matching.entity.MatchSuggestion;
import com.fynora.matching.entity.MatchSuggestion.MatchStatus;
import com.fynora.matching.repository.MatchSuggestionRepository;
import com.fynora.notification.service.NotificationCreationException;
import com.fynora.notification.service.NotificationService;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.user.entity.User;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class MatchOrchestrationServiceTest {

    private static final Instant BASE = Instant.parse("2026-12-01T10:00:00Z");

    @Mock
    private ItemReportRepository reportRepository;
    @Mock
    private MatchSuggestionRepository matchRepository;
    @Mock
    private CategoryRepository categoryRepository;
    @Mock
    private NotificationService notificationService;

    private MatchOrchestrationService orchestration;
    private MatchingProperties properties;

    @BeforeEach
    void setUp() {
        properties = new MatchingProperties(65, 30, 200, true);
        orchestration = new MatchOrchestrationService(reportRepository, matchRepository, categoryRepository,
                new MatchScoringService(properties), properties, notificationService);
        lenient().when(categoryRepository.findAll()).thenReturn(List.of(
                category(1L, "Elektronik", null),
                category(2L, "Telefon", category(1L, "Elektronik", null)),
                category(4L, "Giyim", null)));
        lenient().when(matchRepository.findByLostReportId(anyLong())).thenReturn(List.of());
        lenient().when(matchRepository.findByFoundReportId(anyLong())).thenReturn(List.of());
        lenient().when(matchRepository.findByLostReportIdAndStatus(anyLong(), any())).thenReturn(List.of());
        lenient().when(matchRepository.findByFoundReportIdAndStatus(anyLong(), any())).thenReturn(List.of());
        lenient().when(reportRepository.findDetailsForIds(any())).thenReturn(List.of());
    }

    @Test
    void onReportPublished_lostReport_createsPendingSuggestionWithNormalizedScore() {
        ItemReport lost = report(1L, ReportType.LOST, 7L, ReportStatus.PUBLISHED, 2L, BASE, 10L);
        ItemReport foundCandidate = report(2L, ReportType.FOUND, 8L, ReportStatus.PUBLISHED, 2L,
                BASE.plus(Duration.ofHours(2)), 10L);
        when(reportRepository.findForMatchingById(1L)).thenReturn(Optional.of(lost));
        when(reportRepository.findMatchingCandidates(eq(ReportStatus.PUBLISHED), eq(ReportType.FOUND), eq(1L),
                eq(7L), any(Instant.class), any(Instant.class), eq(false), eq(10L), any(Pageable.class)))
                .thenReturn(List.of(foundCandidate));

        orchestration.onReportPublished(1L);

        List<MatchSuggestion> saved = captureSavedSuggestions();
        assertThat(saved).hasSize(1);
        MatchSuggestion suggestion = saved.get(0);
        assertThat(suggestion.getLostReport().getId()).isEqualTo(1L);
        assertThat(suggestion.getFoundReport().getId()).isEqualTo(2L);
        assertThat(suggestion.getStatus()).isEqualTo(MatchStatus.PENDING);
        assertThat(suggestion.getSimilarityScore()).isBetween(new BigDecimal("0.6500"), new BigDecimal("1.0000"));
        assertThat(suggestion.getScoreBreakdown()).contains("CATEGORY=");
        verify(matchRepository).flush();
    }

    @Test
    void onReportPublished_foundReport_orientsCandidateAsLostReport() {
        ItemReport found = report(5L, ReportType.FOUND, 8L, ReportStatus.PUBLISHED, 2L,
                BASE.plus(Duration.ofHours(1)), 10L);
        ItemReport lostCandidate = report(1L, ReportType.LOST, 7L, ReportStatus.PUBLISHED, 2L, BASE, 10L);
        when(reportRepository.findForMatchingById(5L)).thenReturn(Optional.of(found));
        when(reportRepository.findMatchingCandidates(eq(ReportStatus.PUBLISHED), eq(ReportType.LOST), eq(5L),
                eq(8L), any(Instant.class), any(Instant.class), eq(false), eq(10L), any(Pageable.class)))
                .thenReturn(List.of(lostCandidate));

        orchestration.onReportPublished(5L);

        MatchSuggestion saved = captureSavedSuggestions().get(0);
        assertThat(saved.getLostReport().getId()).isEqualTo(1L);
        assertThat(saved.getFoundReport().getId()).isEqualTo(5L);
    }

    @Test
    void onReportPublished_nonPublishedReport_doesNotMatch() {
        ItemReport pending = report(1L, ReportType.LOST, 7L, ReportStatus.PENDING_REVIEW, 2L, BASE, 10L);
        when(reportRepository.findForMatchingById(1L)).thenReturn(Optional.of(pending));

        orchestration.onReportPublished(1L);

        verify(reportRepository, never()).findMatchingCandidates(any(), any(), anyLong(), anyLong(), any(), any(),
                anyBoolean(), any(), any());
        verify(matchRepository, never()).saveAll(any());
    }

    @Test
    void onReportPublished_sameUserOrSameTypeCandidate_isSkippedDefensively() {
        ItemReport lost = report(1L, ReportType.LOST, 7L, ReportStatus.PUBLISHED, 2L, BASE, 10L);
        ItemReport ownFound = report(2L, ReportType.FOUND, 7L, ReportStatus.PUBLISHED, 2L,
                BASE.plus(Duration.ofHours(1)), 10L);
        ItemReport sameType = report(3L, ReportType.LOST, 8L, ReportStatus.PUBLISHED, 2L,
                BASE.plus(Duration.ofHours(1)), 10L);
        when(reportRepository.findForMatchingById(1L)).thenReturn(Optional.of(lost));
        when(reportRepository.findMatchingCandidates(any(), any(), anyLong(), anyLong(), any(), any(),
                anyBoolean(), any(), any())).thenReturn(List.of(ownFound, sameType));

        orchestration.onReportPublished(1L);

        verify(matchRepository, never()).saveAll(any());
    }

    @Test
    void onReportPublished_categoryMismatchCandidate_producesNoSuggestion() {
        ItemReport lost = report(1L, ReportType.LOST, 7L, ReportStatus.PUBLISHED, 2L, BASE, 10L);
        ItemReport clothingCandidate = report(2L, ReportType.FOUND, 8L, ReportStatus.PUBLISHED, 4L,
                BASE.plus(Duration.ofHours(1)), 10L);
        when(reportRepository.findForMatchingById(1L)).thenReturn(Optional.of(lost));
        when(reportRepository.findMatchingCandidates(any(), any(), anyLong(), anyLong(), any(), any(),
                anyBoolean(), any(), any())).thenReturn(List.of(clothingCandidate));

        orchestration.onReportPublished(1L);

        verify(matchRepository, never()).saveAll(any());
    }

    @Test
    void onReportPublished_existingPendingSuggestion_isUpdatedNotDuplicated() {
        ItemReport lost = report(1L, ReportType.LOST, 7L, ReportStatus.PUBLISHED, 2L, BASE, 10L);
        ItemReport candidate = report(2L, ReportType.FOUND, 8L, ReportStatus.PUBLISHED, 2L,
                BASE.plus(Duration.ofHours(1)), 10L);
        MatchSuggestion existing = suggestion(20L, lost, candidate, new BigDecimal("0.7000"), MatchStatus.PENDING);
        when(reportRepository.findForMatchingById(1L)).thenReturn(Optional.of(lost));
        when(reportRepository.findMatchingCandidates(any(), any(), anyLong(), anyLong(), any(), any(),
                anyBoolean(), any(), any())).thenReturn(List.of(candidate));
        when(matchRepository.findByLostReportId(1L)).thenReturn(List.of(existing));

        orchestration.onReportPublished(1L);

        verify(matchRepository, never()).saveAll(any());
        assertThat(existing.getStatus()).isEqualTo(MatchStatus.PENDING);
        assertThat(existing.getSimilarityScore()).isNotEqualByComparingTo(new BigDecimal("0.7000"));
    }

    @Test
    void onReportPublished_acceptedAndRejectedSuggestions_areNotModified() {
        ItemReport lost = report(1L, ReportType.LOST, 7L, ReportStatus.PUBLISHED, 2L, BASE, 10L);
        ItemReport candidateAccepted = report(2L, ReportType.FOUND, 8L, ReportStatus.PUBLISHED, 2L,
                BASE.plus(Duration.ofHours(1)), 10L);
        ItemReport candidateRejected = report(3L, ReportType.FOUND, 9L, ReportStatus.PUBLISHED, 2L,
                BASE.plus(Duration.ofHours(1)), 10L);
        MatchSuggestion accepted = suggestion(20L, lost, candidateAccepted, new BigDecimal("0.7000"), MatchStatus.ACCEPTED);
        MatchSuggestion rejected = suggestion(21L, lost, candidateRejected, new BigDecimal("0.6000"), MatchStatus.REJECTED);
        when(reportRepository.findForMatchingById(1L)).thenReturn(Optional.of(lost));
        when(reportRepository.findMatchingCandidates(any(), any(), anyLong(), anyLong(), any(), any(),
                anyBoolean(), any(), any())).thenReturn(List.of(candidateAccepted, candidateRejected));
        when(matchRepository.findByLostReportId(1L)).thenReturn(List.of(accepted, rejected));

        orchestration.onReportPublished(1L);

        verify(matchRepository, never()).saveAll(any());
        assertThat(accepted.getStatus()).isEqualTo(MatchStatus.ACCEPTED);
        assertThat(accepted.getSimilarityScore()).isEqualByComparingTo("0.7000");
        assertThat(rejected.getStatus()).isEqualTo(MatchStatus.REJECTED);
        assertThat(rejected.getSimilarityScore()).isEqualByComparingTo("0.6000");
    }

    @Test
    void onReportPublished_existingPendingBelowThreshold_isExpired_andStalePendingIsExpired() {
        ItemReport lost = report(1L, ReportType.LOST, 7L, ReportStatus.PUBLISHED, 2L, BASE, 10L);
        // Aynı kök kategori değil -> kategori kapısı; aday uygun değil.
        ItemReport clothingCandidate = report(2L, ReportType.FOUND, 8L, ReportStatus.PUBLISHED, 4L,
                BASE.plus(Duration.ofHours(1)), 10L);
        MatchSuggestion existingPending = suggestion(20L, lost, clothingCandidate, new BigDecimal("0.7000"),
                MatchStatus.PENDING);
        // Aday listesinde olmayan (ör. artık kapanmış) mevcut PENDING önerinin karşı ilanı ek sorguyla değerlendirilir
        ItemReport closedCounterpart = report(99L, ReportType.FOUND, 10L, ReportStatus.CLOSED, 2L, BASE, 10L);
        MatchSuggestion stale = suggestion(21L, lost, closedCounterpart,
                new BigDecimal("0.8000"), MatchStatus.PENDING);
        when(reportRepository.findForMatchingById(1L)).thenReturn(Optional.of(lost));
        when(reportRepository.findMatchingCandidates(any(), any(), anyLong(), anyLong(), any(), any(),
                anyBoolean(), any(), any())).thenReturn(List.of(clothingCandidate));
        when(reportRepository.findDetailsForIds(List.of(99L))).thenReturn(List.of(closedCounterpart));
        when(matchRepository.findByLostReportId(1L)).thenReturn(List.of(existingPending, stale));

        orchestration.onReportPublished(1L);

        assertThat(existingPending.getStatus()).isEqualTo(MatchStatus.EXPIRED);
        assertThat(stale.getStatus()).isEqualTo(MatchStatus.EXPIRED);
        verify(reportRepository).findDetailsForIds(List.of(99L));
    }

    @Test
    void onReportPublished_existingPendingOutsideCandidateLimit_isStillEvaluatedAndKeptWhenValid() {
        // Aday sorgusu limit nedeniyle boş döndü; mevcut PENDING eşleşmenin karşı ilanı geçerli olduğundan korunmalı.
        ItemReport lost = report(1L, ReportType.LOST, 7L, ReportStatus.PUBLISHED, 2L, BASE, 10L);
        ItemReport validCounterpart = report(2L, ReportType.FOUND, 8L, ReportStatus.PUBLISHED, 2L,
                BASE.plus(Duration.ofHours(1)), 10L);
        MatchSuggestion existing = suggestion(20L, lost, validCounterpart, new BigDecimal("0.7000"),
                MatchStatus.PENDING);
        when(reportRepository.findForMatchingById(1L)).thenReturn(Optional.of(lost));
        when(reportRepository.findMatchingCandidates(any(), any(), anyLong(), anyLong(), any(), any(),
                anyBoolean(), any(), any())).thenReturn(List.of());
        when(matchRepository.findByLostReportId(1L)).thenReturn(List.of(existing));
        when(reportRepository.findDetailsForIds(List.of(2L))).thenReturn(List.of(validCounterpart));

        orchestration.onReportPublished(1L);

        assertThat(existing.getStatus()).isEqualTo(MatchStatus.PENDING);
        assertThat(existing.getSimilarityScore()).isNotEqualByComparingTo(new BigDecimal("0.7000"));
        verify(matchRepository, never()).saveAll(any());
    }

    @Test
    void onReportPublished_existingPendingCounterpartNowOutsideDateWindow_isExpired() {
        ItemReport lost = report(1L, ReportType.LOST, 7L, ReportStatus.PUBLISHED, 2L, BASE, 10L);
        ItemReport farCounterpart = report(2L, ReportType.FOUND, 8L, ReportStatus.PUBLISHED, 2L,
                BASE.plus(Duration.ofDays(45)), 10L);
        MatchSuggestion existing = suggestion(20L, lost, farCounterpart, new BigDecimal("0.7000"),
                MatchStatus.PENDING);
        when(reportRepository.findForMatchingById(1L)).thenReturn(Optional.of(lost));
        when(reportRepository.findMatchingCandidates(any(), any(), anyLong(), anyLong(), any(), any(),
                anyBoolean(), any(), any())).thenReturn(List.of());
        when(matchRepository.findByLostReportId(1L)).thenReturn(List.of(existing));
        when(reportRepository.findDetailsForIds(List.of(2L))).thenReturn(List.of(farCounterpart));

        orchestration.onReportPublished(1L);

        assertThat(existing.getStatus()).isEqualTo(MatchStatus.EXPIRED);
    }

    @Test
    void onReportPublished_acceptedSuggestionOutsideCandidateLimit_isNeverModified() {
        ItemReport lost = report(1L, ReportType.LOST, 7L, ReportStatus.PUBLISHED, 2L, BASE, 10L);
        ItemReport counterpart = report(2L, ReportType.FOUND, 8L, ReportStatus.PUBLISHED, 2L,
                BASE.plus(Duration.ofHours(1)), 10L);
        MatchSuggestion accepted = suggestion(20L, lost, counterpart, new BigDecimal("0.7000"),
                MatchStatus.ACCEPTED);
        when(reportRepository.findForMatchingById(1L)).thenReturn(Optional.of(lost));
        when(reportRepository.findMatchingCandidates(any(), any(), anyLong(), anyLong(), any(), any(),
                anyBoolean(), any(), any())).thenReturn(List.of());
        when(matchRepository.findByLostReportId(1L)).thenReturn(List.of(accepted));
        when(reportRepository.findDetailsForIds(List.of(2L))).thenReturn(List.of(counterpart));

        orchestration.onReportPublished(1L);

        assertThat(accepted.getStatus()).isEqualTo(MatchStatus.ACCEPTED);
        assertThat(accepted.getSimilarityScore()).isEqualByComparingTo("0.7000");
    }

    @Test
    void onReportPublished_expiredSuggestionBecomingValidAgain_isRevivedAsPending() {
        ItemReport lost = report(1L, ReportType.LOST, 7L, ReportStatus.PUBLISHED, 2L, BASE, 10L);
        ItemReport candidate = report(2L, ReportType.FOUND, 8L, ReportStatus.PUBLISHED, 2L,
                BASE.plus(Duration.ofHours(1)), 10L);
        MatchSuggestion expired = suggestion(20L, lost, candidate, new BigDecimal("0.5000"), MatchStatus.EXPIRED);
        when(reportRepository.findForMatchingById(1L)).thenReturn(Optional.of(lost));
        when(reportRepository.findMatchingCandidates(any(), any(), anyLong(), anyLong(), any(), any(),
                anyBoolean(), any(), any())).thenReturn(List.of(candidate));
        when(matchRepository.findByLostReportId(1L)).thenReturn(List.of(expired));

        orchestration.onReportPublished(1L);

        assertThat(expired.getStatus()).isEqualTo(MatchStatus.PENDING);
        verify(matchRepository, never()).saveAll(any());
    }

    @Test
    void crossInstitutionNotAllowed_passesSameInstitutionFlagToCandidateQuery() {
        MatchingProperties sameInstOnly = new MatchingProperties(65, 30, 200, false);
        MatchOrchestrationService restricted = new MatchOrchestrationService(reportRepository, matchRepository,
                categoryRepository, new MatchScoringService(sameInstOnly), sameInstOnly, notificationService);
        ItemReport lost = report(1L, ReportType.LOST, 7L, ReportStatus.PUBLISHED, 2L, BASE, 10L);
        when(reportRepository.findForMatchingById(1L)).thenReturn(Optional.of(lost));
        when(reportRepository.findMatchingCandidates(eq(ReportStatus.PUBLISHED), eq(ReportType.FOUND), eq(1L),
                eq(7L), any(Instant.class), any(Instant.class), eq(true), eq(10L), any(Pageable.class)))
                .thenReturn(List.of());

        restricted.onReportPublished(1L);

        verify(reportRepository).findMatchingCandidates(eq(ReportStatus.PUBLISHED), eq(ReportType.FOUND), eq(1L),
                eq(7L), any(Instant.class), any(Instant.class), eq(true), eq(10L), any(Pageable.class));
    }

    @Test
    void candidateQuery_windowRespectsConfiguredDaysAndCandidateLimit() {
        ItemReport lost = report(1L, ReportType.LOST, 7L, ReportStatus.PUBLISHED, 2L, BASE, null);
        when(reportRepository.findForMatchingById(1L)).thenReturn(Optional.of(lost));
        when(reportRepository.findMatchingCandidates(any(), any(), anyLong(), anyLong(), any(), any(),
                anyBoolean(), isNull(), any(Pageable.class))).thenReturn(List.of());

        orchestration.onReportPublished(1L);

        ArgumentCaptor<Instant> fromCaptor = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Instant> toCaptor = ArgumentCaptor.forClass(Instant.class);
        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(reportRepository).findMatchingCandidates(any(), any(), anyLong(), anyLong(), fromCaptor.capture(),
                toCaptor.capture(), anyBoolean(), isNull(), pageableCaptor.capture());
        assertThat(fromCaptor.getValue()).isEqualTo(BASE.minus(Duration.ofDays(30)));
        assertThat(toCaptor.getValue()).isEqualTo(BASE.plus(Duration.ofDays(30)));
        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(200);
    }

    @Test
    void onReportUpdated_publishedReport_isRescored() {
        ItemReport lost = report(1L, ReportType.LOST, 7L, ReportStatus.PUBLISHED, 2L, BASE, 10L);
        when(reportRepository.findForMatchingById(1L)).thenReturn(Optional.of(lost));
        when(reportRepository.findMatchingCandidates(any(), any(), anyLong(), anyLong(), any(), any(),
                anyBoolean(), any(), any())).thenReturn(List.of());

        orchestration.onReportUpdated(1L);

        verify(reportRepository).findMatchingCandidates(any(), any(), anyLong(), anyLong(), any(), any(),
                anyBoolean(), any(), any());
    }

    @Test
    void onReportUpdated_reportMovedToPendingReview_expiresPendingSuggestions() {
        ItemReport lost = report(1L, ReportType.LOST, 7L, ReportStatus.PENDING_REVIEW, 2L, BASE, 10L);
        MatchSuggestion pending = suggestion(20L, lost,
                report(2L, ReportType.FOUND, 8L, ReportStatus.PUBLISHED, 2L, BASE.plus(Duration.ofHours(1)), 10L),
                new BigDecimal("0.9000"), MatchStatus.PENDING);
        when(reportRepository.findForMatchingById(1L)).thenReturn(Optional.of(lost));
        when(matchRepository.findByLostReportIdAndStatus(1L, MatchStatus.PENDING)).thenReturn(List.of(pending));

        orchestration.onReportUpdated(1L);

        assertThat(pending.getStatus()).isEqualTo(MatchStatus.EXPIRED);
        verify(reportRepository, never()).findMatchingCandidates(any(), any(), anyLong(), anyLong(), any(), any(),
                anyBoolean(), any(), any());
    }

    @Test
    void onReportWithdrawn_expiresPendingForBothSides_butKeepsAccepted() {
        ItemReport lost = report(1L, ReportType.LOST, 7L, ReportStatus.CLOSED, 2L, BASE, 10L);
        ItemReport found = report(2L, ReportType.FOUND, 8L, ReportStatus.PUBLISHED, 2L,
                BASE.plus(Duration.ofHours(1)), 10L);
        MatchSuggestion pendingAsLost = suggestion(20L, lost, found, new BigDecimal("0.9000"), MatchStatus.PENDING);
        MatchSuggestion pendingAsFound = suggestion(21L, found, lost, new BigDecimal("0.8000"), MatchStatus.PENDING);
        MatchSuggestion accepted = suggestion(22L, lost, found, new BigDecimal("0.9500"), MatchStatus.ACCEPTED);
        // PENDING sorgusu ACCEPTED kaydı döndürmez; yalnızca PENDING öneriler expire edilmelidir.
        when(matchRepository.findByLostReportIdAndStatus(1L, MatchStatus.PENDING))
                .thenReturn(List.of(pendingAsLost));
        when(matchRepository.findByFoundReportIdAndStatus(1L, MatchStatus.PENDING))
                .thenReturn(List.of(pendingAsFound));

        orchestration.onReportWithdrawn(1L);

        assertThat(pendingAsLost.getStatus()).isEqualTo(MatchStatus.EXPIRED);
        assertThat(pendingAsFound.getStatus()).isEqualTo(MatchStatus.EXPIRED);
        assertThat(accepted.getStatus()).isEqualTo(MatchStatus.ACCEPTED);
        verify(matchRepository, never()).findByLostReportIdAndStatus(1L, MatchStatus.ACCEPTED);
        verify(matchRepository, times(1)).flush();
    }

    @Test
    void expirePendingForReport_withNoPendingSuggestions_doesNotFlush() {
        when(matchRepository.findByLostReportIdAndStatus(1L, MatchStatus.PENDING)).thenReturn(List.of());
        when(matchRepository.findByFoundReportIdAndStatus(1L, MatchStatus.PENDING)).thenReturn(List.of());

        orchestration.expirePendingForReport(1L);

        verify(matchRepository, never()).flush();
    }

    @Test
    void onReportPublished_missingReport_returnsGracefully() {
        when(reportRepository.findForMatchingById(404L)).thenReturn(Optional.empty());

        orchestration.onReportPublished(404L);

        verify(reportRepository, never()).findMatchingCandidates(any(), any(), anyLong(), anyLong(), any(), any(),
                anyBoolean(), any(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void onReportPublished_notificationFailure_logsReportIdsAndPropagatesForRollback() {
        ItemReport lost = report(1L, ReportType.LOST, 7L, ReportStatus.PUBLISHED, 2L, BASE, 10L);
        ItemReport foundCandidate = report(2L, ReportType.FOUND, 8L, ReportStatus.PUBLISHED, 2L,
                BASE.plus(Duration.ofHours(1)), 10L);
        when(reportRepository.findForMatchingById(1L)).thenReturn(Optional.of(lost));
        when(reportRepository.findMatchingCandidates(any(), any(), anyLong(), anyLong(), any(), any(),
                anyBoolean(), any(), any())).thenReturn(List.of(foundCandidate));
        when(matchRepository.saveAll(any())).thenAnswer(inv -> {
            Iterable<MatchSuggestion> suggestions = inv.getArgument(0);
            suggestions.forEach(s -> ReflectionTestUtils.setField(s, "id", 30L));
            return suggestions;
        });
        org.mockito.Mockito.doThrow(new NotificationCreationException("MATCH_SUGGESTED", "MatchSuggestion", 30L,
                new RuntimeException("bildirim veritabanına yazılamadı")))
                .when(notificationService).notifyMatchSuggested(any());

        ch.qos.logback.classic.Logger logger = (ch.qos.logback.classic.Logger)
                org.slf4j.LoggerFactory.getLogger(MatchOrchestrationService.class);
        ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent> appender =
                new ch.qos.logback.core.read.ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            assertThatThrownBy(() -> orchestration.onReportPublished(1L))
                    .isInstanceOf(NotificationCreationException.class);
        } finally {
            logger.detachAppender(appender);
        }

        String logs = appender.list.stream()
                .map(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage)
                .collect(java.util.stream.Collectors.joining("\n"));
        assertThat(logs).contains("bildirim")
                .contains("suggestionId=30")
                .contains("lostReportId=1")
                .contains("foundReportId=2")
                .contains("MATCH_SUGGESTED")
                .doesNotContain("@example.com")
                .doesNotContain("password");
    }

    // --- Yardımcılar ---

    @SuppressWarnings("unchecked")
    private List<MatchSuggestion> captureSavedSuggestions() {
        ArgumentCaptor<Iterable<MatchSuggestion>> captor = ArgumentCaptor.forClass(Iterable.class);
        verify(matchRepository).saveAll(captor.capture());
        List<MatchSuggestion> saved = new ArrayList<>();
        captor.getValue().forEach(saved::add);
        return saved;
    }

    private static MatchSuggestion suggestion(Long id, ItemReport lost, ItemReport found, BigDecimal score,
                                              MatchStatus status) {
        MatchSuggestion suggestion = new MatchSuggestion();
        ReflectionTestUtils.setField(suggestion, "id", id);
        suggestion.setLostReport(lost);
        suggestion.setFoundReport(found);
        suggestion.setSimilarityScore(score);
        suggestion.setScoreBreakdown("CATEGORY=100.0/25");
        suggestion.setStatus(status);
        return suggestion;
    }

    private static ItemReport report(Long id, ReportType type, Long reporterId, ReportStatus status,
                                     Long categoryId, Instant incidentAt, Long institutionId) {
        ItemReport report = new ItemReport();
        ReflectionTestUtils.setField(report, "id", id);
        report.setType(type);
        report.setStatus(status);
        report.setIncidentAt(incidentAt);
        report.setCategory(category(categoryId, "Kategori " + categoryId, null));
        report.setReporter(user(reporterId));
        if (institutionId != null) {
            Institution institution = new Institution();
            ReflectionTestUtils.setField(institution, "id", institutionId);
            report.setInstitution(institution);
        }
        report.setTitle("Kayıp telefon");
        report.setDescription("Kütüphanede masada unutuldu, siyah kılıfı var");
        report.setBrand("Apple");
        report.setColor("Siyah");
        report.setModel("iPhone 15");
        report.setDistinguishingFeatures("ekran koruyucu kenarında çizik");
        report.setLocation("Merkez Kütüphane ikinci kat");
        return report;
    }

    private static Category category(Long id, String name, Category parent) {
        Category category = new Category();
        ReflectionTestUtils.setField(category, "id", id);
        category.setName(name);
        category.setParentCategory(parent);
        category.setActive(true);
        return category;
    }

    private static User user(Long id) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", id);
        user.setGlobalRole(User.GlobalRole.USER);
        return user;
    }
}
