package com.fynora.claim;

import static org.assertj.core.api.Assertions.assertThat;

import com.fynora.category.entity.Category;
import com.fynora.category.repository.CategoryRepository;
import com.fynora.claim.dto.ClaimCreateRequest;
import com.fynora.claim.dto.MyClaimDetailResponse;
import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.claim.repository.OwnershipClaimRepository;
import com.fynora.claim.service.ClaimService;
import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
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
import com.fynora.notification.entity.Notification;
import com.fynora.notification.entity.Notification.NotificationType;
import com.fynora.notification.repository.NotificationRepository;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Gerçek PostgreSQL üzerinde sahiplik talebi eşzamanlılık testleri:
 * <ul>
 *   <li>Aynı ilan için iki farklı talebin eşzamanlı onaylanması: yalnızca biri onaylanır.</li>
 *   <li>Aynı talep için eşzamanlı iki teslim tamamlama: yalnızca bir teslim kaydı oluşur.</li>
 * </ul>
 */
@SpringBootTest
@TestPropertySource(properties = {
        "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789",
        "fynora.storage.base-path=target/test-storage"
})
class ClaimConcurrencyIntegrationTest {

    private static final Instant BASE = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private ClaimService claimService;
    @Autowired
    private HandoverService handoverService;
    @Autowired
    private OwnershipClaimRepository claimRepository;
    @Autowired
    private HandoverRepository handoverRepository;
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
    private MatchSuggestionRepository matchRepository;
    @Autowired
    private NotificationRepository notificationRepository;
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
                notificationRepository.deleteAll(notificationRepository.findByRecipientId(userId));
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
    void concurrentApprovalsOfTwoClaimsForSameReport_onlyOneSucceeds() throws Exception {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        Scenario scenario = template.execute(status -> setUpScenario());
        assertThat(scenario).isNotNull();

        AtomicReference<Throwable> failure = runConcurrently(
                () -> approveAs(scenario.manager(), scenario.claimA()),
                () -> approveAs(scenario.manager(), scenario.claimB()));

        Throwable thrown = failure.get();
        // Beklenen iş kuralı çatışması (409) hariç hata olmamalı.
        if (thrown != null) {
            assertThat(thrown).isInstanceOf(ApiException.class);
            assertThat(((ApiException) thrown).getErrorCode()).isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
        }

        List<OwnershipClaim> claims = template.execute(status -> List.of(
                claimRepository.findById(scenario.claimA()).orElseThrow(),
                claimRepository.findById(scenario.claimB()).orElseThrow()));
        long approvedCount = claims.stream().filter(c -> c.getStatus() == ClaimStatus.APPROVED).count();
        long rejectedCount = claims.stream().filter(c -> c.getStatus() == ClaimStatus.REJECTED).count();
        assertThat(approvedCount).as("Aynı ilan için en fazla bir talep onaylanabilir").isEqualTo(1);
        assertThat(rejectedCount).as("Diğer talep tutarlı biçimde reddedilmiş olmalı").isEqualTo(1);

        // Kazanan talep için eşzamanlı iki teslim denemesi: yalnızca bir handover oluşur.
        Long approvedClaimId = claims.stream()
                .filter(c -> c.getStatus() == ClaimStatus.APPROVED)
                .findFirst().orElseThrow().getId();
        AtomicReference<Throwable> handoverFailure = runConcurrently(
                () -> handoverAs(scenario.manager(), approvedClaimId),
                () -> handoverAs(scenario.manager(), approvedClaimId));
        Throwable handoverThrown = handoverFailure.get();
        if (handoverThrown != null) {
            assertThat(handoverThrown).isInstanceOf(ApiException.class);
            assertThat(((ApiException) handoverThrown).getErrorCode()).isIn(
                    ErrorCode.BUSINESS_RULE_VIOLATION, ErrorCode.RESOURCE_NOT_FOUND);
        }

        OwnershipClaim completed = template.execute(status -> claimRepository.findById(approvedClaimId).orElseThrow());
        assertThat(completed.getStatus()).isEqualTo(ClaimStatus.COMPLETED);
        java.util.Optional<Handover> handover = template.execute(status ->
                handoverRepository.findByClaimId(approvedClaimId));
        assertThat(handover).isPresent();
        ItemReport closedReport = template.execute(status ->
                reportRepository.findById(scenario.foundReportId()).orElseThrow());
        assertThat(closedReport.getStatus()).isEqualTo(ReportStatus.CLOSED);
    }

