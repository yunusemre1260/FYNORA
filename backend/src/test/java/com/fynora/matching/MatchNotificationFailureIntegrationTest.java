package com.fynora.matching;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fynora.category.entity.Category;
import com.fynora.category.repository.CategoryRepository;
import com.fynora.matching.entity.MatchSuggestion;
import com.fynora.matching.repository.MatchSuggestionRepository;
import com.fynora.matching.service.MatchDispatcher;
import com.fynora.matching.service.MatchOrchestrationService;
import com.fynora.notification.entity.Notification;
import com.fynora.notification.entity.Notification.NotificationType;
import com.fynora.notification.repository.NotificationRepository;
import com.fynora.notification.service.NotificationCreationException;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Gerçek PostgreSQL üzerinde Test A: eşleştirme sırasında bildirim insert'i gerçek bir DB hatası
 * (notifications tablosundaki EXCLUSIVE kilit nedeniyle lock_timeout) alırsa matching transaction'ı
 * geri alınır, öneri ve önceki bildirimler kalmaz, hata NotificationCreationException olarak yayılır
 * ve dispatcher bu hatayı retry etmez.
 *
 * <p>Şema değiştirilmez; hata PostgreSQL'in gerçek kilit/timeout davranışıyla üretilir. Hikari
 * bağlantıları 300 ms lock_timeout ile başlatılır (yalnızca bu test bağlamı).</p>
 */
@SpringBootTest
@TestPropertySource(properties = {
        "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789",
        "fynora.storage.base-path=target/test-storage",
        "spring.datasource.hikari.connection-init-sql=SET lock_timeout = '300ms'"
})
class MatchNotificationFailureIntegrationTest {

