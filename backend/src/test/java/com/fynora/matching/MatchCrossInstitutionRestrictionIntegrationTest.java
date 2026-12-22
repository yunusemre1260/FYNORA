package com.fynora.matching;

import static org.assertj.core.api.Assertions.assertThat;

import com.fynora.category.entity.Category;
import com.fynora.category.repository.CategoryRepository;
import com.fynora.institution.entity.Institution;
import com.fynora.institution.repository.InstitutionRepository;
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
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code fynora.matching.cross-institution-allowed=false} davranışının gerçek PostgreSQL üzerinde doğrulanması.
 * Ürün kararı gereği kurumu boş (genel) ilanlar kurum kısıtından bağımsız değerlendirilmeye devam eder.
 */
@SpringBootTest
@Transactional
@TestPropertySource(properties = {
        "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789",
        "fynora.storage.base-path=target/test-storage",
        "fynora.matching.cross-institution-allowed=false"
})
class MatchCrossInstitutionRestrictionIntegrationTest {

    private static final Instant BASE = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private MatchOrchestrationService orchestrationService;
    @Autowired
    private MatchSuggestionRepository matchRepository;
    @Autowired
    private ItemReportRepository reportRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private InstitutionRepository institutionRepository;
    @Autowired
    private UserRepository userRepository;

    @Test
    void sameInstitutionReports_match() {
        Institution institutionA = saveInstitution("A");
        ItemReport lost = saveReport(saveUser("lost"), ReportType.LOST, institutionA.getId());
        ItemReport found = saveReport(saveUser("found"), ReportType.FOUND, institutionA.getId());

        orchestrationService.onReportPublished(lost.getId());

        assertThat(matchRepository.findByLostReportIdAndFoundReportId(lost.getId(), found.getId())).isPresent();
    }

    @Test
    void differentInstitutionReports_doNotMatch() {
        Institution institutionA = saveInstitution("A");
        Institution institutionB = saveInstitution("B");
        ItemReport lost = saveReport(saveUser("lost"), ReportType.LOST, institutionA.getId());
        ItemReport found = saveReport(saveUser("found"), ReportType.FOUND, institutionB.getId());

        orchestrationService.onReportPublished(lost.getId());
        orchestrationService.onReportPublished(found.getId());

        assertThat(matchRepository.findByLostReportIdAndFoundReportId(lost.getId(), found.getId())).isEmpty();
        assertThat(matchRepository.findByLostReportId(lost.getId())).isEmpty();
    }

    @Test
    void reportWithoutInstitution_matchesInstitutionReport_consistentWithProductDecision() {
        // Ürün kararı: kurumu boş (genel) ilan her zaman değerlendirilir; kurum filtresi null değerlerde hata üretmez.
        Institution institutionA = saveInstitution("A");
        ItemReport lostWithInstitution = saveReport(saveUser("lostA"), ReportType.LOST, institutionA.getId());
        ItemReport generalFound = saveReport(saveUser("foundGeneral"), ReportType.FOUND, null);

        orchestrationService.onReportPublished(lostWithInstitution.getId());

        assertThat(matchRepository.findByLostReportIdAndFoundReportId(lostWithInstitution.getId(),
                generalFound.getId())).isPresent();
    }

    @Test
    void reportWithoutInstitution_asLost_matchesInstitutionReport_withoutError() {
        Institution institutionB = saveInstitution("B");
        ItemReport generalLost = saveReport(saveUser("lostGeneral"), ReportType.LOST, null);
        ItemReport foundWithInstitution = saveReport(saveUser("foundB"), ReportType.FOUND, institutionB.getId());

        orchestrationService.onReportPublished(generalLost.getId());

        assertThat(matchRepository.findByLostReportIdAndFoundReportId(generalLost.getId(),
                foundWithInstitution.getId())).isPresent();
    }

    private ItemReport saveReport(User reporter, ReportType type, Long institutionId) {
        Category category = categoryRepository.findByNameIgnoreCase("Elektronik").orElseThrow();
        ItemReport report = new ItemReport();
        report.setReporter(reporter);
        report.setCategory(category);
        report.setType(type);
        report.setStatus(ReportStatus.PUBLISHED);
        report.setIncidentAt(type == ReportType.LOST ? BASE : BASE.plus(Duration.ofHours(1)));
        report.setPublishedAt(Instant.now());
        report.setTitle("Kurum kapsamı test ilanı");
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

    private User saveUser(String prefix) {
        User user = new User();
        user.setEmail(prefix + "-" + UUID.randomUUID() + "@example.com");
        user.setFullName("CrossInst " + prefix);
        user.setPasswordHash("$2a$10$integrationtesthashvalue000000000000000000000000000");
        user.setGlobalRole(User.GlobalRole.USER);
        user.setStatus(User.UserStatus.ACTIVE);
        return userRepository.save(user);
    }

    private Institution saveInstitution(String suffix) {
        Institution institution = new Institution();
        institution.setName("Kurum " + suffix + " " + UUID.randomUUID());
        institution.setCode("k-" + suffix.toLowerCase() + "-" + UUID.randomUUID().toString().substring(0, 8));
        institution.setStatus(Institution.InstitutionStatus.ACTIVE);
        return institutionRepository.save(institution);
    }
}
