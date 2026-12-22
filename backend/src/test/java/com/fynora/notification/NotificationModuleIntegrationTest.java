package com.fynora.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.fynora.category.entity.Category;
import com.fynora.category.repository.CategoryRepository;
import com.fynora.claim.dto.ClaimCreateRequest;
import com.fynora.claim.dto.MyClaimDetailResponse;
import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.claim.repository.OwnershipClaimRepository;
import com.fynora.claim.service.ClaimService;
import com.fynora.handover.entity.Handover;
import com.fynora.handover.repository.HandoverRepository;
import com.fynora.handover.service.HandoverService;
import com.fynora.institution.entity.Institution;
import com.fynora.institution.entity.InstitutionMembership;
import com.fynora.institution.repository.InstitutionMembershipRepository;
import com.fynora.institution.repository.InstitutionRepository;
import com.fynora.matching.entity.MatchSuggestion;
import com.fynora.matching.entity.MatchSuggestion.MatchStatus;
import com.fynora.matching.repository.MatchSuggestionRepository;
import com.fynora.matching.service.MatchOrchestrationService;
import com.fynora.notification.dto.NotificationResponse;
import com.fynora.notification.entity.Notification;
import com.fynora.notification.entity.Notification.NotificationType;
import com.fynora.notification.repository.NotificationRepository;
import com.fynora.notification.service.NotificationService;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Gerçek PostgreSQL üzerinde (gerçek commit, test transaction'ı yok) bildirim akışı entegrasyon testleri:
 * eşleşme, talep oluşturma, onay, ret, iptal, teslim, genel ilan hedeflemesi, dedupe ve rollback.
 */
@SpringBootTest
@TestPropertySource(properties = {
        "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789",
        "fynora.storage.base-path=target/test-storage"
})
class NotificationModuleIntegrationTest {

    private static final Instant BASE = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private NotificationService notificationService;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private ClaimService claimService;
    @Autowired
    private HandoverService handoverService;
    @Autowired
    private MatchOrchestrationService orchestrationService;
    @Autowired
    private OwnershipClaimRepository claimRepository;
    @Autowired
    private HandoverRepository handoverRepository;
    @Autowired
    private MatchSuggestionRepository matchRepository;
    @Autowired
    private ItemReportRepository reportRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private InstitutionRepository institutionRepository;
    @Autowired
    private InstitutionMembershipRepository membershipRepository;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private final List<Long> claimIds = new ArrayList<>();
    private final List<Long> reportIds = new ArrayList<>();
    private final List<Long> userIds = new ArrayList<>();
    private final List<Long> institutionIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.executeWithoutResult(status -> {
            for (Long claimId : claimIds) {
                handoverRepository.findByClaimId(claimId).ifPresent(handoverRepository::delete);
                claimRepository.findById(claimId).ifPresent(claimRepository::delete);
            }
            for (Long userId : userIds) {
                notificationRepository.deleteAll(notificationRepository.findByRecipientId(userId));
            }
            for (Long reportId : reportIds) {
                matchRepository.deleteAll(matchRepository.findByLostReportId(reportId));
                matchRepository.deleteAll(matchRepository.findByFoundReportId(reportId));
            }
            for (Long reportId : reportIds) {
                reportRepository.findById(reportId).ifPresent(reportRepository::delete);
            }
            for (Long userId : userIds) {
                membershipRepository.findByUserId(userId).forEach(membershipRepository::delete);
            }
            for (Long userId : userIds) {
                userRepository.findById(userId).ifPresent(userRepository::delete);
            }
            for (Long institutionId : institutionIds) {
                institutionRepository.findById(institutionId).ifPresent(institutionRepository::delete);
            }
        });
        claimIds.clear();
        reportIds.clear();
        userIds.clear();
        institutionIds.clear();
    }

    @Test
    void fullWorkflow_notifiesCorrectRecipients_andDeduplicatesEvents() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        FlowSetup setup = template.execute(status -> setUpFlow());
        assertThat(setup).isNotNull();

        // 1) Eşleşme önerisi oluşturulur -> her iki ilan sahibi MATCH_SUGGESTED alır.
        orchestrationService.onReportPublished(setup.lostReportId());
        MatchSuggestion suggestion = template.execute(status ->
                matchRepository.findByLostReportId(setup.lostReportId()).get(0));
        List<Notification> claimantNotifications = notificationsFor(setup.claimant().getId());
        List<Notification> reporterNotifications = notificationsFor(setup.reporter().getId());
        assertThat(claimantNotifications).extracting(Notification::getType).containsExactly(NotificationType.MATCH_SUGGESTED);
        assertThat(reporterNotifications).extracting(Notification::getType).containsExactly(NotificationType.MATCH_SUGGESTED);
        assertThat(claimantNotifications.get(0).getReferenceId()).isEqualTo(suggestion.getId());
        assertThat(claimantNotifications.get(0).getContent())
                .doesNotContain("@example.com").doesNotContain("password");

        // Aynı eşleşme yeniden puanlansa bile yeni MATCH_SUGGESTED bildirimi oluşmaz (dedupe).
        orchestrationService.onReportPublished(setup.lostReportId());
        assertThat(notificationsFor(setup.claimant().getId())).hasSize(1);

        // 2) Talep oluşturma -> yalnızca kurum A yöneticisi CLAIM_CREATED alır.
        MyClaimDetailResponse claim = createClaimAs(setup.claimant(), new ClaimCreateRequest(
                setup.foundReportId(), suggestion.getId(), "Cüzdan benim", "İç dikiş kırmızı", List.of()));
        claimIds.add(claim.id());
        assertThat(notificationsFor(setup.managerA().getId())).extracting(Notification::getType)
                .containsExactly(NotificationType.CLAIM_CREATED);
        assertThat(notificationsFor(setup.managerA().getId()).get(0).getReferenceId()).isEqualTo(claim.id());
        assertThat(notificationsFor(setup.managerB().getId())).isEmpty();
        assertThat(notificationsFor(setup.superAdmin().getId())).isEmpty();

        // Aynı olay için ikinci bildirim oluşturulmaya çalışılsa da dedupe engeller.
        template.executeWithoutResult(status -> {
            OwnershipClaim loaded = claimRepository.findById(claim.id()).orElseThrow();
            notificationService.notifyClaimCreated(loaded);
        });
        assertThat(notificationsFor(setup.managerA().getId())).hasSize(1);

        // 3) Talep onayı -> talep sahibi CLAIM_APPROVED alır; içerik teslimin tamamlanmadığını belirtir.
        approveAs(setup.managerA(), claim.id());
        Notification approved = notificationOfType(setup.claimant().getId(), NotificationType.CLAIM_APPROVED);
        assertThat(approved.getContent()).contains("Teslim henüz tamamlanmadı");
        MatchStatus suggestionStatus = template.execute(status ->
                matchRepository.findById(suggestion.getId()).orElseThrow().getStatus());
        assertThat(suggestionStatus)
                .as("Onay eşleşmeyi tek başına ACCEPTED yapmamalı").isEqualTo(MatchStatus.PENDING);

        // 4) Kullanıcı kendi bildirimini okundu işaretler; unread-count ve read-all doğru çalışır.
        authenticate(setup.claimant());
        long unreadBefore = notificationService.unreadCount().unreadCount();
        assertThat(unreadBefore).isEqualTo(2L); // MATCH_SUGGESTED + CLAIM_APPROVED
        NotificationResponse read = notificationService.markRead(approved.getId());
        assertThat(read.read()).isTrue();
        assertThat(notificationService.unreadCount().unreadCount()).isEqualTo(1L);
        notificationService.markAllRead();
        assertThat(notificationService.unreadCount().unreadCount()).isZero();
        SecurityContextHolder.clearContext();

        // 5) Teslim tamamlandı -> talep sahibi tek bir HANDOVER_COMPLETED alır; CLAIM_COMPLETED duplicate üretilmez.
        handoverAs(setup.managerA(), claim.id());
        Handover handover = template.execute(status -> handoverRepository.findByClaimId(claim.id()).orElseThrow());
        List<Notification> allClaimant = notificationsFor(setup.claimant().getId());
        long handoverCount = allClaimant.stream().filter(n -> n.getType() == NotificationType.HANDOVER_COMPLETED).count();
        long completedCount = allClaimant.stream().filter(n -> n.getType() == NotificationType.CLAIM_COMPLETED).count();
        assertThat(handoverCount).isEqualTo(1);
        assertThat(completedCount).as("Aynı olay için ikinci bildirim üretilmemeli").isZero();
        Notification handoverNotification = notificationOfType(setup.claimant().getId(), NotificationType.HANDOVER_COMPLETED);
        assertThat(handoverNotification.getContent())
                .doesNotContain(handover.getConfirmationCode())
                .doesNotContain("Tutanak")
                .doesNotContain("kırmızı");
    }

    @Test
    void rejectCancelAndGeneralClaim_targetCorrectRecipients() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        Setup2 setup = template.execute(status -> setUpRejectCancel());
        assertThat(setup).isNotNull();

        // Kurum A ilanına iki farklı kullanıcıdan talep -> yalnızca kurum A yöneticisi CLAIM_CREATED alır.
        MyClaimDetailResponse claimReject = createClaimAs(setup.claimant1(), new ClaimCreateRequest(
                setup.foundReportId(), null, "Benim", "özel 1", List.of()));
        MyClaimDetailResponse claimCancel = createClaimAs(setup.claimant2(), new ClaimCreateRequest(
                setup.foundReportId(), null, "Benim", "özel 2", List.of()));
        claimIds.add(claimReject.id());
        claimIds.add(claimCancel.id());
        assertThat(notificationsFor(setup.managerA().getId()).stream()
                .filter(n -> n.getType() == NotificationType.CLAIM_CREATED)).hasSize(2);
        assertThat(notificationsFor(setup.managerB().getId())).isEmpty();

        // Ret -> yalnızca ilgili talep sahibi CLAIM_REJECTED alır; iç not bildirime sızmaz.
        rejectAs(setup.managerA(), claimReject.id(), "Gizli yönetici iç notu 987");
        Notification rejected = notificationOfType(setup.claimant1().getId(), NotificationType.CLAIM_REJECTED);
        assertThat(rejected.getContent()).doesNotContain("Gizli yönetici iç notu");
        assertThat(notificationsFor(setup.claimant2().getId())).isEmpty();

        // İptal -> ilgili kurum yöneticisi CLAIM_CANCELLED alır; başka kurum yöneticisi almaz.
        cancelAs(setup.claimant2(), claimCancel.id());
        assertThat(notificationsFor(setup.managerA().getId()).stream()
                .filter(n -> n.getType() == NotificationType.CLAIM_CANCELLED
                        && n.getReferenceId().equals(claimCancel.id()))).hasSize(1);
        assertThat(notificationsFor(setup.managerB().getId())).isEmpty();

        // Genel ilan (kurumu yok) -> bildirim yalnızca SUPER_ADMIN'e gider.
        MyClaimDetailResponse generalClaim = createClaimAs(setup.claimant3(), new ClaimCreateRequest(
                setup.generalFoundReportId(), null, "Benim", "özel 3", List.of()));
        claimIds.add(generalClaim.id());
        assertThat(notificationsFor(setup.superAdmin().getId()).stream()
                .filter(n -> n.getType() == NotificationType.CLAIM_CREATED
                        && n.getReferenceId().equals(generalClaim.id()))).hasSize(1);
        assertThat(notificationsFor(setup.managerA().getId()).stream()
                .filter(n -> n.getReferenceId().equals(generalClaim.id()))).isEmpty();
        assertThat(notificationsFor(setup.managerB().getId()).stream()
                .filter(n -> n.getReferenceId().equals(generalClaim.id()))).isEmpty();
    }

    @Test
    void rollback_removesClaimAndItsNotification() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        RollbackSetup setup = template.execute(status -> setUpRollback());
        assertThat(setup).isNotNull();
        long notificationsBefore = notificationsFor(setup.manager().getId()).stream()
                .filter(n -> n.getType() == NotificationType.CLAIM_CREATED).count();

        TransactionTemplate failingTx = new TransactionTemplate(transactionManager);
        try {
            failingTx.executeWithoutResult(status -> {
                authenticate(setup.claimant());
                try {
                    claimService.create(new ClaimCreateRequest(setup.foundReportId(), null, "Benim",
                            "özel", List.of()));
                } finally {
                    SecurityContextHolder.clearContext();
                }
                throw new IllegalStateException("İşlem sonrası bilinçli hata: rollback beklenir");
            });
        } catch (IllegalStateException expected) {
            // beklenen
        }

        // Ne talep ne de bildirim commit edilmiş olmalı.
        java.util.Optional<OwnershipClaim> persistedClaim = template.execute(status ->
                claimRepository.findByClaimantIdAndItemReportId(setup.claimant().getId(), setup.foundReportId()));
        assertThat(persistedClaim).isEmpty();
        long notificationsAfter = notificationsFor(setup.manager().getId()).stream()
                .filter(n -> n.getType() == NotificationType.CLAIM_CREATED).count();
        assertThat(notificationsAfter).isEqualTo(notificationsBefore);
    }

    // --- B3: otomatik reddedilen taleplerin bildirimleri ---

    @Test
    void autoRejectedClaims_notifyTheirOwnersOnApprovalAndHandover_withoutDuplicates() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        Setup2 setup = template.execute(status -> setUpRejectCancel());
        assertThat(setup).isNotNull();

        MyClaimDetailResponse claim1 = createClaimAs(setup.claimant1(), new ClaimCreateRequest(
                setup.foundReportId(), null, "Benim", "özel 1", List.of()));
        MyClaimDetailResponse claim2 = createClaimAs(setup.claimant2(), new ClaimCreateRequest(
                setup.foundReportId(), null, "Benim", "özel 2", List.of()));
        MyClaimDetailResponse claim3 = createClaimAs(setup.claimant3(), new ClaimCreateRequest(
                setup.foundReportId(), null, "Benim", "özel 3", List.of()));
        claimIds.add(claim1.id());
        claimIds.add(claim2.id());
        claimIds.add(claim3.id());

        // Onay: sahip CLAIM_APPROVED; aynı ilandaki diğer tüm aktif talepler otomatik REJECTED + bildirim.
        approveAs(setup.managerA(), claim1.id());
        assertThat(notificationsFor(setup.claimant1().getId()).stream()
                .filter(n -> n.getType() == NotificationType.CLAIM_APPROVED)).hasSize(1);
        Notification autoRejected2 = notificationOfType(setup.claimant2().getId(),
                NotificationType.CLAIM_REJECTED);
        assertThat(autoRejected2.getContent())
                .isEqualTo(NotificationService.CLAIM_AUTO_REJECTED_APPROVAL_CONTENT);
        Notification autoRejected3 = notificationOfType(setup.claimant3().getId(),
                NotificationType.CLAIM_REJECTED);
        assertThat(autoRejected3.getContent())
                .isEqualTo(NotificationService.CLAIM_AUTO_REJECTED_APPROVAL_CONTENT);
        assertThat(claimStatusOf(claim2.id()))
                .isEqualTo(ClaimStatus.REJECTED);
        assertThat(claimStatusOf(claim3.id()))
                .isEqualTo(ClaimStatus.REJECTED);

        // Teslim: zaten REJECTED olan talepler için ikinci bildirim oluşmaz; sahip HANDOVER_COMPLETED alır.
        handoverAs(setup.managerA(), claim1.id());
        assertThat(notificationsFor(setup.claimant1().getId()).stream()
                .filter(n -> n.getType() == NotificationType.HANDOVER_COMPLETED)).hasSize(1);
        List<Notification> claimant2Rejected = notificationsFor(setup.claimant2().getId()).stream()
                .filter(n -> n.getType() == NotificationType.CLAIM_REJECTED).toList();
        assertThat(claimant2Rejected).as("Zaten REJECTED olan talep için tekrar bildirim üretilmemeli").hasSize(1);
        List<Notification> claimant3Rejected = notificationsFor(setup.claimant3().getId()).stream()
                .filter(n -> n.getType() == NotificationType.CLAIM_REJECTED).toList();
        assertThat(claimant3Rejected).as("Zaten REJECTED olan talep için tekrar bildirim üretilmemeli").hasSize(1);
        assertThat(claimStatusOf(claim3.id()))
                .isEqualTo(ClaimStatus.REJECTED);
    }

    // --- Rollback + eşzamanlı dedupe (B1/B3) ---

    @Test
    void rollbackDuringApprove_removesApprovalAndAutoRejectNotifications() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        Setup2 setup = template.execute(status -> setUpRejectCancel());
        assertThat(setup).isNotNull();

        MyClaimDetailResponse claim1 = createClaimAs(setup.claimant1(), new ClaimCreateRequest(
                setup.foundReportId(), null, "Benim", "özel 1", List.of()));
        MyClaimDetailResponse claim2 = createClaimAs(setup.claimant2(), new ClaimCreateRequest(
                setup.foundReportId(), null, "Benim", "özel 2", List.of()));
        claimIds.add(claim1.id());
        claimIds.add(claim2.id());

        TransactionTemplate failingTx = new TransactionTemplate(transactionManager);
        try {
            failingTx.executeWithoutResult(status -> {
                authenticate(setup.managerA());
                try {
                    claimService.approve(claim1.id(), "uygun");
                } finally {
                    SecurityContextHolder.clearContext();
                }
                throw new IllegalStateException("Onay sonrası bilinçli hata: rollback beklenir");
            });
        } catch (IllegalStateException expected) {
            // beklenen
        }

        // Onay, otomatik ret ve bildirimlerin tamamı geri alınmış olmalı.
        assertThat(claimStatusOf(claim1.id()))
                .isEqualTo(ClaimStatus.PENDING);
        assertThat(claimStatusOf(claim2.id()))
                .isEqualTo(ClaimStatus.PENDING);
        assertThat(notificationsFor(setup.claimant1().getId())).isEmpty();
        assertThat(notificationsFor(setup.claimant2().getId())).isEmpty();
    }

    @Test
    void concurrentSameEvent_createsSingleNotification_andDatabaseRejectsRawDuplicate() throws Exception {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        Setup2 setup = template.execute(status -> setUpRejectCancel());
        assertThat(setup).isNotNull();
        MyClaimDetailResponse claim = createClaimAs(setup.claimant1(), new ClaimCreateRequest(
                setup.foundReportId(), null, "Benim", "özel 1", List.of()));
        claimIds.add(claim.id());

        // Aynı olay (CLAIM_APPROVED, claimId) için iki ayrı transaction eşzamanlı bildirim oluşturur.
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        try {
            Future<?> first = executor.submit(() -> runNotificationTask(claim.id(), ready, start, failure));
            Future<?> second = executor.submit(() -> runNotificationTask(claim.id(), ready, start, failure));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            first.get(30, TimeUnit.SECONDS);
            second.get(30, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertThat(failure.get()).as("ON CONFLICT DO NOTHING hata fırlatmamalı").isNull();
        List<Notification> approvedNotifications = notificationsFor(setup.claimant1().getId()).stream()
                .filter(n -> n.getType() == NotificationType.CLAIM_APPROVED).toList();
        assertThat(approvedNotifications).as("Eşzamanlı iki transaction tek bildirim üretmeli").hasSize(1);

        // DB seviyesi garanti: unique index doğrudan ikinci kaydı reddeder.
        Throwable duplicateError = null;
        try {
            template.executeWithoutResult(status -> {
                Notification duplicate = new Notification();
                duplicate.setRecipient(userRepository.findById(setup.claimant1().getId()).orElseThrow());
                duplicate.setType(NotificationType.CLAIM_APPROVED);
                duplicate.setTitle(NotificationService.CLAIM_APPROVED_TITLE);
                duplicate.setContent(NotificationService.CLAIM_APPROVED_CONTENT);
                duplicate.setRead(false);
                duplicate.setReferenceType("OwnershipClaim");
                duplicate.setReferenceId(claim.id());
                notificationRepository.saveAndFlush(duplicate);
            });
        } catch (RuntimeException e) {
            duplicateError = e;
        }
        assertThat(duplicateError).as("uk_notifications_event ikinci kaydı reddetmeli").isNotNull();
        assertThat(notificationsFor(setup.claimant1().getId()).stream()
                .filter(n -> n.getType() == NotificationType.CLAIM_APPROVED)).hasSize(1);
    }

    private void runNotificationTask(Long claimId, CountDownLatch ready, CountDownLatch start,
                                     AtomicReference<Throwable> failure) {
        ready.countDown();
        try {
            start.await(5, TimeUnit.SECONDS);
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                OwnershipClaim loaded = claimRepository.findById(claimId).orElseThrow();
                notificationService.notifyClaimApproved(loaded);
            });
        } catch (Throwable t) {
            failure.compareAndSet(null, t);
        }
    }

    // --- Yardımcılar ---

    private record FlowSetup(User managerA, User managerB, User reporter, User claimant, User superAdmin,
                             Long lostReportId, Long foundReportId) {
    }

    private record Setup2(User managerA, User managerB, User claimant1, User claimant2, User claimant3,
                          User superAdmin, Long foundReportId, Long generalFoundReportId) {
    }

    private record RollbackSetup(User manager, User claimant, Long foundReportId) {
    }

    private FlowSetup setUpFlow() {
        Institution institutionA = createInstitution("A");
        Institution institutionB = createInstitution("B");
        User managerA = createManager(institutionA, "flow-manager-a");
        User managerB = createManager(institutionB, "flow-manager-b");
        User reporter = createUser("flow-reporter", User.GlobalRole.USER);
        User claimant = createUser("flow-claimant", User.GlobalRole.USER);
        User superAdmin = createUser("flow-superadmin", User.GlobalRole.SUPER_ADMIN);
        Category category = categoryRepository.findByNameIgnoreCase("Elektronik").orElseThrow();
        ItemReport lost = saveReport(claimant, ReportType.LOST, category, institutionA, BASE);
        ItemReport found = saveReport(reporter, ReportType.FOUND, category, institutionA, BASE.plus(Duration.ofHours(1)));
        return new FlowSetup(managerA, managerB, reporter, claimant, superAdmin, lost.getId(), found.getId());
    }

    private Setup2 setUpRejectCancel() {
        Institution institutionA = createInstitution("A");
        Institution institutionB = createInstitution("B");
        User managerA = createManager(institutionA, "rc-manager-a");
        User managerB = createManager(institutionB, "rc-manager-b");
        User reporter = createUser("rc-reporter", User.GlobalRole.USER);
        User claimant1 = createUser("rc-claimant1", User.GlobalRole.USER);
        User claimant2 = createUser("rc-claimant2", User.GlobalRole.USER);
        User claimant3 = createUser("rc-claimant3", User.GlobalRole.USER);
        User superAdmin = createUser("rc-superadmin", User.GlobalRole.SUPER_ADMIN);
        Category category = categoryRepository.findByNameIgnoreCase("Elektronik").orElseThrow();
        ItemReport found = saveReport(reporter, ReportType.FOUND, category, institutionA, BASE);
        ItemReport generalFound = saveReport(reporter, ReportType.FOUND, category, null, BASE);
        return new Setup2(managerA, managerB, claimant1, claimant2, claimant3, superAdmin,
                found.getId(), generalFound.getId());
    }

    private RollbackSetup setUpRollback() {
        Institution institutionA = createInstitution("A");
        User manager = createManager(institutionA, "rb-manager");
        User reporter = createUser("rb-reporter", User.GlobalRole.USER);
        User claimant = createUser("rb-claimant", User.GlobalRole.USER);
        Category category = categoryRepository.findByNameIgnoreCase("Elektronik").orElseThrow();
        ItemReport found = saveReport(reporter, ReportType.FOUND, category, institutionA, BASE);
        return new RollbackSetup(manager, claimant, found.getId());
    }

    private ClaimStatus claimStatusOf(Long claimId) {
        TransactionTemplate local = new TransactionTemplate(transactionManager);
        ClaimStatus status = local.execute(tx -> claimRepository.findById(claimId).orElseThrow().getStatus());
        return status;
    }

    private List<Notification> notificationsFor(Long userId) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        List<Notification> result = template.execute(status -> notificationRepository.findByRecipientId(userId));
        return result == null ? List.of() : result;
    }

    private Notification notificationOfType(Long userId, NotificationType type) {
        return notificationsFor(userId).stream().filter(n -> n.getType() == type).findFirst().orElseThrow();
    }

    private void authenticate(User user) {
        String role = user.getGlobalRole().name();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                String.valueOf(user.getId()), null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    private MyClaimDetailResponse createClaimAs(User user, ClaimCreateRequest request) {
        return new TransactionTemplate(transactionManager).execute(status -> {
            authenticate(user);
            try {
                return claimService.create(request);
            } finally {
                SecurityContextHolder.clearContext();
            }
        });
    }

    private void approveAs(User manager, Long claimId) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            authenticate(manager);
            try {
                claimService.approve(claimId, "uygun");
            } finally {
                SecurityContextHolder.clearContext();
            }
        });
    }

    private void rejectAs(User manager, Long claimId, String note) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            authenticate(manager);
            try {
                claimService.reject(claimId, note);
            } finally {
                SecurityContextHolder.clearContext();
            }
        });
    }

    private void cancelAs(User claimant, Long claimId) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            authenticate(claimant);
            try {
                claimService.cancel(claimId);
            } finally {
                SecurityContextHolder.clearContext();
            }
        });
    }

    private void handoverAs(User manager, Long claimId) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            authenticate(manager);
            try {
                handoverService.completeHandover(claimId, "Tutanak imzalandı");
            } finally {
                SecurityContextHolder.clearContext();
            }
        });
    }

    private User createUser(String prefix, User.GlobalRole role) {
        User user = new User();
        user.setEmail(prefix + "-" + UUID.randomUUID() + "@example.com");
        user.setFullName("Notification " + prefix);
        user.setPasswordHash("$2a$10$integrationtesthashvalue000000000000000000000000000");
        user.setGlobalRole(role);
        user.setStatus(User.UserStatus.ACTIVE);
        User saved = userRepository.save(user);
        userIds.add(saved.getId());
        return saved;
    }

    private Institution createInstitution(String suffix) {
        Institution institution = new Institution();
        institution.setName("Bildirim Kurum " + suffix + " " + UUID.randomUUID());
        institution.setCode("nt-" + suffix.toLowerCase() + "-" + UUID.randomUUID().toString().substring(0, 8));
        institution.setStatus(Institution.InstitutionStatus.ACTIVE);
        Institution saved = institutionRepository.save(institution);
        institutionIds.add(saved.getId());
        return saved;
    }

    private User createManager(Institution institution, String prefix) {
        User manager = createUser(prefix, User.GlobalRole.USER);
        InstitutionMembership membership = new InstitutionMembership();
        membership.setUser(manager);
        membership.setInstitution(institution);
        membership.setRole(InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER);
        membershipRepository.save(membership);
        return manager;
    }

    private ItemReport saveReport(User reporter, ReportType type, Category category, Institution institution,
                                  Instant incidentAt) {
        ItemReport report = new ItemReport();
        report.setReporter(reporter);
        report.setCategory(category);
        report.setInstitution(institution);
        report.setType(type);
        report.setStatus(ReportStatus.PUBLISHED);
        report.setIncidentAt(incidentAt);
        report.setPublishedAt(Instant.now());
        report.setTitle("Bildirim test ilanı");
        report.setDescription("Kütüphanede masada unutuldu, siyah kılıfı var ve ekranı çizik.");
        report.setLocation("Merkez Kütüphane ikinci kat");
        report.setBrand("Apple");
        report.setColor("Siyah");
        report.setModel("iPhone 15");
        report.setDistinguishingFeatures("ekran koruyucu kenarında çizik");
        ItemReport saved = reportRepository.saveAndFlush(report);
        reportIds.add(saved.getId());
        return saved;
    }
}