    private static final Instant BASE = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private MatchOrchestrationService orchestrationService;
    @Autowired
    private MatchDispatcher dispatcher;
    @Autowired
    private MatchSuggestionRepository matchRepository;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private ItemReportRepository reportRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private final List<Long> reportIds = new ArrayList<>();
    private final List<Long> userIds = new ArrayList<>();
    private final List<Long> notificationIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.executeWithoutResult(status -> {
            for (Long reportId : reportIds) {
                matchRepository.deleteAll(matchRepository.findByLostReportId(reportId));
                matchRepository.deleteAll(matchRepository.findByFoundReportId(reportId));
            }
            for (Long reportId : reportIds) {
                reportRepository.findById(reportId).ifPresent(reportRepository::delete);
            }
            for (Long notificationId : notificationIds) {
                notificationRepository.findById(notificationId).ifPresent(notificationRepository::delete);
            }
            for (Long userId : userIds) {
                notificationRepository.deleteAll(notificationRepository.findByRecipientId(userId));
                userRepository.findById(userId).ifPresent(userRepository::delete);
            }
        });
        reportIds.clear();
        userIds.clear();
        notificationIds.clear();
    }

    @Test
    void notificationDbFailure_rollsBackSuggestionAndNotifications_andThrowsNotificationCreationException()
            throws Exception {
        Pair pair = createMatchingPair();
        Notification preExisting = saveSystemNotification(pair.lostOwner());

        lockNotificationsTableAndRun(() -> {
            TransactionTemplate template = new TransactionTemplate(transactionManager);
            assertThatThrownBy(() -> template.executeWithoutResult(status ->
                    orchestrationService.onReportPublished(pair.lostReportId())))
                    .isInstanceOf(NotificationCreationException.class)
                    .hasCauseInstanceOf(RuntimeException.class)
                    .satisfies(ex -> {
                        NotificationCreationException nce = (NotificationCreationException) ex;
                        assertThat(nce.getNotificationType()).isEqualTo(NotificationType.MATCH_SUGGESTED.name());
                        assertThat(nce.getReferenceType()).isEqualTo("MatchSuggestion");
                    });
        });

        // Öneri ve yeni bildirim kalmamalı; önceden var olan bildirim korunmalı.
        TransactionTemplate verify = new TransactionTemplate(transactionManager);
        List<MatchSuggestion> suggestions = verify.execute(status ->
                matchRepository.findByLostReportId(pair.lostReportId()));
        assertThat(suggestions).as("Rollback sonrası match_suggestions kaydı kalmamalı").isEmpty();

        List<Notification> lostOwnerNotifications = verify.execute(status ->
                notificationRepository.findByRecipientId(pair.lostOwner().getId()));
        List<Notification> foundOwnerNotifications = verify.execute(status ->
                notificationRepository.findByRecipientId(pair.foundOwner().getId()));
        assertThat(lostOwnerNotifications).extracting(Notification::getId)
                .containsExactly(preExisting.getId());
        assertThat(lostOwnerNotifications).noneMatch(n -> n.getType() == NotificationType.MATCH_SUGGESTED);
        assertThat(foundOwnerNotifications).isEmpty();
    }

    @Test
    void dispatcher_notificationFailure_isLoggedAsRollbackAndNotRetried_withRealPostgres() throws Exception {
        Pair pair = createMatchingPair();
        Logger orchestrationLogger = (Logger) LoggerFactory.getLogger(MatchOrchestrationService.class);
        Logger dispatcherLogger = (Logger) LoggerFactory.getLogger(MatchDispatcher.class);
        ListAppender<ILoggingEvent> orchestrationAppender = new ListAppender<>();
        ListAppender<ILoggingEvent> dispatcherAppender = new ListAppender<>();
        orchestrationAppender.start();
        dispatcherAppender.start();
        orchestrationLogger.addAppender(orchestrationAppender);
        dispatcherLogger.addAppender(dispatcherAppender);
        try {
            lockNotificationsTableAndRun(() -> dispatcher.reportPublished(pair.lostReportId()));
        } finally {
            orchestrationLogger.detachAppender(orchestrationAppender);
            dispatcherLogger.detachAppender(dispatcherAppender);
        }

        long orchestrationErrors = orchestrationAppender.list.stream()
                .filter(e -> e.getFormattedMessage().contains("Eşleştirme bildirim hatası"))
                .count();
        assertThat(orchestrationErrors).as("Bildirim hatası retry edilmemeli (tek deneme loglanmalı)").isEqualTo(1);

        List<String> dispatcherMessages = dispatcherAppender.list.stream()
                .map(ILoggingEvent::getFormattedMessage).toList();
        assertThat(dispatcherMessages).hasSize(1);
        assertThat(dispatcherMessages.get(0))
                .contains("Eşleştirme bildirim hatası")
                .contains("onReportPublished")
                .contains("raporId=" + pair.lostReportId());

        TransactionTemplate verify = new TransactionTemplate(transactionManager);
        List<MatchSuggestion> suggestions = verify.execute(status -> matchRepository.findByLostReportId(pair.lostReportId()));
        List<Notification> lostNotifications = verify.execute(status ->
                notificationRepository.findByRecipientId(pair.lostOwner().getId()));
        List<Notification> foundNotifications = verify.execute(status ->
                notificationRepository.findByRecipientId(pair.foundOwner().getId()));
        assertThat(suggestions).isEmpty();
        assertThat(lostNotifications).isEmpty();
        assertThat(foundNotifications).isEmpty();
    }

    // --- Yardımcılar ---

    private record Pair(User lostOwner, User foundOwner, Long lostReportId, Long foundReportId) {
    }

    private Pair createMatchingPair() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        Pair pair = template.execute(status -> {
            User lostOwner = createUser("nf-lost");
            User foundOwner = createUser("nf-found");
            Category category = categoryRepository.findByNameIgnoreCase("Elektronik").orElseThrow();
            ItemReport lost = saveReport(lostOwner, ReportType.LOST, category, BASE);
            ItemReport found = saveReport(foundOwner, ReportType.FOUND, category, BASE.plus(Duration.ofHours(1)));
            return new Pair(lostOwner, foundOwner, lost.getId(), found.getId());
        });
        assertThat(pair).isNotNull();
        return pair;
    }

    private Notification saveSystemNotification(User recipient) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        Notification saved = template.execute(status -> {
            Notification n = new Notification();
            n.setRecipient(userRepository.findById(recipient.getId()).orElseThrow());
            n.setType(NotificationType.SYSTEM);
            n.setTitle("Önceden var olan bildirim");
            n.setContent("Korunması gereken kayıt");
            n.setRead(false);
            return notificationRepository.saveAndFlush(n);
        });
        assertThat(saved).isNotNull();
        notificationIds.add(saved.getId());
        return saved;
    }

    private void lockNotificationsTableAndRun(Runnable action) throws Exception {
        try (Connection lockConnection = dataSource.getConnection()) {
            lockConnection.setAutoCommit(false);
            try {
                try (Statement statement = lockConnection.createStatement()) {
                    statement.execute("LOCK TABLE notifications IN EXCLUSIVE MODE");
                }
                action.run();
            } finally {
                lockConnection.rollback();
            }
        }
    }

    private User createUser(String prefix) {
        User user = new User();
        user.setEmail(prefix + "-" + UUID.randomUUID() + "@example.com");
        user.setFullName("Notification Failure " + prefix);
        user.setPasswordHash("$2a$10$integrationtesthashvalue000000000000000000000000000");
        user.setGlobalRole(User.GlobalRole.USER);
        user.setStatus(User.UserStatus.ACTIVE);
        User saved = userRepository.saveAndFlush(user);
        userIds.add(saved.getId());
        return saved;
    }

    private ItemReport saveReport(User reporter, ReportType type, Category category, Instant incidentAt) {
        ItemReport report = new ItemReport();
        report.setReporter(reporter);
        report.setCategory(category);
        report.setType(type);
        report.setStatus(ReportStatus.PUBLISHED);
        report.setIncidentAt(incidentAt);
        report.setPublishedAt(Instant.now());
        report.setTitle("Bildirim hata testi " + type);
        report.setDescription("Kütüphanede masada unutuldu, siyah kılıflı ve ekranı çizik.");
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