    // --- B1: terminal durumların ezilmediğini doğrulayan gerçek yarış testleri ---

    @Test
    void raceApproveVsCancel_terminalStateIsCancelled_andReportStaysPublished() throws Exception {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        SingleScenario scenario = template.execute(status -> setUpSinglePendingClaim());
        assertThat(scenario).isNotNull();

        List<Throwable> outcomes = runPair(
                () -> approveAs(scenario.manager(), scenario.claimId()),
                () -> cancelAs(scenario.claimant(), scenario.claimId()));

        // Cancel her iki sıralamada da geçerli olmalı; approve ise ya önce çalışıp iptal edilmeli
        // ya da CANCELLED durumu görüp 409 almalı. CANCELLED hiçbir koşulda APPROVED'a ezilmemeli.
        assertThat(outcomes.get(1)).as("Kullanıcı iptali hata fırlatmamalı").isNull();
        Throwable approveError = outcomes.get(0);
        if (approveError != null) {
            assertThat(approveError).isInstanceOf(ApiException.class);
            assertThat(((ApiException) approveError).getErrorCode()).isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
        }
        OwnershipClaim claim = template.execute(status -> claimRepository.findById(scenario.claimId()).orElseThrow());
        List<Notification> claimantNotifications = notificationsFor(scenario.claimant().getId());
        long approvedNotifications = claimantNotifications.stream()
                .filter(n -> n.getType() == NotificationType.CLAIM_APPROVED).count();
        assertThat(approvedNotifications).as("CLAIM_APPROVED yalnizca onay gercekten basariliysa olusmali")
                .isEqualTo(approveError == null ? 1 : 0);
        assertThat(claimantNotifications.stream().filter(n -> n.getType() == NotificationType.CLAIM_APPROVED).count())
                .as("Ayni olay icin duplicate CLAIM_APPROVED olmamali").isLessThanOrEqualTo(1);
        long cancelledNotifications = notificationsFor(scenario.manager().getId()).stream()
                .filter(n -> n.getType() == NotificationType.CLAIM_CANCELLED).count();
        assertThat(cancelledNotifications).as("CLAIM_CANCELLED iptal basarili oldugu icin tam bir kez olusmali")
                .isEqualTo(1);
        assertThat(claim.getStatus()).as("Onay, kullanıcı iptalini ezmemeli").isEqualTo(ClaimStatus.CANCELLED);
        ItemReport report = template.execute(status -> reportRepository.findById(scenario.reportId()).orElseThrow());
        assertThat(report.getStatus()).isEqualTo(ReportStatus.PUBLISHED);
    }

    @Test
    void raceApproveVsReject_onlyOneDecisionWins_andStaleApproveNeverOverwritesRejected() throws Exception {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        SingleScenario scenario = template.execute(status -> setUpSinglePendingClaim());
        assertThat(scenario).isNotNull();

        List<Throwable> outcomes = runPair(
                () -> approveAs(scenario.manager(), scenario.claimId()),
                () -> rejectAs(scenario.manager(), scenario.claimId()));

        long successes = outcomes.stream().filter(java.util.Objects::isNull).count();
        assertThat(successes).as("Tam olarak bir karar kazanmalı").isEqualTo(1);
        Throwable loser = outcomes.stream().filter(java.util.Objects::nonNull).findFirst().orElseThrow();
        assertThat(loser).isInstanceOf(ApiException.class);
        assertThat(((ApiException) loser).getErrorCode()).isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);

