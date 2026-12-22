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
import com.fynora.notification.entity.Notification;
import com.fynora.notification.entity.Notification.NotificationType;
import com.fynora.notification.repository.NotificationRepository;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
 * B2/B3 gerçek commit entegrasyon testi: {@code @Transactional} kullanılmaz; teslim gerçek transaction'da
 * commit edilir ve eşleşme durumları DB'den taze okunarak doğrulanır.
 * <ul>
 *   <li>İlgili PENDING eşleşme ACCEPTED olur.</li>
 *   <li>Aynı FOUND ilanının diğer PENDING eşleşmeleri aynı transaction içinde EXPIRED olur.</li>
 *   <li>REJECTED eşleşme ve yönetici karar bilgileri değişmez.</li>
 *   <li>Başka kullanıcının eşleşmesi ACCEPTED olmaz.</li>
 * </ul>
 */
@SpringBootTest
@TestPropertySource(properties = {
        "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789",
        "fynora.storage.base-path=target/test-storage"
})
class HandoverMatchExpiryIntegrationTest {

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
    void handoverCompletion_acceptsRelatedPending_expiresOtherPending_andPreservesRejected() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        Setup setup = template.execute(status -> setUpScenario());
        assertThat(setup).isNotNull();

        // Teslim tamamlanır; transaction gerçekten commit edilir.
        TransactionTemplate handoverTx = new TransactionTemplate(transactionManager);
        handoverTx.executeWithoutResult(status -> {
            authenticate(setup.manager());
            try {
                handoverService.completeHandover(setup.claimId(), "teslim edildi");
            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        // Tüm durumlar yeni transaction'da DB'den taze okunur.
        OwnershipClaim claim = template.execute(status -> claimRepository.findById(setup.claimId()).orElseThrow());
        ItemReport report = template.execute(status -> reportRepository.findById(setup.foundReportId()).orElseThrow());
        MatchSuggestion accepted = template.execute(status -> matchRepository.findById(setup.linkedSuggestionId()).orElseThrow());
        MatchSuggestion otherPending = template.execute(status -> matchRepository.findById(setup.otherPendingSuggestionId()).orElseThrow());
        MatchSuggestion rejected = template.execute(status -> matchRepository.findById(setup.rejectedSuggestionId()).orElseThrow());

        assertThat(claim.getStatus()).isEqualTo(ClaimStatus.COMPLETED);
        assertThat(report.getStatus()).isEqualTo(ReportStatus.CLOSED);
        java.util.Optional<com.fynora.handover.entity.Handover> handover = template.execute(status ->
                handoverRepository.findByClaimId(setup.claimId()));
        assertThat(handover).isPresent();

        // İlgili PENDING eşleşme ACCEPTED
        assertThat(accepted.getStatus()).isEqualTo(MatchStatus.ACCEPTED);
        // Diğer kullanıcıya ait PENDING eşleşme aynı transaction'da EXPIRED (dispatcher'a bağlı değil)
        assertThat(otherPending.getStatus()).isEqualTo(MatchStatus.EXPIRED);
        // Yöneticinin REJECTED kararı ve karar meta verileri korunur
        assertThat(rejected.getStatus()).isEqualTo(MatchStatus.REJECTED);
        assertThat(rejected.getDecidedBy().getId()).isEqualTo(setup.rejectingManagerId());
        assertThat(rejected.getDecidedAt()).isNotNull();
        assertThat(rejected.getDecisionNote()).isEqualTo("yanlış eşleşme");
        List<MatchSuggestion> remainingPending = template.execute(status ->
                matchRepository.findByFoundReportIdAndStatus(setup.foundReportId(), MatchStatus.PENDING));
        assertThat(remainingPending).as("Teslimden sonra ilanda PENDING eşleşme kalmamalı").isEmpty();
    }

    @Test
    void handoverCompletion_rollback_leavesNoHandoverOrStatusChanges() {
        // İlan kapalı olduğu için teslim reddedilir; claim/report/handover/eşleşme durumları değişmeden kalır.
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        Setup setup = template.execute(status -> setUpScenario());
        template.executeWithoutResult(status -> {
            ItemReport report = reportRepository.findById(setup.foundReportId()).orElseThrow();
            report.setStatus(ReportStatus.CLOSED);
            reportRepository.saveAndFlush(report);
        });

        Throwable thrown = null;
        try {
            template.executeWithoutResult(status -> {
                authenticate(setup.manager());
                try {
                    handoverService.completeHandover(setup.claimId(), "deneme");
                } finally {
                    SecurityContextHolder.clearContext();
                }
            });
        } catch (Throwable t) {
            thrown = t;
        }
        assertThat(thrown).isNotNull();

        ClaimStatus claimStatus = template.execute(status ->
                claimRepository.findById(setup.claimId()).orElseThrow().getStatus());
        assertThat(claimStatus).isEqualTo(ClaimStatus.APPROVED);
        java.util.Optional<com.fynora.handover.entity.Handover> handover = template.execute(status ->
                handoverRepository.findByClaimId(setup.claimId()));
        assertThat(handover).isEmpty();
        MatchStatus linkedStatus = template.execute(status ->
                matchRepository.findById(setup.linkedSuggestionId()).orElseThrow().getStatus());
        assertThat(linkedStatus).isEqualTo(MatchStatus.PENDING);
        MatchStatus otherStatus = template.execute(status ->
                matchRepository.findById(setup.otherPendingSuggestionId()).orElseThrow().getStatus());
        assertThat(otherStatus).isEqualTo(MatchStatus.PENDING);
    }

    @Test
    void handoverCompletion_rollback_leavesNoHandoverStatusChangesOrNotifications() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        Setup setup = template.execute(status -> setUpScenario());
        assertThat(setup).isNotNull();

        User secondClaimant = template.execute(status -> createUser("ex-claim2", User.GlobalRole.USER));
        assertThat(secondClaimant).isNotNull();
        MyClaimDetailResponse secondClaim = new TransactionTemplate(transactionManager).execute(status -> {
            authenticate(secondClaimant);
            try {
                return claimService.create(new ClaimCreateRequest(setup.foundReportId(), null, "Ikinci talep",
                        "ozel bilgi 2", List.of()));
            } finally {
                SecurityContextHolder.clearContext();
            }
        });
        claimIds.add(secondClaim.id());

        Long claimantId = template.execute(status ->
                claimRepository.findById(setup.claimId()).orElseThrow().getClaimant().getId());
        long claimantNotificationsBefore = notificationsFor(claimantId).size();
        long managerNotificationsBefore = notificationsFor(setup.manager().getId()).size();
        assertThat(notificationsFor(secondClaimant.getId())).isEmpty();
        assertThat(notificationsFor(claimantId)).extracting(Notification::getType)
                .doesNotContain(NotificationType.HANDOVER_COMPLETED);

        Throwable thrown = null;
        try {
            template.executeWithoutResult(status -> {
                authenticate(setup.manager());
                try {
                    handoverService.completeHandover(setup.claimId(), "teslim denemesi");
                } finally {
                    SecurityContextHolder.clearContext();
                }
                throw new IllegalStateException("Teslim sonrasi bilincli hata: rollback beklenir");
            });
        } catch (Throwable t) {
            thrown = t;
        }
        assertThat(thrown).isInstanceOf(IllegalStateException.class);

        // Kalicilasmamis olmasi gereken tum durumlar DB den taze okunur.
        ClaimStatus approvedStatus = template.execute(status ->
                claimRepository.findById(setup.claimId()).orElseThrow().getStatus());
        assertThat(approvedStatus).isEqualTo(ClaimStatus.APPROVED);
        ClaimStatus secondStatus = template.execute(status ->
                claimRepository.findById(secondClaim.id()).orElseThrow().getStatus());
        assertThat(secondStatus).isEqualTo(ClaimStatus.PENDING);
        ReportStatus reportStatus = template.execute(status ->
                reportRepository.findById(setup.foundReportId()).orElseThrow().getStatus());
        assertThat(reportStatus).isEqualTo(ReportStatus.PUBLISHED);
        java.util.Optional<com.fynora.handover.entity.Handover> handover = template.execute(status ->
                handoverRepository.findByClaimId(setup.claimId()));
        assertThat(handover).isEmpty();

        MatchStatus linkedStatus = template.execute(status ->
                matchRepository.findById(setup.linkedSuggestionId()).orElseThrow().getStatus());
        MatchStatus otherStatus = template.execute(status ->
                matchRepository.findById(setup.otherPendingSuggestionId()).orElseThrow().getStatus());
        MatchStatus rejectedStatus = template.execute(status ->
                matchRepository.findById(setup.rejectedSuggestionId()).orElseThrow().getStatus());
        assertThat(linkedStatus).isEqualTo(MatchStatus.PENDING);
        assertThat(otherStatus).isEqualTo(MatchStatus.PENDING);
        assertThat(rejectedStatus).isEqualTo(MatchStatus.REJECTED);

        List<Notification> claimantNotifications = notificationsFor(claimantId);
        List<Notification> managerNotifications = notificationsFor(setup.manager().getId());
        assertThat(claimantNotifications).hasSize((int) claimantNotificationsBefore);
        assertThat(claimantNotifications).extracting(Notification::getType)
                .doesNotContain(NotificationType.HANDOVER_COMPLETED);
        assertThat(managerNotifications).hasSize((int) managerNotificationsBefore);
        assertThat(managerNotifications).extracting(Notification::getType)
                .doesNotContain(NotificationType.CLAIM_CANCELLED);
        assertThat(notificationsFor(secondClaimant.getId())).isEmpty();
    }

    private List<Notification> notificationsFor(Long userId) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        List<Notification> result = template.execute(status -> notificationRepository.findByRecipientId(userId));
        return result == null ? List.of() : result;
    }

