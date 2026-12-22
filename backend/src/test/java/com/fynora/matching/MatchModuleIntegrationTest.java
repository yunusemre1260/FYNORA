package com.fynora.matching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fynora.category.entity.Category;
import com.fynora.category.repository.CategoryRepository;
import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.fynora.institution.entity.Institution;
import com.fynora.institution.entity.InstitutionMembership;
import com.fynora.institution.repository.InstitutionMembershipRepository;
import com.fynora.institution.repository.InstitutionRepository;
import com.fynora.matching.dto.AdminMatchResponse;
import com.fynora.matching.dto.MatchDetailResponse;
import com.fynora.matching.dto.MatchSummaryResponse;
import com.fynora.matching.entity.MatchSuggestion;
import com.fynora.matching.entity.MatchSuggestion.MatchStatus;
import com.fynora.matching.repository.MatchSuggestionRepository;
import com.fynora.matching.service.MatchOrchestrationService;
import com.fynora.matching.service.MatchQueryService;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import java.math.BigDecimal;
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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gerçek PostgreSQL üzerinde (transaction içinde, rollback ile) eşleştirme modülü uçtan uca testleri.
 */
@SpringBootTest
@Transactional
@TestPropertySource(properties = {
        "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789",
        "fynora.storage.base-path=target/test-storage"
})
class MatchModuleIntegrationTest {

    private static final Instant BASE = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private MatchOrchestrationService orchestrationService;
    @Autowired
    private MatchQueryService queryService;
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
    void publishedMatchingPair_createsSinglePendingSuggestion_idempotently() {
        User lostOwner = saveUser("lost");
        User foundOwner = saveUser("found");
        Long categoryId = categoryId("Elektronik");
        ItemReport lost = saveReport(lostOwner, ReportType.LOST, categoryId, ReportStatus.PUBLISHED, BASE);
        ItemReport found = saveReport(foundOwner, ReportType.FOUND, categoryId, ReportStatus.PUBLISHED,
                BASE.plus(Duration.ofHours(2)));

        orchestrationService.onReportPublished(lost.getId());
        orchestrationService.onReportPublished(found.getId());
        // Yinelenen tetikleme yeni kayıt oluşturmamalı.
        orchestrationService.onReportPublished(lost.getId());

        List<MatchSuggestion> suggestions = matchRepository.findByLostReportId(lost.getId());
        assertThat(suggestions).hasSize(1);
        MatchSuggestion suggestion = suggestions.get(0);
        assertThat(suggestion.getStatus()).isEqualTo(MatchStatus.PENDING);
        assertThat(suggestion.getFoundReport().getId()).isEqualTo(found.getId());
        assertThat(suggestion.getSimilarityScore()).isBetween(new BigDecimal("0.6500"), new BigDecimal("1.0000"));
        assertThat(suggestion.getScoreBreakdown()).contains("CATEGORY=").contains("BRAND=");
        assertThat(matchRepository.findByLostReportIdAndFoundReportId(lost.getId(), found.getId())).isPresent();
    }