        OwnershipClaim claim = template.execute(status -> claimRepository.findById(scenario.claimId()).orElseThrow());
        ClaimStatus finalStatus = claim.getStatus();
        assertThat(finalStatus).isIn(ClaimStatus.APPROVED, ClaimStatus.REJECTED);
        // Final durum kazanan işlemin kararıyla tutarlı olmalı (stale yazma ile ezilmemiş olmalı).
        if (outcomes.get(0) == null) {
            assertThat(finalStatus).isEqualTo(ClaimStatus.APPROVED);
        } else {
            assertThat(finalStatus).as("Ret kararı sonradan APPROVED ile ezilmemeli")
                    .isEqualTo(ClaimStatus.REJECTED);
        }
    }

    @Test
    void raceCompleteHandoverVsCancel_neverDeliversCancelledClaim() throws Exception {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        ApprovedScenario scenario = template.execute(status -> setUpApprovedClaimWithSuggestion());
        assertThat(scenario).isNotNull();

        List<Throwable> outcomes = runPair(
                () -> handoverAs(scenario.manager(), scenario.claimId()),
                () -> cancelAs(scenario.claimant(), scenario.claimId()));

        long successes = outcomes.stream().filter(java.util.Objects::isNull).count();
        assertThat(successes).as("Tam olarak bir işlem kazanmalı").isEqualTo(1);
        Throwable loser = outcomes.stream().filter(java.util.Objects::nonNull).findFirst().orElseThrow();
        assertThat(loser).isInstanceOf(ApiException.class);
        assertThat(((ApiException) loser).getErrorCode()).isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);

        OwnershipClaim claim = template.execute(status -> claimRepository.findById(scenario.claimId()).orElseThrow());
        ItemReport report = template.execute(status -> reportRepository.findById(scenario.foundReportId()).orElseThrow());
        java.util.Optional<Handover> handover = template.execute(status ->
                handoverRepository.findByClaimId(scenario.claimId()));
        MatchSuggestion suggestion = template.execute(status ->
                matchRepository.findById(scenario.suggestionId()).orElseThrow());

        if (outcomes.get(0) == null) {
            // Teslim kazandı: ilan kapanır, teslim kaydı oluşur, eşleşme ACCEPTED olur.
            assertThat(claim.getStatus()).isEqualTo(ClaimStatus.COMPLETED);
            assertThat(report.getStatus()).isEqualTo(ReportStatus.CLOSED);
            assertThat(handover).isPresent();
            assertThat(suggestion.getStatus()).isEqualTo(MatchStatus.ACCEPTED);
        } else {
            // İptal kazandı: teslim tamamlanmamıştır, ilan yayında ve eşleşme PENDING kalır.
            assertThat(claim.getStatus()).isEqualTo(ClaimStatus.CANCELLED);
            assertThat(report.getStatus()).isEqualTo(ReportStatus.PUBLISHED);
            assertThat(handover).isEmpty();
            assertThat(suggestion.getStatus()).isEqualTo(MatchStatus.PENDING);
        }
        List<Notification> claimantNotifications = notificationsFor(scenario.claimant().getId());
        long handoverNotifications = claimantNotifications.stream()
                .filter(n -> n.getType() == NotificationType.HANDOVER_COMPLETED).count();
        long cancelledNotifications = notificationsFor(scenario.manager().getId()).stream()
                .filter(n -> n.getType() == NotificationType.CLAIM_CANCELLED).count();
        if (outcomes.get(0) == null) {
            assertThat(handoverNotifications).as("Teslim kazandiysa tek HANDOVER_COMPLETED olmali").isEqualTo(1);
            assertThat(cancelledNotifications).as("Iptal kaybettigi icin CLAIM_CANCELLED olmamali").isZero();
        } else {
            assertThat(handoverNotifications).as("Iptal kazandiysa HANDOVER_COMPLETED olmamali").isZero();
            assertThat(cancelledNotifications).as("Iptal kazandiysa tek CLAIM_CANCELLED olmali").isEqualTo(1);
        }
        assertThat(handoverNotifications).isLessThanOrEqualTo(1);
        assertThat(cancelledNotifications).isLessThanOrEqualTo(1);
    }

    private List<Notification> notificationsFor(Long userId) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        List<Notification> result = template.execute(status -> notificationRepository.findByRecipientId(userId));
        return result == null ? List.of() : result;
    }

    private record SingleScenario(Long claimId, Long reportId, User claimant, User manager) {
    }

    private record ApprovedScenario(Long claimId, Long foundReportId, Long suggestionId, User claimant, User manager) {
    }

    private SingleScenario setUpSinglePendingClaim() {
        Institution institution = saveInstitution();
        User reporter = createUser("race-reporter", User.GlobalRole.USER);
        User claimant = createUser("race-claimant", User.GlobalRole.USER);
        User manager = createManager(institution, "race-manager");
        ItemReport found = saveFoundReport(reporter, institution);
        MyClaimDetailResponse claim = createClaimAs(claimant,
                new ClaimCreateRequest(found.getId(), null, "Benim", "özel bilgi", List.of()));
        claimIds.add(claim.id());
        return new SingleScenario(claim.id(), found.getId(), claimant, manager);
    }

    private ApprovedScenario setUpApprovedClaimWithSuggestion() {
        Institution institution = saveInstitution();
        User reporter = createUser("race2-reporter", User.GlobalRole.USER);
        User claimant = createUser("race2-claimant", User.GlobalRole.USER);
        User manager = createManager(institution, "race2-manager");
        ItemReport found = saveFoundReport(reporter, institution);
        ItemReport lost = new ItemReport();
        lost.setReporter(claimant);
        lost.setCategory(found.getCategory());
        lost.setInstitution(institution);
        lost.setType(ReportType.LOST);
        lost.setStatus(ReportStatus.PUBLISHED);
        lost.setIncidentAt(BASE.minus(java.time.Duration.ofHours(1)));
        lost.setPublishedAt(Instant.now());
        lost.setTitle("Eşzamanlı kayıp ilanı");
        lost.setDescription("Kütüphanede kaybedildi, siyah kılıflı.");
        lost.setLocation("Merkez Kütüphane ikinci kat");
        lost = reportRepository.saveAndFlush(lost);
        reportIds.add(lost.getId());

        MatchSuggestion suggestion = new MatchSuggestion();
        suggestion.setLostReport(lost);
        suggestion.setFoundReport(found);
        suggestion.setSimilarityScore(new java.math.BigDecimal("0.9000"));
        suggestion.setScoreBreakdown("CATEGORY=100.0/25");
        suggestion.setStatus(MatchStatus.PENDING);
        suggestion = matchRepository.saveAndFlush(suggestion);

        MyClaimDetailResponse claim = createClaimAs(claimant,
                new ClaimCreateRequest(found.getId(), suggestion.getId(), "Benim", "özel bilgi", List.of()));
        claimIds.add(claim.id());
        approveAs(manager, claim.id());
        return new ApprovedScenario(claim.id(), found.getId(), suggestion.getId(), claimant, manager);
    }

    private Institution saveInstitution() {
        Institution institution = new Institution();
        institution.setName("Race Kurum " + UUID.randomUUID());
        institution.setCode("rk-" + UUID.randomUUID().toString().substring(0, 8));
        institution.setStatus(Institution.InstitutionStatus.ACTIVE);
        institution = institutionRepository.save(institution);
        institutionIds.add(institution.getId());
        return institution;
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

    private ItemReport saveFoundReport(User reporter, Institution institution) {
        Category category = categoryRepository.findByNameIgnoreCase("Elektronik").orElseThrow();
        ItemReport found = new ItemReport();
        found.setReporter(reporter);
        found.setCategory(category);
        found.setInstitution(institution);
        found.setType(ReportType.FOUND);
        found.setStatus(ReportStatus.PUBLISHED);
        found.setIncidentAt(BASE);
        found.setPublishedAt(Instant.now());
        found.setTitle("Eşzamanlı talep ilanı");
        found.setDescription("Kütüphanede masada bulundu, siyah kılıflı ve ekranı çizik.");
        found.setLocation("Merkez Kütüphane ikinci kat");
        found = reportRepository.saveAndFlush(found);
        reportIds.add(found.getId());
        return found;
    }

    private List<Throwable> runPair(Runnable first, Runnable second) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        Throwable[] errors = new Throwable[2];
        try {
            Future<?> taskA = executor.submit(() -> runTask(first, ready, start, errors, 0));
            Future<?> taskB = executor.submit(() -> runTask(second, ready, start, errors, 1));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            taskA.get(30, TimeUnit.SECONDS);
            taskB.get(30, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
        return java.util.Arrays.asList(errors[0], errors[1]);
    }

    private static void runTask(Runnable task, CountDownLatch ready, CountDownLatch start,
                                Throwable[] errors, int index) {
        ready.countDown();
        try {
            start.await(5, TimeUnit.SECONDS);
            task.run();
        } catch (Throwable t) {
            errors[index] = t;
        }
    }

    private void cancelAs(User claimant, Long claimId) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.executeWithoutResult(status -> {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                    String.valueOf(claimant.getId()), null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
            try {
                claimService.cancel(claimId);
            } finally {
                SecurityContextHolder.clearContext();
            }
        });
    }

    private void rejectAs(User manager, Long claimId) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.executeWithoutResult(status -> {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                    String.valueOf(manager.getId()), null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
            try {
                claimService.reject(claimId, "ret");
            } finally {
                SecurityContextHolder.clearContext();
            }
        });
    }

    // --- Yardımcılar ---

    private record Scenario(Long claimA, Long claimB, Long foundReportId, User manager) {
    }

    private Scenario setUpScenario() {
        Institution institution = new Institution();
        institution.setName("Concurrent Kurum " + UUID.randomUUID());
        institution.setCode("ck-" + UUID.randomUUID().toString().substring(0, 8));
        institution.setStatus(Institution.InstitutionStatus.ACTIVE);
        institution = institutionRepository.save(institution);
        institutionIds.add(institution.getId());

        User reporter = createUser("cc-reporter", User.GlobalRole.USER);
        User claimantA = createUser("cc-claimant-a", User.GlobalRole.USER);
        User claimantB = createUser("cc-claimant-b", User.GlobalRole.USER);
        User manager = createUser("cc-manager", User.GlobalRole.USER);
        InstitutionMembership membership = new InstitutionMembership();
        membership.setUser(manager);
        membership.setInstitution(institution);
        membership.setRole(InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER);
        membershipRepository.save(membership);

        Category category = categoryRepository.findByNameIgnoreCase("Elektronik").orElseThrow();
        ItemReport found = new ItemReport();
        found.setReporter(reporter);
        found.setCategory(category);
        found.setInstitution(institution);
        found.setType(ReportType.FOUND);
        found.setStatus(ReportStatus.PUBLISHED);
        found.setIncidentAt(BASE);
        found.setPublishedAt(Instant.now());
        found.setTitle("Eşzamanlı talep ilanı");
        found.setDescription("Kütüphanede masada bulundu, siyah kılıflı ve ekranı çizik.");
        found.setLocation("Merkez Kütüphane ikinci kat");
        found = reportRepository.saveAndFlush(found);
        reportIds.add(found.getId());

        ClaimCreateRequest requestA = new ClaimCreateRequest(found.getId(), null, "Benim", "özel bilgi A", List.of());
        ClaimCreateRequest requestB = new ClaimCreateRequest(found.getId(), null, "Benim", "özel bilgi B", List.of());
        MyClaimDetailResponse claimA = createClaimAs(claimantA, requestA);
        MyClaimDetailResponse claimB = createClaimAs(claimantB, requestB);
        claimIds.add(claimA.id());
        claimIds.add(claimB.id());
        return new Scenario(claimA.id(), claimB.id(), found.getId(), manager);
    }

    private MyClaimDetailResponse createClaimAs(User user, ClaimCreateRequest request) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                String.valueOf(user.getId()), null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
        try {
            return claimService.create(request);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void approveAs(User manager, Long claimId) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.executeWithoutResult(status -> {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                    String.valueOf(manager.getId()), null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
            try {
                claimService.approve(claimId, "onay");
            } finally {
                SecurityContextHolder.clearContext();
            }
        });
    }

    private void handoverAs(User manager, Long claimId) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.executeWithoutResult(status -> {
            SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                    String.valueOf(manager.getId()), null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
            try {
                handoverService.completeHandover(claimId, "teslim");
            } finally {
                SecurityContextHolder.clearContext();
            }
        });
    }

    private AtomicReference<Throwable> runConcurrently(Runnable first, Runnable second) throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        try {
            Future<?> taskA = executor.submit(() -> runTask(first, ready, start, failure));
            Future<?> taskB = executor.submit(() -> runTask(second, ready, start, failure));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            taskA.get(30, TimeUnit.SECONDS);
            taskB.get(30, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
        return failure;
    }

    private static void runTask(Runnable task, CountDownLatch ready, CountDownLatch start,
                                AtomicReference<Throwable> failure) {
        ready.countDown();
        try {
            start.await(5, TimeUnit.SECONDS);
            task.run();
        } catch (Throwable t) {
            failure.compareAndSet(null, t);
        }
    }

    private User createUser(String prefix, User.GlobalRole role) {
        User user = new User();
        user.setEmail(prefix + "-" + UUID.randomUUID() + "@example.com");
        user.setFullName("Concurrent " + prefix);
        user.setPasswordHash("$2a$10$integrationtesthashvalue000000000000000000000000000");
        user.setGlobalRole(role);
        user.setStatus(User.UserStatus.ACTIVE);
        User saved = userRepository.save(user);
        userIds.add(saved.getId());
        return saved;
    }
}
