package com.fynora.matching.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.fynora.notification.service.NotificationCreationException;
import java.sql.SQLException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

class MatchDispatcherTest {

    private final MatchOrchestrationService orchestration = mock(MatchOrchestrationService.class);
    private final MatchDispatcher dispatcher =
            new MatchDispatcher(orchestration, new FakeTransactionManager());

    @AfterEach
    void cleanSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    @Test
    void reportPublished_withoutActiveTransaction_runsOrchestrationImmediately() {
        dispatcher.reportPublished(5L);

        verify(orchestration).onReportPublished(5L);
    }

    @Test
    void reportUpdated_andReportWithdrawn_delegateToCorrespondingOrchestrationMethods() {
        dispatcher.reportUpdated(6L);
        dispatcher.reportWithdrawn(7L);

        verify(orchestration).onReportUpdated(6L);
        verify(orchestration).onReportWithdrawn(7L);
    }

    @Test
    void reportPublished_withActiveTransaction_isDeferredUntilAfterCommit() {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);

        dispatcher.reportPublished(5L);

        verify(orchestration, never()).onReportPublished(5L);
        assertThat(TransactionSynchronizationManager.getSynchronizations()).hasSize(1);
        TransactionSynchronization synchronization = TransactionSynchronizationManager.getSynchronizations().get(0);
        synchronization.afterCommit();
        verify(orchestration).onReportPublished(5L);
    }

    @Test
    void matchPairUniqueViolation_isRetriedAndDoesNotPropagate() {
        // İlk denemede eşzamanlı işlemden kalan unique ihlali, ikinci denemede başarıyla tamamlanır.
        doThrow(matchPairUniqueViolation())
                .doNothing()
                .when(orchestration).onReportPublished(5L);

        assertThatCode(() -> dispatcher.reportPublished(5L)).doesNotThrowAnyException();

        verify(orchestration, times(2)).onReportPublished(5L);
    }

    @Test
    void optimisticLockingConflict_isRetriedAndDoesNotPropagate() {
        // Yönetici kararıyla eşzamanlı güncelleme çakışması yeni transaction'da yeniden denenir.
        doThrow(new ObjectOptimisticLockingFailureException("MatchSuggestion", 100L))
                .doNothing()
                .when(orchestration).onReportPublished(5L);

        assertThatCode(() -> dispatcher.reportPublished(5L)).doesNotThrowAnyException();

        verify(orchestration, times(2)).onReportPublished(5L);
    }

    @Test
    void persistentMatchPairViolation_isSwallowedAfterMaxAttempts() {
        doThrow(matchPairUniqueViolation())
                .when(orchestration).onReportPublished(5L);

        assertThatCode(() -> dispatcher.reportPublished(5L)).doesNotThrowAnyException();

        verify(orchestration, times(3)).onReportPublished(5L);
    }

    @Test
    void otherUniqueConstraintViolation_isNotRetried() {
        // Farklı bir unique kısıtı (ör. başka bir tablo) eşleşme çifti çakışması değildir; retry edilmez.
        DataIntegrityViolationException otherConstraint = new DataIntegrityViolationException("başka ihlal",
                new SQLException("duplicate key value violates unique constraint \"uk_other\"", "23505"));
        doThrow(otherConstraint).when(orchestration).onReportPublished(5L);

        assertThatCode(() -> dispatcher.reportPublished(5L)).doesNotThrowAnyException();

        verify(orchestration, times(1)).onReportPublished(5L);
    }

    @Test
    void checkConstraintViolation_isNotRetried() {
        DataIntegrityViolationException checkViolation = new DataIntegrityViolationException("check ihlali",
                new SQLException("new row violates check constraint", "23514"));
        doThrow(checkViolation).when(orchestration).onReportPublished(5L);

        assertThatCode(() -> dispatcher.reportPublished(5L)).doesNotThrowAnyException();

        verify(orchestration, times(1)).onReportPublished(5L);
    }

    @Test
    void nonUniqueDataIntegrityViolationWithNullConstraint_isNotRetried() {
        doThrow(new DataIntegrityViolationException("null değer ihlali"))
                .when(orchestration).onReportPublished(5L);

        assertThatCode(() -> dispatcher.reportPublished(5L)).doesNotThrowAnyException();

        verify(orchestration, times(1)).onReportPublished(5L);
    }

    @Test
    void notificationFailure_isLoggedAsRollbackAndNotRetried_andDoesNotPropagate() {
        NotificationCreationException notificationError = new NotificationCreationException(
                "MATCH_SUGGESTED", "MatchSuggestion", 30L, new RuntimeException("bildirim db hatası"));
        doThrow(notificationError).when(orchestration).onReportPublished(5L);
        ch.qos.logback.classic.Logger logger = (ch.qos.logback.classic.Logger)
                org.slf4j.LoggerFactory.getLogger(MatchDispatcher.class);
        ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent> appender =
                new ch.qos.logback.core.read.ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            assertThatCode(() -> dispatcher.reportPublished(5L)).doesNotThrowAnyException();
        } finally {
            logger.detachAppender(appender);
        }

        verify(orchestration, times(1)).onReportPublished(5L);
        String logs = appender.list.stream()
                .map(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage)
                .collect(java.util.stream.Collectors.joining("\n"));
        assertThat(logs).contains("bildirim")
                .contains("geri alındı")
                .contains("raporId=5")
                .contains("MATCH_SUGGESTED");
        assertThat(MatchDispatcher.isNotificationFailure(new RuntimeException("outer", notificationError))).isTrue();
        assertThat(MatchDispatcher.isNotificationFailure(new IllegalStateException("başka"))).isFalse();
    }

    @Test
    void unexpectedFailure_isLoggedAndNotRetried_andDoesNotPropagate() {
        doThrow(new IllegalStateException("beklenmeyen"))
                .when(orchestration).onReportPublished(5L);

        assertThatCode(() -> dispatcher.reportPublished(5L)).doesNotThrowAnyException();

        verify(orchestration, times(1)).onReportPublished(5L);
    }

    @Test
    void isRetryableConflict_recognizesOnlyMatchPairUniqueViolationAndOptimisticConflicts() {
        assertThat(MatchDispatcher.isRetryableConflict(matchPairUniqueViolation())).isTrue();
        assertThat(MatchDispatcher.isRetryableConflict(
                new ObjectOptimisticLockingFailureException("MatchSuggestion", 100L))).isTrue();
        assertThat(MatchDispatcher.isRetryableConflict(new DataIntegrityViolationException("check",
                new SQLException("check violation", "23514")))).isFalse();
        assertThat(MatchDispatcher.isRetryableConflict(new DataIntegrityViolationException("diğer unique",
                new SQLException("duplicate key value violates unique constraint \"uk_other\"", "23505")))).isFalse();
        assertThat(MatchDispatcher.isRetryableConflict(new IllegalStateException("başka"))).isFalse();
    }

    private static DataIntegrityViolationException matchPairUniqueViolation() {
        return new DataIntegrityViolationException("uk_matches_lost_found ihlali",
                new SQLException("ERROR: duplicate key value violates unique constraint \"uk_matches_lost_found\"",
                        "23505"));
    }

    /** Testler için gerçek veritabanı açmayan, işlem sınırını taklit eden transaction yöneticisi. */
    private static final class FakeTransactionManager extends AbstractPlatformTransactionManager {
        @Override
        protected Object doGetTransaction() {
            return new SimpleTransactionStatus();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            // no-op
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            // no-op
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            // no-op
        }
    }
}