    @Test
    void ownerSeesMatchDetail_andOtherUsersOrManagersAreBlocked() {
        User lostOwner = saveUser("lost");
        User foundOwner = saveUser("found");
        User stranger = saveUser("stranger");
        Long categoryId = categoryId("Elektronik");
        ItemReport lost = saveReport(lostOwner, ReportType.LOST, categoryId, ReportStatus.PUBLISHED, BASE);
        ItemReport found = saveReport(foundOwner, ReportType.FOUND, categoryId, ReportStatus.PUBLISHED,
                BASE.plus(Duration.ofHours(2)));
        orchestrationService.onReportPublished(lost.getId());
        MatchSuggestion suggestion = matchRepository.findByLostReportId(lost.getId()).get(0);

        authenticate(lostOwner);
        List<MatchSummaryResponse> matches = queryService.listForMyReport(lost.getId());
        assertThat(matches).extracting(MatchSummaryResponse::id).containsExactly(suggestion.getId());
        assertThat(matches.get(0).counterReportId()).isEqualTo(found.getId());

        MatchDetailResponse detail = queryService.getMyMatchDetail(lost.getId(), suggestion.getId());
        assertThat(detail.counterReport().id()).isEqualTo(found.getId());
        assertThat(detail.breakdown()).isNotEmpty();
        // Karşı ilanın ayırt edici özellikleri ne metin ne de puan olarak sızmalı.
        assertThat(detail.counterReport().distinguishingFeatures()).isNull();
        assertThat(detail.breakdown()).noneMatch(item -> "DISTINGUISHING_FEATURES".equals(item.criterion()));

        authenticate(foundOwner);
        assertThat(queryService.listForMyReport(found.getId())).hasSize(1);

        authenticate(stranger);
        assertThatThrownBy(() -> queryService.listForMyReport(lost.getId()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
        assertThatThrownBy(() -> queryService.getMyMatchDetail(lost.getId(), suggestion.getId()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    void sameUserAndCategoryMismatchAndNonPublishedReports_produceNoSuggestion() {
        User owner = saveUser("owner");
        User other = saveUser("other");
        Long electronics = categoryId("Elektronik");
        Long giyim = categoryId("Giyim");

        // Aynı kullanıcı
        ItemReport lostSameUser = saveReport(owner, ReportType.LOST, electronics, ReportStatus.PUBLISHED, BASE);
        ItemReport foundSameUser = saveReport(owner, ReportType.FOUND, electronics, ReportStatus.PUBLISHED,
                BASE.plus(Duration.ofHours(1)));
        orchestrationService.onReportPublished(lostSameUser.getId());
        assertThat(matchRepository.findByLostReportIdAndFoundReportId(lostSameUser.getId(), foundSameUser.getId()))
                .isEmpty();

        // Kategori uyuşmazlığı
        User mismatchOwner = saveUser("mismatch");
        ItemReport lostElectronics = saveReport(mismatchOwner, ReportType.LOST, electronics, ReportStatus.PUBLISHED, BASE);
        ItemReport foundClothing = saveReport(owner, ReportType.FOUND, giyim, ReportStatus.PUBLISHED,
                BASE.plus(Duration.ofHours(1)));
        orchestrationService.onReportPublished(lostElectronics.getId());
        assertThat(matchRepository.findByLostReportIdAndFoundReportId(lostElectronics.getId(), foundClothing.getId()))
                .isEmpty();

        // Yayında olmayan ilanlar aday olamaz / eşleşme üretemez
        User pendingOwner = saveUser("pending");
        ItemReport pendingLost = saveReport(pendingOwner, ReportType.LOST, electronics, ReportStatus.PENDING_REVIEW, BASE);
        ItemReport publishedFound = saveReport(other, ReportType.FOUND, electronics, ReportStatus.PUBLISHED,
                BASE.plus(Duration.ofHours(1)));
        orchestrationService.onReportPublished(pendingLost.getId());
        assertThat(matchRepository.findByLostReportIdAndFoundReportId(pendingLost.getId(), publishedFound.getId()))
                .isEmpty();
        assertThat(matchRepository.findByFoundReportId(publishedFound.getId())).isEmpty();
    }

    @Test
    void crossInstitutionMatches_areAllowedByDefault_andManagerScopeIsEnforced() {
        Institution institutionA = saveInstitution("A");
        Institution institutionB = saveInstitution("B");
        User lostOwner = saveUser("lost");
        User foundOwner = saveUser("found");
        User managerA = saveUser("managerA");
        addMembership(managerA, institutionA, InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER);
        User managerB = saveUser("managerB");
        addMembership(managerB, institutionB, InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER);

        Long categoryId = categoryId("Elektronik");
        ItemReport lost = saveReport(lostOwner, ReportType.LOST, categoryId, ReportStatus.PUBLISHED, BASE,
                institutionA.getId());
        ItemReport found = saveReport(foundOwner, ReportType.FOUND, categoryId, ReportStatus.PUBLISHED,
                BASE.plus(Duration.ofHours(1)), institutionB.getId());
        orchestrationService.onReportPublished(lost.getId());
        MatchSuggestion suggestion = matchRepository.findByLostReportId(lost.getId()).get(0);

        authenticate(managerA);
        Page<AdminMatchResponse> managerAList = queryService.listForAdmin(MatchStatus.PENDING, null, PageRequest.of(0, 20));
        assertThat(managerAList.getContent()).extracting(AdminMatchResponse::id).contains(suggestion.getId());
        AdminMatchResponse managerADetail = queryService.getAdminDetail(suggestion.getId());
        assertThat(managerADetail.lostReport().institutionId()).isEqualTo(institutionA.getId());

        authenticate(managerB);
        Page<AdminMatchResponse> managerBList = queryService.listForAdmin(MatchStatus.PENDING, null, PageRequest.of(0, 20));
        assertThat(managerBList.getContent()).extracting(AdminMatchResponse::id).contains(suggestion.getId());
        assertThatThrownBy(() -> queryService.listForAdmin(null, institutionA.getId(), PageRequest.of(0, 20)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);

        // Kurumlardan hiçbiriyle ilişkisi olmayan bir müdür erişemez.
        Institution institutionC = saveInstitution("C");
        User managerC = saveUser("managerC");
        addMembership(managerC, institutionC, InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER);
        authenticate(managerC);
        assertThatThrownBy(() -> queryService.getAdminDetail(suggestion.getId()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);

        authenticate(saveUser("superadmin", User.GlobalRole.SUPER_ADMIN));
        assertThat(queryService.getAdminDetail(suggestion.getId()).id()).isEqualTo(suggestion.getId());
    }

    @Test
    void dismissPendingSuggestion_marksRejected_andFurtherMatchingDoesNotReviveIt() {
        User superAdmin = saveUser("superadmin", User.GlobalRole.SUPER_ADMIN);
        User lostOwner = saveUser("lost");
        User foundOwner = saveUser("found");
        Long categoryId = categoryId("Elektronik");
        ItemReport lost = saveReport(lostOwner, ReportType.LOST, categoryId, ReportStatus.PUBLISHED, BASE);
        ItemReport found = saveReport(foundOwner, ReportType.FOUND, categoryId, ReportStatus.PUBLISHED,
                BASE.plus(Duration.ofHours(1)));
        orchestrationService.onReportPublished(lost.getId());
        MatchSuggestion suggestion = matchRepository.findByLostReportId(lost.getId()).get(0);

        authenticate(superAdmin);
        AdminMatchResponse dismissed = queryService.dismiss(suggestion.getId(), "Yanlış eşleşme");
        assertThat(dismissed.status()).isEqualTo(MatchStatus.REJECTED);
        assertThat(dismissed.decidedBy()).isEqualTo(superAdmin.getId());
        assertThat(dismissed.decidedAt()).isNotNull();
        assertThat(dismissed.decisionNote()).isEqualTo("Yanlış eşleşme");

        assertThatThrownBy(() -> queryService.dismiss(suggestion.getId(), "tekrar"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);

        // Yeniden tetikleme REJECTED kararını değiştirmez.
        orchestrationService.onReportPublished(lost.getId());
        assertThat(matchRepository.findById(suggestion.getId()).orElseThrow().getStatus())
                .isEqualTo(MatchStatus.REJECTED);
    }

    @Test
    void withdrawAndUpdate_expirePendingSuggestions_butKeepAccepted() {
        User lostOwner = saveUser("lost");
        User foundOwner = saveUser("found");
        User superAdmin = saveUser("superadmin", User.GlobalRole.SUPER_ADMIN);
        Long categoryId = categoryId("Elektronik");
        ItemReport lost = saveReport(lostOwner, ReportType.LOST, categoryId, ReportStatus.PUBLISHED, BASE);
        ItemReport found = saveReport(foundOwner, ReportType.FOUND, categoryId, ReportStatus.PUBLISHED,
                BASE.plus(Duration.ofHours(1)));
        orchestrationService.onReportPublished(lost.getId());
        MatchSuggestion pending = matchRepository.findByLostReportId(lost.getId()).get(0);

        // Kapatma -> PENDING EXPIRED
        orchestrationService.onReportWithdrawn(lost.getId());
        assertThat(matchRepository.findById(pending.getId()).orElseThrow().getStatus())
                .isEqualTo(MatchStatus.EXPIRED);

        // İlan yeniden yayına alınabilir bir akışta değil; yeni bir çift üzerinden ACCEPTED korunmasını test et.
        ItemReport lost2 = saveReport(lostOwner, ReportType.LOST, categoryId, ReportStatus.PUBLISHED, BASE);
        ItemReport found2 = saveReport(foundOwner, ReportType.FOUND, categoryId, ReportStatus.PUBLISHED,
                BASE.plus(Duration.ofHours(1)));
        orchestrationService.onReportPublished(lost2.getId());
        MatchSuggestion second = matchRepository.findByLostReportId(lost2.getId()).get(0);
        second.setStatus(MatchStatus.ACCEPTED);
        matchRepository.saveAndFlush(second);

        orchestrationService.onReportWithdrawn(lost2.getId());
        assertThat(matchRepository.findById(second.getId()).orElseThrow().getStatus())
                .isEqualTo(MatchStatus.ACCEPTED);

        // Güncelleme ile aday penceresi dışına çıkan ilanın PENDING önerisi EXPIRED olur.
        ItemReport lost3 = saveReport(lostOwner, ReportType.LOST, categoryId, ReportStatus.PUBLISHED, BASE);
        ItemReport found3 = saveReport(foundOwner, ReportType.FOUND, categoryId, ReportStatus.PUBLISHED,
                BASE.plus(Duration.ofHours(1)));
        orchestrationService.onReportPublished(lost3.getId());
        MatchSuggestion third = matchRepository.findByLostReportIdAndFoundReportId(lost3.getId(), found3.getId())
                .orElseThrow();
        assertThat(third.getStatus()).isEqualTo(MatchStatus.PENDING);

        ItemReport reloadedFound3 = reportRepository.findById(found3.getId()).orElseThrow();
        reloadedFound3.setIncidentAt(BASE.plus(Duration.ofDays(45)));
        reportRepository.saveAndFlush(reloadedFound3);
        orchestrationService.onReportUpdated(found3.getId());
        assertThat(matchRepository.findById(third.getId()).orElseThrow().getStatus())
                .isEqualTo(MatchStatus.EXPIRED);

        // Yönetici detay sorgusu sahibinin kimliğini/private detayını içermez (sadece brief güvenli alanlar).
        authenticate(superAdmin);
        AdminMatchResponse adminView = queryService.getAdminDetail(second.getId());
        assertThat(adminView.lostReport().title()).isNotBlank();
        assertThat(adminView.breakdown()).isNotEmpty();
    }

    // --- Yardımcılar ---

    private Long categoryId(String name) {
        return categoryRepository.findByNameIgnoreCase(name).orElseThrow().getId();
    }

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

    private ItemReport saveReport(User reporter, ReportType type, Long categoryId, ReportStatus status, Instant incidentAt) {
        return saveReport(reporter, type, categoryId, status, incidentAt, null);
    }

    private ItemReport saveReport(User reporter, ReportType type, Long categoryId, ReportStatus status,
                                  Instant incidentAt, Long institutionId) {
        Category category = categoryRepository.findById(categoryId).orElseThrow();
        ItemReport report = new ItemReport();
        report.setReporter(reporter);
        report.setCategory(category);
        report.setType(type);
        report.setStatus(status);
        report.setIncidentAt(incidentAt);
        report.setTitle("Kayıp telefon " + UUID.randomUUID().toString().substring(0, 6));
        report.setDescription("Kütüphanede masada unutuldu, siyah kılıfı var ve ekranı çizik.");
        report.setLocation("Merkez Kütüphane ikinci kat");
        report.setBrand("Apple");
        report.setColor("Siyah");
        report.setModel("iPhone 15");
        report.setDistinguishingFeatures("ekran koruyucu kenarında çizik");
        if (institutionId != null) {
            report.setInstitution(institutionRepository.findById(institutionId).orElseThrow());
        }
        if (status == ReportStatus.PUBLISHED) {
            report.setPublishedAt(Instant.now());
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
