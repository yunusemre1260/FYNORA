package com.fynora.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.fynora.institution.entity.Institution;
import com.fynora.institution.entity.Institution.InstitutionStatus;
import com.fynora.institution.entity.InstitutionMembership.InstitutionRole;
import com.fynora.institution.repository.InstitutionMembershipRepository;
import com.fynora.matching.entity.MatchSuggestion;
import com.fynora.notification.dto.NotificationResponse;
import com.fynora.notification.dto.ReadAllResponse;
import com.fynora.notification.dto.UnreadCountResponse;
import com.fynora.notification.entity.Notification;
import com.fynora.notification.entity.Notification.NotificationType;
import com.fynora.notification.mail.NotificationMailEvent;
import com.fynora.notification.repository.NotificationRepository;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.security.CurrentUserService;
import com.fynora.user.entity.User;
import com.fynora.user.entity.User.UserStatus;
import com.fynora.user.repository.UserRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock
    private NotificationRepository notificationRepository;
    @Mock
    private InstitutionMembershipRepository membershipRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private CurrentUserService currentUserService;

    @Mock
    private ApplicationEventPublisher events;

    private NotificationService notificationService;

    @BeforeEach
    void setUp() {
        notificationService = new NotificationService(notificationRepository, membershipRepository,
                userRepository, currentUserService, events);
    }

    // --- E-posta duyurusu ---

    @Test
    void matchMail_goesOnlyToTheOwnerOfTheLostItem() {
        when(notificationRepository.insertIfAbsent(anyLong(), any(), any(), any(), any(), anyLong())).thenReturn(1);

        notificationService.notifyMatchSuggested(sampleSuggestion(20L,
                sampleReport(11L, ReportType.LOST, sampleUser(7L)),
                sampleReport(10L, ReportType.FOUND, sampleUser(8L))));

        verify(events, times(1)).publishEvent(any(Object.class));
        verify(events).publishEvent(new NotificationMailEvent(7L, NotificationService.MATCH_TITLE,
                NotificationService.MATCH_CONTENT, "/panel/ilanlarim/11", true));
    }

    @Test
    void repeatedNotification_isNotMailedAgain() {
        when(notificationRepository.insertIfAbsent(anyLong(), any(), any(), any(), any(), anyLong())).thenReturn(0);

        notificationService.notifyReportReviewed(sampleReport(11L, ReportType.LOST, sampleUser(7L)), true);

        verify(events, never()).publishEvent(any(Object.class));
    }

    @Test
    void reviewAfterResubmission_isMailedAgain() {
        when(notificationRepository.replaceExisting(anyLong(), any(), any(), any(), any(), anyLong())).thenReturn(1);

        notificationService.notifyReportReviewed(sampleReport(11L, ReportType.LOST, sampleUser(7L)), true);

        verify(events).publishEvent(new NotificationMailEvent(7L, NotificationService.REPORT_APPROVED_TITLE,
                NotificationService.REPORT_APPROVED_CONTENT, "/panel/ilanlarim/11", false));
    }

    // --- Olay tetikleyicileri ---

    @Test
    void notifyMatchSuggested_notifiesBothReportersWithSafeContent() {
        User lostReporter = sampleUser(7L);
        User foundReporter = sampleUser(8L);
        MatchSuggestion suggestion = sampleSuggestion(20L,
                sampleReport(11L, ReportType.LOST, lostReporter), sampleReport(10L, ReportType.FOUND, foundReporter));

        notificationService.notifyMatchSuggested(suggestion);

        verify(notificationRepository).insertIfAbsent(7L, "MATCH_SUGGESTED",
                NotificationService.MATCH_TITLE, NotificationService.MATCH_CONTENT, "MatchSuggestion", 20L);
        verify(notificationRepository).insertIfAbsent(8L, "MATCH_SUGGESTED",
                NotificationService.MATCH_TITLE, NotificationService.MATCH_CONTENT, "MatchSuggestion", 20L);
        assertThat(NotificationService.MATCH_CONTENT).doesNotContain("@example.com").doesNotContain("password");
    }

    @Test
    void notifyMatchSuggested_whenBothReportsBelongToSameUser_createsSingleNotification() {
        User sameUser = sampleUser(7L);
        MatchSuggestion suggestion = sampleSuggestion(20L,
                sampleReport(11L, ReportType.LOST, sameUser), sampleReport(10L, ReportType.FOUND, sameUser));

        notificationService.notifyMatchSuggested(suggestion);

        verify(notificationRepository, times(1)).insertIfAbsent(eq(7L), eq("MATCH_SUGGESTED"),
                any(), any(), eq("MatchSuggestion"), eq(20L));
    }

    @Test
    void notifyReportReviewed_insertsForReporterWithoutTheReviewNote() {
        ItemReport report = sampleReport(11L, ReportType.LOST, sampleUser(7L));
        report.setModerationNote("yalnızca ilan sayfasında görünen not");

        notificationService.notifyReportReviewed(report, false);

        verify(notificationRepository).insertIfAbsent(7L, "SYSTEM", NotificationService.REPORT_REJECTED_TITLE,
                NotificationService.REPORT_REJECTED_CONTENT, "ItemReport", 11L);
    }

    @Test
    void notifyReportReviewed_secondReview_replacesThePreviousResult() {
        ItemReport report = sampleReport(11L, ReportType.LOST, sampleUser(7L));
        when(notificationRepository.replaceExisting(7L, "SYSTEM", NotificationService.REPORT_APPROVED_TITLE,
                NotificationService.REPORT_APPROVED_CONTENT, "ItemReport", 11L)).thenReturn(1);

        notificationService.notifyReportReviewed(report, true);

        verify(notificationRepository, never()).insertIfAbsent(anyLong(), any(), any(), any(), any(), anyLong());
    }

    @Test
    void duplicateEvent_isResolvedByDatabaseConflictWithoutThrowing() {
        // DB'de uk_notifications_event + ON CONFLICT DO NOTHING sayesinde ikinci yazma 0 satır etkiler.
        User claimant = sampleUser(7L);
        OwnershipClaim claim = sampleClaim(50L, claimant, sampleInstitution(3L));
        when(notificationRepository.insertIfAbsent(eq(7L), eq("CLAIM_APPROVED"), any(), any(),
                eq("OwnershipClaim"), eq(50L))).thenReturn(0);

        notificationService.notifyClaimApproved(claim);

        verify(notificationRepository, times(1)).insertIfAbsent(eq(7L), eq("CLAIM_APPROVED"), any(), any(),
                eq("OwnershipClaim"), eq(50L));
        verify(notificationRepository, never()).save(any());
    }

    @Test
    void notifyClaimCreated_institutionClaim_targetsOnlyActiveInstitutionManagers() {
        User manager = sampleUser(9L);
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L), sampleInstitution(3L));
        when(membershipRepository.findActiveManagersByInstitutionId(
                3L, InstitutionRole.INSTITUTION_MANAGER, InstitutionStatus.ACTIVE, UserStatus.ACTIVE))
                .thenReturn(List.of(manager));

        notificationService.notifyClaimCreated(claim);

        verify(notificationRepository).insertIfAbsent(9L, "CLAIM_CREATED",
                NotificationService.CLAIM_CREATED_TITLE, NotificationService.CLAIM_CREATED_CONTENT,
                "OwnershipClaim", 50L);
        verify(userRepository, never()).findByGlobalRole(any());
        verify(userRepository, never()).findByGlobalRoleAndStatus(any(), any());
    }

    @Test
    void notifyClaimCreated_generalClaim_targetsOnlyActiveSuperAdmins() {
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L), null);
        when(userRepository.findByGlobalRoleAndStatus(User.GlobalRole.SUPER_ADMIN, UserStatus.ACTIVE))
                .thenReturn(List.of(sampleUser(1L), sampleUser(2L)));

        notificationService.notifyClaimCreated(claim);

        verify(notificationRepository).insertIfAbsent(1L, "CLAIM_CREATED",
                NotificationService.CLAIM_CREATED_TITLE, NotificationService.CLAIM_CREATED_CONTENT,
                "OwnershipClaim", 50L);
        verify(notificationRepository).insertIfAbsent(2L, "CLAIM_CREATED",
                NotificationService.CLAIM_CREATED_TITLE, NotificationService.CLAIM_CREATED_CONTENT,
                "OwnershipClaim", 50L);
        verify(membershipRepository, never()).findActiveManagersByInstitutionId(anyLong(), any(), any(), any());
    }

    @Test
    void notifyClaimCreated_whenNoActiveRecipientExists_createsNoNotification() {
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L), sampleInstitution(3L));
        when(membershipRepository.findActiveManagersByInstitutionId(
                3L, InstitutionRole.INSTITUTION_MANAGER, InstitutionStatus.ACTIVE, UserStatus.ACTIVE))
                .thenReturn(List.of()); // ör. tüm yöneticiler SUSPENDED / kurum INACTIVE

        notificationService.notifyClaimCreated(claim);

        verify(notificationRepository, never()).insertIfAbsent(any(), any(), any(), any(), any(), any());
    }

    @Test
    void notifyClaimApproved_explicitlyStatesDeliveryIsNotCompletedYet() {
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L), sampleInstitution(3L));

        notificationService.notifyClaimApproved(claim);

        ArgumentCaptor<String> contentCaptor = ArgumentCaptor.forClass(String.class);
        verify(notificationRepository).insertIfAbsent(eq(7L), eq("CLAIM_APPROVED"),
                eq(NotificationService.CLAIM_APPROVED_TITLE), contentCaptor.capture(),
                eq("OwnershipClaim"), eq(50L));
        assertThat(contentCaptor.getValue()).contains("Teslim henüz tamamlanmadı");
    }

    @Test
    void notifyClaimRejected_usesSafeGenericContentWithoutDecisionNote() {
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L), sampleInstitution(3L));
        claim.setDecisionNote("Gizli yönetici iç notu 123");

        notificationService.notifyClaimRejected(claim);

        ArgumentCaptor<String> contentCaptor = ArgumentCaptor.forClass(String.class);
        verify(notificationRepository).insertIfAbsent(eq(7L), eq("CLAIM_REJECTED"),
                eq(NotificationService.CLAIM_REJECTED_TITLE), contentCaptor.capture(),
                eq("OwnershipClaim"), eq(50L));
        assertThat(contentCaptor.getValue()).doesNotContain("Gizli yönetici iç notu").doesNotContain("verification");
        assertThat(NotificationService.CLAIM_REJECTED_CONTENT).doesNotContain("123");
        assertThat(NotificationService.CLAIM_AUTO_REJECTED_APPROVAL_CONTENT)
                .doesNotContain("verification").doesNotContain("kanıt");
        assertThat(NotificationService.CLAIM_AUTO_REJECTED_HANDOVER_CONTENT)
                .doesNotContain("verification").doesNotContain("kanıt");
    }

    @Test
    void notifyClaimAutoRejected_usesDistinctSafeFixedContents() {
        OwnershipClaim approvalRejected = sampleClaim(50L, sampleUser(7L), sampleInstitution(3L));
        approvalRejected.setDecisionNote("gizli not");
        OwnershipClaim handoverRejected = sampleClaim(51L, sampleUser(8L), sampleInstitution(3L));
        handoverRejected.setDecisionNote("başka gizli not");

        notificationService.notifyClaimAutoRejected(approvalRejected, false);
        notificationService.notifyClaimAutoRejected(handoverRejected, true);

        ArgumentCaptor<String> approvalContent = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> handoverContent = ArgumentCaptor.forClass(String.class);
        verify(notificationRepository).insertIfAbsent(eq(7L), eq("CLAIM_REJECTED"),
                eq(NotificationService.CLAIM_REJECTED_TITLE), approvalContent.capture(),
                eq("OwnershipClaim"), eq(50L));
        verify(notificationRepository).insertIfAbsent(eq(8L), eq("CLAIM_REJECTED"),
                eq(NotificationService.CLAIM_REJECTED_TITLE), handoverContent.capture(),
                eq("OwnershipClaim"), eq(51L));
        assertThat(approvalContent.getValue()).isEqualTo(NotificationService.CLAIM_AUTO_REJECTED_APPROVAL_CONTENT)
                .doesNotContain("gizli not");
        assertThat(handoverContent.getValue()).isEqualTo(NotificationService.CLAIM_AUTO_REJECTED_HANDOVER_CONTENT)
                .doesNotContain("gizli not");
    }

    @Test
    void notifyClaimCancelled_notifiesOnlyActiveInstitutionManagers_andUsesCorrectedText() {
        User managerA = sampleUser(9L);
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L), sampleInstitution(3L));
        when(membershipRepository.findActiveManagersByInstitutionId(
                3L, InstitutionRole.INSTITUTION_MANAGER, InstitutionStatus.ACTIVE, UserStatus.ACTIVE))
                .thenReturn(List.of(managerA));

        notificationService.notifyClaimCancelled(claim);

        verify(notificationRepository).insertIfAbsent(9L, "CLAIM_CANCELLED",
                NotificationService.CLAIM_CANCELLED_TITLE,
                "Bir sahiplik talebi, talep sahibi tarafından iptal edildi.",
                "OwnershipClaim", 50L);
    }

    @Test
    void notifyHandoverCompleted_createsSingleSafeNotificationForClaimant() {
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L), sampleInstitution(3L));
        claim.setDecisionNote("iç not");
        claim.setVerificationDetails("gizli doğrulama");

        notificationService.notifyHandoverCompleted(claim);

        ArgumentCaptor<String> contentCaptor = ArgumentCaptor.forClass(String.class);
        verify(notificationRepository, times(1)).insertIfAbsent(eq(7L), eq("HANDOVER_COMPLETED"),
                eq(NotificationService.HANDOVER_TITLE), contentCaptor.capture(), eq("OwnershipClaim"), eq(50L));
        assertThat(contentCaptor.getValue()).doesNotContain("iç not").doesNotContain("gizli doğrulama")
                .doesNotContain("onay kodu");
    }

    @Test
    void notificationInsertFailure_isWrappedWithSafeContextForObservability() {
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L), sampleInstitution(3L));
        when(notificationRepository.insertIfAbsent(eq(7L), eq("CLAIM_APPROVED"), any(), any(),
                eq("OwnershipClaim"), eq(50L))).thenThrow(new RuntimeException("db down"));

        assertThatThrownBy(() -> notificationService.notifyClaimApproved(claim))
                .isInstanceOf(NotificationCreationException.class)
                .hasMessageContaining("CLAIM_APPROVED")
                .hasMessageContaining("OwnershipClaim")
                .hasMessageContaining("50");
    }

    // --- Kullanıcı sorguları ve okuma işlemleri ---

    @Test
    void listMy_scopesToCurrentUserAndRejectsUnsupportedSortField() {
        Notification notification = sampleNotification(100L, sampleUser(7L), NotificationType.SYSTEM);
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(7L));
        when(notificationRepository.findByRecipientId(eq(7L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(notification)));

        Page<NotificationResponse> page = notificationService.listMy(PageRequest.of(0, 20));

        assertThat(page.getContent()).extracting(NotificationResponse::id).containsExactly(100L);
        assertThatThrownBy(() -> notificationService.listMy(PageRequest.of(0, 20, Sort.by("content"))))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void unreadCount_usesCountQuery() {
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(7L));
        when(notificationRepository.countByRecipientIdAndIsReadFalse(7L)).thenReturn(3L);

        UnreadCountResponse response = notificationService.unreadCount();

        assertThat(response.unreadCount()).isEqualTo(3L);
    }

    @Test
    void markRead_byOwner_marksReadWithTimestamp() {
        User owner = sampleUser(7L);
        Notification notification = sampleNotification(100L, owner, NotificationType.CLAIM_APPROVED);
        when(currentUserService.requireCurrentUser()).thenReturn(owner);
        when(notificationRepository.findById(100L)).thenReturn(java.util.Optional.of(notification));

        NotificationResponse response = notificationService.markRead(100L);

        assertThat(response.read()).isTrue();
        assertThat(response.readAt()).isNotNull();
        assertThat(notification.isRead()).isTrue();
        verify(notificationRepository).saveAndFlush(notification);
    }

    @Test
    void markRead_byAnotherUser_isForbidden() {
        Notification notification = sampleNotification(100L, sampleUser(7L), NotificationType.SYSTEM);
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(8L));
        when(notificationRepository.findById(100L)).thenReturn(java.util.Optional.of(notification));

        assertThatThrownBy(() -> notificationService.markRead(100L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
        assertThat(notification.isRead()).isFalse();
        verify(notificationRepository, never()).saveAndFlush(any());
    }

    @Test
    void markAllRead_updatesOnlyCurrentUsersNotifications() {
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(7L));
        when(notificationRepository.markAllReadForRecipient(eq(7L), any(Instant.class))).thenReturn(4);

        ReadAllResponse response = notificationService.markAllRead();

        assertThat(response.updatedCount()).isEqualTo(4);
        verify(notificationRepository).markAllReadForRecipient(eq(7L), any(Instant.class));
    }

    // --- Yardımcılar ---

    private static Notification sampleNotification(Long id, User recipient, NotificationType type) {
        Notification notification = new Notification();
        ReflectionTestUtils.setField(notification, "id", id);
        notification.setRecipient(recipient);
        notification.setType(type);
        notification.setTitle("Başlık");
        notification.setContent("İçerik");
        notification.setRead(false);
        return notification;
    }

    private static OwnershipClaim sampleClaim(Long id, User claimant, Institution institution) {
        OwnershipClaim claim = new OwnershipClaim();
        ReflectionTestUtils.setField(claim, "id", id);
        claim.setClaimant(claimant);
        claim.setInstitution(institution);
        claim.setStatus(OwnershipClaim.ClaimStatus.PENDING);
        return claim;
    }

    private static MatchSuggestion sampleSuggestion(Long id, ItemReport lost, ItemReport found) {
        MatchSuggestion suggestion = new MatchSuggestion();
        ReflectionTestUtils.setField(suggestion, "id", id);
        suggestion.setLostReport(lost);
        suggestion.setFoundReport(found);
        suggestion.setSimilarityScore(new BigDecimal("0.9000"));
        return suggestion;
    }

    private static ItemReport sampleReport(Long id, ReportType type, User reporter) {
        ItemReport report = new ItemReport();
        ReflectionTestUtils.setField(report, "id", id);
        report.setType(type);
        report.setStatus(ReportStatus.PUBLISHED);
        report.setReporter(reporter);
        return report;
    }

    private static Institution sampleInstitution(Long id) {
        Institution institution = new Institution();
        ReflectionTestUtils.setField(institution, "id", id);
        return institution;
    }

    private static User sampleUser(Long id) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", id);
        user.setFullName("Kullanıcı " + id);
        user.setEmail("user" + id + "@example.com");
        user.setGlobalRole(User.GlobalRole.USER);
        user.setStatus(UserStatus.ACTIVE);
        return user;
    }
}
