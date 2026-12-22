package com.fynora.matching;

import static org.assertj.core.api.Assertions.assertThat;

import com.fynora.category.entity.Category;
import com.fynora.category.repository.CategoryRepository;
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
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@code candidate-limit} nedeniyle aday sorgusunun kesildiği durumda bile mevcut geçerli PENDING
 * eşleşmenin korunduğunu gerçek PostgreSQL üzerinde doğrular (B2).
 */
@SpringBootTest
@Transactional
@TestPropertySource(properties = {
        "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789",
        "fynora.storage.base-path=target/test-storage",
        "fynora.matching.candidate-limit=1"
})
class MatchCandidateLimitIntegrationTest {

    // Bilinçli olarak eski bir tarih: aday limiti 1 olduğu için, yerel veritabanındaki güncel demo ilanları
    // 30 günlük tarih penceresine girerse tek aday hakkını alıp testi yanıltır.
    private static final Instant BASE = Instant.parse("2020-01-15T10:00:00Z");

    @Autowired
    private MatchOrchestrationService orchestrationService;
    @Autowired
    private MatchSuggestionRepository matchRepository;
    @Autowired
    private ItemReportRepository reportRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private UserRepository userRepository;

    @Test
    void existingValidPendingSuggestion_outsideCandidateLimit_isKeptPending() {
        User lostOwner = saveUser("lost");
        User foundOwner = saveUser("found");
        Category category = categoryRepository.findByNameIgnoreCase("Elektronik").orElseThrow();
        ItemReport lost = saveReport(lostOwner, ReportType.LOST, category, BASE);
        ItemReport foundOlder = saveReport(foundOwner, ReportType.FOUND, category, BASE.plus(Duration.ofHours(1)));
        // İkinci buluntu daha yakın tarihli: incidentAt DESC sıralamasında ilk sırada bu gelir.
        ItemReport foundNewer = saveReport(foundOwner, ReportType.FOUND, category, BASE.plus(Duration.ofHours(2)));

        // Mevcut PENDING öneri: (lost, foundOlder). Aday limiti 1 olduğu için aday sorgusu yalnızca foundNewer'ı döner.
        MatchSuggestion existing = new MatchSuggestion();
        existing.setLostReport(lost);
        existing.setFoundReport(foundOlder);
        existing.setSimilarityScore(new BigDecimal("0.7000"));
        existing.setScoreBreakdown("CATEGORY=100.0/25");
        existing.setStatus(MatchStatus.PENDING);
        existing = matchRepository.saveAndFlush(existing);

        orchestrationService.onReportPublished(lost.getId());

        // Limit dışında kaldığı için değil, gerçekten yeniden değerlendirilerek korunmalı.
        MatchSuggestion reloaded = matchRepository.findById(existing.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(MatchStatus.PENDING);
        assertThat(reloaded.getSimilarityScore()).isNotEqualByComparingTo("0.7000");

        // Limit içindeki yeni aday için öneri oluşturulmuş olmalı (mevcut limit davranışı korunur).
        List<MatchSuggestion> allForLost = matchRepository.findByLostReportId(lost.getId());
        assertThat(allForLost).extracting(s -> s.getFoundReport().getId())
                .containsExactlyInAnyOrder(foundOlder.getId(), foundNewer.getId());
    }

    private ItemReport saveReport(User reporter, ReportType type, Category category, Instant incidentAt) {
        ItemReport report = new ItemReport();
        report.setReporter(reporter);
        report.setCategory(category);
        report.setType(type);
        report.setStatus(ReportStatus.PUBLISHED);
        report.setIncidentAt(incidentAt);
        report.setPublishedAt(Instant.now());
        report.setTitle("Aday limiti test ilanı");
        report.setDescription("Kütüphanede masada unutuldu, siyah kılıfı var ve ekranı çizik.");
        report.setLocation("Merkez Kütüphane ikinci kat");
        report.setBrand("Apple");
        report.setColor("Siyah");
        report.setModel("iPhone 15");
        report.setDistinguishingFeatures("ekran koruyucu kenarında çizik");
        return reportRepository.saveAndFlush(report);
    }

    private User saveUser(String prefix) {
        User user = new User();
        user.setEmail(prefix + "-" + UUID.randomUUID() + "@example.com");
        user.setFullName("Limit " + prefix);
        user.setPasswordHash("$2a$10$integrationtesthashvalue000000000000000000000000000");
        user.setGlobalRole(User.GlobalRole.USER);
        user.setStatus(User.UserStatus.ACTIVE);
        return userRepository.save(user);
    }
}
