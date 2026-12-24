package com.fynora.claim;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fynora.category.entity.Category;
import com.fynora.category.repository.CategoryRepository;
import com.fynora.claim.dto.AdminClaimDetailResponse;
import com.fynora.claim.dto.AdminClaimSummaryResponse;
import com.fynora.claim.dto.ClaimCreateRequest;
import com.fynora.claim.dto.ClaimEvidenceResponse;
import com.fynora.claim.dto.ClaimEvidenceTextRequest;
import com.fynora.claim.dto.MyClaimDetailResponse;
import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.claim.repository.OwnershipClaimRepository;
import com.fynora.claim.service.ClaimEvidenceService;
import com.fynora.claim.service.ClaimService;
import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.fynora.handover.entity.Handover;
import com.fynora.handover.entity.Handover.HandoverStatus;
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
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gerçek PostgreSQL üzerinde (transaction içinde, rollback ile) sahiplik talebi ve teslim yönetimi
 * uçtan uca testleri.
 */
@SpringBootTest
@Transactional
@TestPropertySource(properties = {
        "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789",
        "fynora.storage.base-path=target/test-storage"
})
class ClaimModuleIntegrationTest {

    private static final Instant BASE = Instant.parse("2026-12-01T10:00:00Z");
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x04, 0x01, 0x02,
            (byte) 0xFF, (byte) 0xDA, 0x00, 0x02, 0x11, (byte) 0xFF, (byte) 0xD9};

    @Autowired
    private ClaimService claimService;
    @Autowired
    private ClaimEvidenceService evidenceService;
    @Autowired
    private com.fynora.report.service.AdminStatsService statsService;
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

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void claimLifecycle_approvalAndHandover_endToEnd() {
        Institution institutionA = saveInstitution("A");
        Institution institutionB = saveInstitution("B");
        User reporter = saveUser("reporter");
        User claimant = saveUser("claimant");
        User otherClaimant = saveUser("claimant2");
        User stranger = saveUser("stranger");
        User managerA = saveUser("managerA");
        addMembership(managerA, institutionA, InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER);
        User managerB = saveUser("managerB");
        addMembership(managerB, institutionB, InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER);
        User superAdmin = saveUser("superadmin", User.GlobalRole.SUPER_ADMIN);

        ItemReport lost = saveReport(claimant, ReportType.LOST, ReportStatus.PUBLISHED, BASE, institutionA.getId());
        ItemReport found = saveReport(reporter, ReportType.FOUND, ReportStatus.PUBLISHED,
                BASE.plus(Duration.ofHours(1)), institutionA.getId());
        orchestrationService.onReportPublished(lost.getId());
        MatchSuggestion suggestion = matchRepository.findByLostReportIdAndFoundReportId(lost.getId(), found.getId())
                .orElseThrow();
        assertThat(suggestion.getStatus()).isEqualTo(MatchStatus.PENDING);

        // Talep oluşturma kuralları
        authenticate(claimant);
        assertThatThrownBy(() -> claimService.create(new ClaimCreateRequest(lost.getId(), null,
                "açıklama", "doğrulama", List.of())))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);

        MyClaimDetailResponse created = claimService.create(new ClaimCreateRequest(
                found.getId(), suggestion.getId(), "Cüzdan bana ait",
                "İç dikişi kırmızı, kart bölmesi yırtık",
                List.of(new ClaimEvidenceTextRequest("Satın alma fişi"))));
        assertThat(created.status()).isEqualTo(ClaimStatus.PENDING);
        assertThat(created.institutionId()).isEqualTo(institutionA.getId());
        assertThat(created.matchSuggestionId()).isEqualTo(suggestion.getId());
        assertThat(created.verificationDetails()).contains("kırmızı");
        assertThat(created.evidences()).hasSize(1);
        assertThat(created.handover()).isNull();

        // Aynı kullanıcı ikinci aktif talep açamaz
        assertThatThrownBy(() -> claimService.create(new ClaimCreateRequest(
                found.getId(), null, "tekrar", "tekrar", List.of())))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);

        // İlanın sahibi kendi ilanına talep oluşturamaz
        authenticate(reporter);
        assertThatThrownBy(() -> claimService.create(new ClaimCreateRequest(
                found.getId(), null, "benim", "benim", List.of())))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);

        // Başka kullanıcı da aktif talep açabilir
        authenticate(otherClaimant);
        MyClaimDetailResponse secondClaim = claimService.create(new ClaimCreateRequest(
                found.getId(), null, "Ben de sahibiyim", "Mavi fermuar", List.of()));
        assertThat(secondClaim.status()).isEqualTo(ClaimStatus.PENDING);

        // Sahip olmayan kullanıcı başkasının talebini göremez / iptal edemez
        authenticate(stranger);
        assertThatThrownBy(() -> claimService.getMyClaim(created.id()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
        assertThatThrownBy(() -> claimService.cancel(created.id()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);

        // Dosya kanıtı: yalnızca sahip yükler; sahip ve yetkili yönetici indirir
        authenticate(claimant);
        MockMultipartFile file = new MockMultipartFile("file", "fatura.jpg", "image/jpeg", JPEG);
        ClaimEvidenceResponse fileEvidence = evidenceService.addFileEvidence(created.id(), file, "Satış faturası");
        assertThat(fileEvidence.file()).isTrue();
        assertThat(evidenceService.loadEvidence(created.id(), fileEvidence.id()).bytes()).isEqualTo(JPEG);

        authenticate(stranger);
        assertThatThrownBy(() -> evidenceService.loadEvidence(created.id(), fileEvidence.id()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);

        authenticate(managerA);
        assertThat(evidenceService.loadEvidence(created.id(), fileEvidence.id()).bytes()).isEqualTo(JPEG);

        // Kurum B müdürü bu talebi göremez / yönetemez; listesinde yer almaz
        authenticate(managerB);
        assertThatThrownBy(() -> claimService.getAdminDetail(created.id()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
        assertThatThrownBy(() -> claimService.approve(created.id(), null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
        Page<AdminClaimSummaryResponse> managerBList =
                claimService.listForAdmin(null, null, null, PageRequest.of(0, 50));
        assertThat(managerBList.getContent()).extracting(AdminClaimSummaryResponse::id)
                .doesNotContain(created.id(), secondClaim.id());
        assertThatThrownBy(() -> claimService.listForAdmin(null, institutionA.getId(), null, PageRequest.of(0, 20)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);

        // Kurum A müdürü detayı görür, özel doğrulama bilgileri yalnızca yetkililere döner
        authenticate(managerA);
        AdminClaimDetailResponse adminView = claimService.getAdminDetail(created.id());
        assertThat(adminView.verificationDetails()).contains("kırmızı");
        assertThat(adminView.claimantFullName()).isEqualTo(claimant.getFullName());
        assertThat(claimService.listForAdmin(ClaimStatus.PENDING, null, found.getId(), PageRequest.of(0, 20))
                .getContent()).extracting(AdminClaimSummaryResponse::id)
                .contains(created.id(), secondClaim.id());

        // Onay: ilk talep APPROVED, diğer bekleyen talep otomatik REJECTED
        AdminClaimDetailResponse approved = claimService.approve(created.id(), "Kanıtlar yeterli");
        assertThat(approved.status()).isEqualTo(ClaimStatus.APPROVED);
        assertThat(approved.decisionNote()).isEqualTo("Kanıtlar yeterli");
        assertThat(claimRepository.findById(secondClaim.id()).orElseThrow().getStatus())
                .isEqualTo(ClaimStatus.REJECTED);

        // İkinci talep artık onaylanamaz
        assertThatThrownBy(() -> claimService.approve(secondClaim.id(), null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);

        // Eşleşme, teslim tamamlanmadan kendiliğinden ACCEPTED olmaz
        assertThat(matchRepository.findById(suggestion.getId()).orElseThrow().getStatus())
                .isEqualTo(MatchStatus.PENDING);

        // Teslim: kurum B müdürü yapamaz; kurum A müdürü tamamlar
        authenticate(managerB);
        assertThatThrownBy(() -> handoverService.completeHandover(created.id(), null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);

        authenticate(managerA);
        AdminClaimDetailResponse completed = handoverService.completeHandover(created.id(), "Tutanak imzalandı");
        assertThat(completed.status()).isEqualTo(ClaimStatus.COMPLETED);
        assertThat(completed.reportStatus()).isEqualTo(ReportStatus.CLOSED);
        assertThat(completed.handover()).isNotNull();
        assertThat(completed.handover().status()).isEqualTo(HandoverStatus.COMPLETED);
        assertThat(completed.handover().handedOverAt()).isNotNull();
        assertThat(completed.handover().confirmationCode()).isNotBlank();
        assertThat(completed.handover().performedBy()).isEqualTo(managerA.getId());
        assertThat(completed.handover().receivedBy()).isEqualTo(claimant.getId());

        Handover handover = handoverRepository.findByClaimId(created.id()).orElseThrow();
        assertThat(handover.getStatus()).isEqualTo(HandoverStatus.COMPLETED);

        // İlgili eşleşme ACCEPTED
        MatchSuggestion accepted = matchRepository.findById(suggestion.getId()).orElseThrow();
        assertThat(reportRepository.findById(lost.getId()).orElseThrow().getStatus()).isEqualTo(ReportStatus.CLOSED);
        assertThat(accepted.getStatus()).isEqualTo(MatchStatus.ACCEPTED);
        assertThat(accepted.getVersion()).isPositive();

        // Çift teslim ve completed talep üzerinde tekrar işlem engellenir
        assertThatThrownBy(() -> handoverService.completeHandover(created.id(), null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);

        // Sahip kendi talep durumunu görür; onay kodu sahibe gösterilmez
        authenticate(claimant);
        MyClaimDetailResponse ownerView = claimService.getMyClaim(created.id());
        assertThat(ownerView.status()).isEqualTo(ClaimStatus.COMPLETED);
        assertThat(ownerView.reportStatus()).isEqualTo(ReportStatus.CLOSED);
        assertThat(ownerView.handover()).isNotNull();
        assertThat(ownerView.handover().status()).isEqualTo(HandoverStatus.COMPLETED);
        assertThat(ownerView.handover().handedOverAt()).isNotNull();
        assertThat(claimService.listMy(PageRequest.of(0, 20)).getContent())
                .extracting("id").contains(created.id());
        assertThatThrownBy(() -> claimService.cancel(created.id()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);

        // SUPER_ADMIN tüm kurumları görebilir
        authenticate(superAdmin);
        assertThat(claimService.getAdminDetail(created.id()).status()).isEqualTo(ClaimStatus.COMPLETED);
    }

    @Test
    void handoverBeforeApproval_isRejected_andRejectedClaimCannotBeHandedOver() {
        Institution institutionA = saveInstitution("A");
        User reporter = saveUser("reporter");
        User claimant = saveUser("claimant");
        User managerA = saveUser("managerA");
        addMembership(managerA, institutionA, InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER);
        ItemReport found = saveReport(reporter, ReportType.FOUND, ReportStatus.PUBLISHED, BASE,
                institutionA.getId());

        authenticate(claimant);
        MyClaimDetailResponse claim = claimService.create(new ClaimCreateRequest(
                found.getId(), null, "benim", "özel", List.of()));

        authenticate(managerA);
        assertThatThrownBy(() -> handoverService.completeHandover(claim.id(), null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);

        claimService.reject(claim.id(), "Kanıt yetersiz");
        assertThatThrownBy(() -> handoverService.completeHandover(claim.id(), null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
        assertThat(reportRepository.findById(found.getId()).orElseThrow().getStatus())
                .isEqualTo(ReportStatus.PUBLISHED);
    }

    @Test
    void claimForReportWithoutInstitution_isManagedOnlyBySuperAdmin() {
        User reporter = saveUser("reporter");
        User claimant = saveUser("claimant");
        User managerA = saveUser("managerA");
        Institution institutionA = saveInstitution("A");
        addMembership(managerA, institutionA, InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER);
        User superAdmin = saveUser("superadmin", User.GlobalRole.SUPER_ADMIN);
        ItemReport found = saveReport(reporter, ReportType.FOUND, ReportStatus.PUBLISHED, BASE, null);

        authenticate(claimant);
        MyClaimDetailResponse claim = claimService.create(new ClaimCreateRequest(
                found.getId(), null, "benim", "özel", List.of()));
        assertThat(claim.institutionId()).isNull();

        authenticate(managerA);
        assertThatThrownBy(() -> claimService.getAdminDetail(claim.id()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
        assertThat(claimService.listForAdmin(null, null, null, PageRequest.of(0, 50)).getContent())
                .extracting(AdminClaimSummaryResponse::id).doesNotContain(claim.id());

        authenticate(superAdmin);
        assertThat(claimService.getAdminDetail(claim.id()).id()).isEqualTo(claim.id());
    }

    @Test
    void stats_coverOnlyManagedInstitutions_andPickupAddressIsShownAfterApproval() {
        Institution institutionA = saveInstitution("A");
        institutionA.setAddress("Güvenlik ofisi, 09:00-17:00");
        Institution institutionB = saveInstitution("B");
        User reporter = saveUser("reporter");
        User claimant = saveUser("claimant");
        User managerA = saveUser("managerA");
        addMembership(managerA, institutionA, InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER);
        ItemReport handedOver = saveReport(reporter, ReportType.FOUND, ReportStatus.PUBLISHED, BASE, institutionA.getId());
        ItemReport waiting = saveReport(reporter, ReportType.FOUND, ReportStatus.PUBLISHED, BASE, institutionA.getId());
        saveReport(reporter, ReportType.LOST, ReportStatus.PUBLISHED, BASE, institutionA.getId());
        saveReport(reporter, ReportType.FOUND, ReportStatus.PUBLISHED, BASE, institutionB.getId());
        saveReport(reporter, ReportType.FOUND, ReportStatus.PUBLISHED, BASE, null);

        authenticate(claimant);
        MyClaimDetailResponse claim = claimService.create(new ClaimCreateRequest(
                handedOver.getId(), null, "benim", "özel", List.of()));
        assertThat(claim.pickupAddress()).isNull();
        authenticate(managerA);
        assertThat(statsService.stats().pendingClaims()).isEqualTo(1);
        claimService.approve(claim.id(), null);
        assertThat(statsService.stats().awaitingHandover()).isEqualTo(1);
        authenticate(claimant);
        assertThat(claimService.getMyClaim(claim.id()).pickupAddress()).isEqualTo("Güvenlik ofisi, 09:00-17:00");
        authenticate(managerA);
        handoverService.completeHandover(claim.id(), null);

        com.fynora.report.dto.AdminStatsResponse stats = statsService.stats();
        assertThat(stats.publishedFound()).isEqualTo(1);
        assertThat(stats.publishedLost()).isEqualTo(1);
        assertThat(stats.returnedItems()).isEqualTo(1);
        assertThat(stats.returnRatePercent()).isEqualTo(50);
        assertThat(stats.topLostCategories()).singleElement()
                .satisfies(category -> assertThat(category.count()).isEqualTo(1));
        assertThat(stats.longestWaiting()).singleElement()
                .satisfies(item -> assertThat(item.reportId()).isEqualTo(waiting.getId()));

        authenticate(saveUser("superadmin", User.GlobalRole.SUPER_ADMIN));
        assertThat(statsService.stats().publishedFound()).isGreaterThanOrEqualTo(3);
        authenticate(claimant);
        assertThatThrownBy(() -> statsService.stats())
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    // --- Yardımcılar ---

    private void authenticate(User user) {
        String role = user.getGlobalRole().name();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                String.valueOf(user.getId()), null, List.of(new SimpleGrantedAuthority("ROLE_" + role))));
    }

    private User saveUser(String prefix) {
        return saveUser(prefix, User.GlobalRole.USER);
    }

    private User saveUser(String prefix, User.GlobalRole role) {
        User user = new User();
        user.setEmail(prefix + "-" + UUID.randomUUID() + "@example.com");
        user.setFullName("Test " + prefix);
        user.setPasswordHash("$2a$10$integrationtesthashvalue000000000000000000000000000");
        user.setGlobalRole(role);
        user.setStatus(User.UserStatus.ACTIVE);
        return userRepository.save(user);
    }

    private ItemReport saveReport(User reporter, ReportType type, ReportStatus status, Instant incidentAt,
                                  Long institutionId) {
        Category category = categoryRepository.findByNameIgnoreCase("Elektronik").orElseThrow();
        ItemReport report = new ItemReport();
        report.setReporter(reporter);
        report.setCategory(category);
        report.setType(type);
        report.setStatus(status);
        report.setIncidentAt(incidentAt);
        if (status == ReportStatus.PUBLISHED) {
            report.setPublishedAt(Instant.now());
        }
        report.setTitle("Sahiplik testi ilanı");
        report.setDescription("Kütüphanede masada unutuldu, siyah kılıfı var ve ekranı çizik.");
        report.setLocation("Merkez Kütüphane ikinci kat");
        report.setBrand("Apple");
        report.setColor("Siyah");
        report.setModel("iPhone 15");
        report.setDistinguishingFeatures("ekran koruyucu kenarında çizik");
        if (institutionId != null) {
            report.setInstitution(institutionRepository.findById(institutionId).orElseThrow());
        }
        return reportRepository.saveAndFlush(report);
    }

    private Institution saveInstitution(String suffix) {
        Institution institution = new Institution();
        institution.setName("Kurum " + suffix + " " + UUID.randomUUID());
        institution.setCode("k-" + suffix.toLowerCase() + "-" + UUID.randomUUID().toString().substring(0, 8));
        institution.setStatus(Institution.InstitutionStatus.ACTIVE);
        return institutionRepository.save(institution);
    }

    private void addMembership(User user, Institution institution, InstitutionMembership.InstitutionRole role) {
        InstitutionMembership membership = new InstitutionMembership();
        membership.setUser(user);
        membership.setInstitution(institution);
        membership.setRole(role);
        membershipRepository.save(membership);
    }
}