    // --- Yardımcılar ---

    private record Setup(Long claimId, Long foundReportId, Long linkedSuggestionId, Long otherPendingSuggestionId,
                         Long rejectedSuggestionId, User manager, Long rejectingManagerId) {
    }

    private Setup setUpScenario() {
        Institution institution = new Institution();
        institution.setName("Expiry Kurum " + UUID.randomUUID());
        institution.setCode("ex-" + UUID.randomUUID().toString().substring(0, 8));
        institution.setStatus(Institution.InstitutionStatus.ACTIVE);
        institution = institutionRepository.save(institution);
        institutionIds.add(institution.getId());

        User reporter = createUser("ex-reporter", User.GlobalRole.USER);
        User claimant = createUser("ex-claimant", User.GlobalRole.USER);
        User otherClaimant = createUser("ex-other", User.GlobalRole.USER);
        User manager = createUser("ex-manager", User.GlobalRole.USER);
        InstitutionMembership membership = new InstitutionMembership();
        membership.setUser(manager);
        membership.setInstitution(institution);
        membership.setRole(InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER);
        membershipRepository.save(membership);
        User rejectingManager = createUser("ex-rejecter", User.GlobalRole.USER);

        Category category = categoryRepository.findByNameIgnoreCase("Elektronik").orElseThrow();
        ItemReport found = saveReport(reporter, ReportType.FOUND, category, institution, BASE);
        ItemReport lost = saveReport(claimant, ReportType.LOST, category, institution, BASE.minusSeconds(3600));
        ItemReport lostOther = saveReport(otherClaimant, ReportType.LOST, category, institution, BASE.minusSeconds(3600));
        ItemReport lostRejected = saveReport(otherClaimant, ReportType.LOST, category, institution, BASE.minusSeconds(7200));

        MatchSuggestion linked = saveSuggestion(lost, found, MatchStatus.PENDING);
        MatchSuggestion otherPending = saveSuggestion(lostOther, found, MatchStatus.PENDING);
        MatchSuggestion rejected = saveSuggestion(lostRejected, found, MatchStatus.REJECTED);
        rejected.setDecidedBy(rejectingManager);
        rejected.setDecidedAt(Instant.now());
        rejected.setDecisionNote("yanlış eşleşme");
        rejected = matchRepository.saveAndFlush(rejected);

        // Talep oluşturma ve onay gerçek transaction'da commit edilir.
        final Long foundId = found.getId();
        final Long suggestionId = linked.getId();
        final User finalClaimant = claimant;
        final User finalManager = manager;
        MyClaimDetailResponse created = new TransactionTemplate(transactionManager).execute(status -> {
            authenticate(finalClaimant);
            try {
                return claimService.create(new ClaimCreateRequest(foundId, suggestionId, "Cüzdan benim",
                        "İç dikişi kırmızı", List.of()));
            } finally {
                SecurityContextHolder.clearContext();
            }
        });
        claimIds.add(created.id());
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            authenticate(finalManager);
            try {
                claimService.approve(created.id(), "uygun");
            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        return new Setup(created.id(), foundId, linked.getId(), otherPending.getId(), rejected.getId(),
                manager, rejectingManager.getId());
    }

    private void authenticate(User user) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                String.valueOf(user.getId()), null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }

