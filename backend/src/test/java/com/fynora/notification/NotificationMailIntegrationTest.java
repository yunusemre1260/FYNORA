package com.fynora.notification;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fynora.mail.EmailSender;
import com.fynora.notification.repository.NotificationRepository;
import com.fynora.notification.service.NotificationService;
import com.fynora.report.entity.ItemReport;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Gerçek transaction ile: e-posta yalnızca commit sonrasında gider, geri alınan işlem için gitmez. */
@SpringBootTest
@TestPropertySource(properties = {
        "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789",
        "fynora.storage.base-path=target/test-storage"
})
class NotificationMailIntegrationTest {

    @Autowired
    private NotificationService notificationService;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @MockitoBean
    private EmailSender emailSender;

    private User user;
    private ItemReport report;

    @BeforeEach
    void setUp() {
        when(emailSender.isConfigured()).thenReturn(true);
        User fresh = new User();
        fresh.setEmail("mail-" + UUID.randomUUID() + "@example.com");
        fresh.setFullName("Mail Test");
        fresh.setPasswordHash("$2a$10$integrationtesthashvalue000000000000000000000000000");
        fresh.setGlobalRole(User.GlobalRole.USER);
        fresh.setStatus(User.UserStatus.ACTIVE);
        fresh.markEmailVerified();
        user = userRepository.saveAndFlush(fresh);
        report = new ItemReport();
        ReflectionTestUtils.setField(report, "id", 987_654_321L);
        report.setReporter(user);
    }

    @AfterEach
    void cleanUp() {
        notificationRepository.deleteAll(notificationRepository.findByRecipientId(user.getId()));
        userRepository.deleteById(user.getId());
    }

    @Test
    void committedNotification_isMailed() {
        new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> notificationService.notifyReportReviewed(report, true));

        verify(emailSender, timeout(5000)).send(eq(user.getEmail()), eq("Mail Test"), any(),
                contains("/panel/ilanlarim/987654321"), any());
    }

    @Test
    void rolledBackNotification_isNotMailed() {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            notificationService.notifyReportReviewed(report, true);
            status.setRollbackOnly();
        });

        verify(emailSender, after(500).never()).send(any(), any(), any(), any(), any());
    }
}
