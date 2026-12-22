package com.fynora.matching;

import static org.assertj.core.api.Assertions.assertThat;

import com.fynora.category.entity.Category;
import com.fynora.category.repository.CategoryRepository;
import com.fynora.matching.entity.MatchSuggestion;
import com.fynora.matching.entity.MatchSuggestion.MatchStatus;
import com.fynora.matching.repository.MatchSuggestionRepository;
import com.fynora.notification.repository.NotificationRepository;
import com.fynora.matching.service.MatchDispatcher;
import com.fynora.matching.service.MatchQueryService;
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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Gerçek PostgreSQL üzerinde eşzamanlılık testleri:
 * <ol>
 *   <li>İki kullanıcının aynı anda karşılıklı ilanlarını yayınlaması: unique constraint korunur,
 *       hata sızmaz, tek öneri oluşur.</li>
 *   <li>Yönetici dismiss ile otomatik eşleştirme güncellemesinin eşzamanlı çalışması:
 *       iyimser kilitleme + satır kilidi sayesinde kayıp güncelleme olmaz; REJECTED kararı korunur.</li>
 * </ol>
 * Veriler test sonunda temizlenir (eşzamanlı transaction'lar ayrı bağlantılarda çalıştığı için rollback kullanılamaz).
 */
@SpringBootTest
@TestPropertySource(properties = {
        "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789",
        "fynora.storage.base-path=target/test-storage"
})
class MatchConcurrencyIntegrationTest {

    private static final Instant BASE = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private MatchDispatcher dispatcher;
    @Autowired
    private MatchQueryService queryService;
    @Autowired
    private ItemReportRepository reportRepository;
    @Autowired
    private MatchSuggestionRepository matchRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private CategoryRepository categoryRepository;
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
    void concurrentCounterpartPublishing_createsExactlyOneSuggestion_withoutErrors() throws Exception {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        Pair pair = template.execute(status -> createPair(null));
        assertThat(pair).isNotNull();

        AtomicReference<Throwable> failure = runConcurrently(
                () -> dispatcher.reportPublished(pair.lostId()),
                () -> dispatcher.reportPublished(pair.foundId()));

        assertThat(failure.get()).as("Eşzamanlı eşleştirme hata fırlatmamalı").isNull();
        List<MatchSuggestion> suggestions = template.execute(status ->
                matchRepository.findByLostReportId(pair.lostId()));
        assertThat(suggestions).hasSize(1);
        assertThat(suggestions.get(0).getStatus()).isEqualTo(MatchStatus.PENDING);
        assertThat(suggestions.get(0).getFoundReport().getId()).isEqualTo(pair.foundId());
    }

    @Test
    void concurrentDismissAndAutoRescore_neverOverwritesRejectedDecision() throws Exception {
        TransactionTemplate template = new TransactionTemplate(transactionManager);

        // Yarışın gerçekleşme olasılığını artırmak için birkaç bağımsız çift üzerinde tekrarlanır.
        for (int iteration = 0; iteration < 3; iteration++) {
            User superAdmin = createUser("concurrent-admin-" + iteration, User.GlobalRole.SUPER_ADMIN);
            Pair pair = template.execute(status -> createPair(null));
            assertThat(pair).isNotNull();

            // Önce öneri oluşur (dispatcher commit sonrası çalışır).
            dispatcher.reportPublished(pair.lostId());
            MatchSuggestion created = template.execute(status ->
                    matchRepository.findByLostReportIdAndFoundReportId(pair.lostId(), pair.foundId()).orElseThrow());
            assertThat(created.getStatus()).isEqualTo(MatchStatus.PENDING);
            Long suggestionId = created.getId();

            // Otomatik eşleştirmenin güncelleme yapmasını garantilemek için karşı ilanın konumu değiştirilir;
            // bu puanı değiştirir (yine eşik üstünde kalır) ve PENDING satırda UPDATE gerektirir.
            template.executeWithoutResult(status -> {
                ItemReport found = reportRepository.findById(pair.foundId()).orElseThrow();
                found.setLocation("Merkez Kütüphane ikinci kat ve giriş holü");
                reportRepository.saveAndFlush(found);
            });

            AtomicReference<Long> dismissedId = new AtomicReference<>();
            AtomicReference<Throwable> failure = runConcurrently(
                    () -> {
                        SecurityContextHolder.getContext().setAuthentication(
                                new UsernamePasswordAuthenticationToken(String.valueOf(superAdmin.getId()), null,
                                        List.of(new SimpleGrantedAuthority("ROLE_SUPER_ADMIN"))));
                        try {
                            TransactionTemplate dismissTx = new TransactionTemplate(transactionManager);
                            dismissTx.executeWithoutResult(status ->
                                    dismissedId.set(queryService.dismiss(suggestionId, "eşzamanlı ret").id()));
                        } finally {
                            SecurityContextHolder.clearContext();
                        }
                    },
                    () -> dispatcher.reportPublished(pair.lostId()));

            assertThat(failure.get()).as("Eşzamanlı dismiss/eşleştirme hata fırlatmamalı").isNull();
            assertThat(dismissedId.get()).as("Yönetici dismiss işlemi tamamlanmalı").isEqualTo(suggestionId);

            MatchSuggestion finalState = template.execute(status ->
                    matchRepository.findById(suggestionId).orElseThrow());
            assertThat(finalState.getStatus())
                    .as("İterasyon %d: REJECTED kararı otomatik eşleştirme tarafından ezilmemeli", iteration)
                    .isEqualTo(MatchStatus.REJECTED);
            assertThat(finalState.getDecisionNote()).isEqualTo("eşzamanlı ret");
            assertThat(finalState.getDecidedBy().getId()).isEqualTo(superAdmin.getId());
        }
    }

    // --- Yardımcılar ---

    private record Pair(Long lostId, Long foundId) {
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

    /** Çağıranın transaction'ı içinde iki kullanıcı ve birbirine uyumlu LOST/FOUND ilanı oluşturur. */
    private Pair createPair(Long ignored) {
        User lostOwner = createUser("conc-lost", User.GlobalRole.USER);
        User foundOwner = createUser("conc-found", User.GlobalRole.USER);
        Category category = categoryRepository.findByNameIgnoreCase("Elektronik").orElseThrow();
        ItemReport lost = buildReport(lostOwner, ReportType.LOST, category, BASE);
        ItemReport found = buildReport(foundOwner, ReportType.FOUND, category, BASE.plus(Duration.ofHours(1)));
        Long lostId = reportRepository.saveAndFlush(lost).getId();
        Long foundId = reportRepository.saveAndFlush(found).getId();
        reportIds.add(lostId);
        reportIds.add(foundId);
        return new Pair(lostId, foundId);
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

    private static ItemReport buildReport(User reporter, ReportType type, Category category, Instant incidentAt) {
        ItemReport report = new ItemReport();
        report.setReporter(reporter);
        report.setCategory(category);
        report.setType(type);
        report.setStatus(ReportStatus.PUBLISHED);
        report.setIncidentAt(incidentAt);
        report.setPublishedAt(Instant.now());
        report.setTitle("Eşzamanlı test ilanı");
        report.setDescription("Kütüphanede masada unutuldu, siyah kılıfı var ve ekranı çizik.");
        report.setLocation("Merkez Kütüphane ikinci kat");
        report.setBrand("Apple");
        report.setColor("Siyah");
        report.setModel("iPhone 15");
        report.setDistinguishingFeatures("ekran koruyucu kenarında çizik");
        return report;
    }
}