    private User createUser(String prefix, User.GlobalRole role) {
        User user = new User();
        user.setEmail(prefix + "-" + UUID.randomUUID() + "@example.com");
        user.setFullName("Expiry " + prefix);
        user.setPasswordHash("$2a$10$integrationtesthashvalue000000000000000000000000000");
        user.setGlobalRole(role);
        user.setStatus(User.UserStatus.ACTIVE);
        User saved = userRepository.save(user);
        userIds.add(saved.getId());
        return saved;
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
        report.setTitle("Teslim expiry test ilanı");
        report.setDescription("Kütüphanede masada bulundu, siyah kılıflı ve ekranı çizik.");
        report.setLocation("Merkez Kütüphane ikinci kat");
        report = reportRepository.saveAndFlush(report);
        reportIds.add(report.getId());
        return report;
    }

    private MatchSuggestion saveSuggestion(ItemReport lost, ItemReport found, MatchStatus status) {
        MatchSuggestion suggestion = new MatchSuggestion();
        suggestion.setLostReport(lost);
        suggestion.setFoundReport(found);
        suggestion.setSimilarityScore(new BigDecimal("0.9000"));
        suggestion.setScoreBreakdown("CATEGORY=100.0/25");
        suggestion.setStatus(status);
        return matchRepository.saveAndFlush(suggestion);
    }
}
