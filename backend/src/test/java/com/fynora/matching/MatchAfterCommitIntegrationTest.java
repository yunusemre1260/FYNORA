package com.fynora.matching;

import static org.assertj.core.api.Assertions.assertThat;

import com.fynora.category.entity.Category;
import com.fynora.category.repository.CategoryRepository;
import com.fynora.matching.entity.MatchSuggestion;
import com.fynora.matching.entity.MatchSuggestion.MatchStatus;
import com.fynora.matching.repository.MatchSuggestionRepository;
import com.fynora.notification.repository.NotificationRepository;
import com.fynora.report.dto.ReportCreateRequest;
import com.fynora.report.dto.ReportDetailResponse;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.report.service.ReportService;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import java.time.Duration;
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
 * Gerçek PostgreSQL ve gerçek Spring transaction yöneticisiyle uçtan uca zincir:
 * {@code ReportService.create} → ana transaction commit → {@code afterCommit} callback →
 * {@code REQUIRES_NEW} → {@code MatchOrchestrationService} → {@code MatchSuggestion} kaydı.
 *
 * <p>Test transaction'ı kullanılmaz; böylece commit ve commit-sonrası davranış gerçekten çalışır.
 * Veriler {@code @AfterEach} ile ayrı transaction'da temizlenir.</p>
 */
@SpringBootTest
@TestPropertySource(properties = {
        "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789",
        "fynora.storage.base-path=target/test-storage"
})
class MatchAfterCommitIntegrationTest {

    @Autowired
    private ReportService reportService;
    @Autowired
    private ItemReportRepository reportRepository;
    @Autowired
    private MatchSuggestionRepository matchRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private final List<Long> reportIds = new ArrayList<>();
    private final List<Long> userIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        SecurityContextHolder.clearContext();
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.executeWithoutResult(status -> {
            for (Long reportId : reportIds) {
                matchRepository.deleteAll(matchRepository.findByLostReportId(reportId));
                matchRepository.deleteAll(matchRepository.findByFoundReportId(reportId));
            }
            for (Long reportId : reportIds) {
                reportRepository.findById(reportId).ifPresent(reportRepository::delete);
            }
            for (Long userId : userIds) {
                notificationRepository.deleteAll(notificationRepository.findByRecipientId(userId));
                userRepository.findById(userId).ifPresent(userRepository::delete);
            }
        });
        reportIds.clear();
        userIds.clear();
    }

    @Test
    void reportServiceCreate_afterRealCommit_afterCommitMatchingCreatesSuggestion() {
        Category category = categoryRepository.findByNameIgnoreCase("Elektronik").orElseThrow();
        User lostOwner = createUser("aftercommit-lost");
        User foundOwner = createUser("aftercommit-found");

        authenticate(lostOwner);
        ReportDetailResponse lost = reportService.create(request(ReportType.LOST, category.getId(),
                "Kayıp siyah deri cüzdan", "Kütüphane ikinci kattaki masada unutuldu, içinde öğrenci kartı vardı."));
        reportIds.add(lost.id());
        assertThat(lost.status()).isEqualTo(ReportStatus.PUBLISHED);
        // İlk ilan için karşı türde aday yok; eşleşme oluşmamalı.
        assertThat(matchRepository.findByLostReportId(lost.id())).isEmpty();

        authenticate(foundOwner);
        // Bu create şu zinciri gerçek transaction'da tetikler:
        // insert + commit → afterCommit → REQUIRES_NEW → onReportPublished → eşleştirme.
        ReportDetailResponse found = reportService.create(request(ReportType.FOUND, category.getId(),
                "Bulunan siyah deri cüzdan", "Kütüphane ikinci kattaki masada bulundu, içinde öğrenci kartı vardı."));
        reportIds.add(found.id());
        assertThat(found.status()).isEqualTo(ReportStatus.PUBLISHED);

        // create çağrısı döndüğünde commit ve afterCommit tamamlanmıştır; öneri aynı anda görünür olmalı.
        List<MatchSuggestion> suggestions = matchRepository.findByLostReportId(lost.id());
        assertThat(suggestions).hasSize(1);
        MatchSuggestion suggestion = suggestions.get(0);
        assertThat(suggestion.getFoundReport().getId()).isEqualTo(found.id());
        assertThat(suggestion.getStatus()).isEqualTo(MatchStatus.PENDING);
        assertThat(suggestion.getSimilarityScore()).isBetween(new java.math.BigDecimal("0.6500"),
                new java.math.BigDecimal("1.0000"));

        // Kapatma akışı da gerçek commit sonrası afterCommit → REQUIRES_NEW ile PENDING öneriyi EXPIRED yapar.
        authenticate(lostOwner);
        reportService.close(lost.id());
        ItemReport closed = reportRepository.findById(lost.id()).orElseThrow();
        assertThat(closed.getStatus()).isEqualTo(ReportStatus.CLOSED);
        assertThat(matchRepository.findById(suggestion.getId()).orElseThrow().getStatus())
                .isEqualTo(MatchStatus.EXPIRED);
    }

    private ReportCreateRequest request(ReportType type, Long categoryId, String title, String description) {
        return new ReportCreateRequest(
                title,
                description,
                categoryId,
                null,
                type,
                Instant.now().minus(Duration.ofHours(2)),
                "Merkez Kütüphane",
                "Derimod",
                "Siyah",
                null,
                "iç dikişi kırmızı",
                null);
    }

    private User createUser(String prefix) {
        User user = new User();
        user.setEmail(prefix + "-" + UUID.randomUUID() + "@example.com");
        user.setFullName("AfterCommit " + prefix);
        user.setPasswordHash("$2a$10$integrationtesthashvalue000000000000000000000000000");
        user.setGlobalRole(User.GlobalRole.USER);
        user.setStatus(User.UserStatus.ACTIVE);
        User saved = userRepository.save(user);
        userIds.add(saved.getId());
        return saved;
    }

    private static void authenticate(User user) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                String.valueOf(user.getId()), null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }
}
