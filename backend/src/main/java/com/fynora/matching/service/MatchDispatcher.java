package com.fynora.matching.service;

import com.fynora.notification.service.NotificationCreationException;
import jakarta.persistence.OptimisticLockException;
import java.sql.SQLException;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * İlan işlemlerinin transaction'ı başarıyla tamamlandıktan sonra eşleştirmeyi
 * ayrı bir {@code REQUIRES_NEW} transaction'da yürütür.
 *
 * <ul>
 *   <li>Eşleştirme hatası ilan API yanıtını bozmaz (kullanıcıya 500 yansımaz).</li>
 *   <li>İki kullanıcı aynı ilan çiftini eşzamanlı oluşturmaya çalışırsa yalnızca
 *       {@code uk_matches_lost_found} unique ihlali oluşur; yeni transaction'da
 *       yeniden denenir ve ikinci denemede mevcut kayıt bulunup güncellenir.</li>
 *   <li>Yönetici kararı (dismiss) ile eşzamanlı güncelleme çakışırsa iyimser kilitleme
 *       ({@link OptimisticLockingFailureException}) da yeniden denenir; böylece
 *       REJECTED/ACCEPTED kararları otomatik eşleştirme tarafından ezilmez.</li>
 *   <li>Diğer kalıcı hatalar retry edilmez; rapor kimliği ve istisna zinciriyle
 *       açıkça loglanır.</li>
 * </ul>
 */
@Component
public class MatchDispatcher {

    private static final Logger log = LoggerFactory.getLogger(MatchDispatcher.class);
    private static final int MAX_ATTEMPTS = 3;
    /** Eşleşme çifti benzersizlik kısıtının adı ({@code MatchSuggestion} üzerinde). */
    static final String MATCH_PAIR_UNIQUE_CONSTRAINT = "uk_matches_lost_found";

    private final MatchOrchestrationService orchestrationService;
    private final TransactionTemplate requiresNewTransaction;

    public MatchDispatcher(MatchOrchestrationService orchestrationService, PlatformTransactionManager transactionManager) {
        this.orchestrationService = orchestrationService;
        this.requiresNewTransaction = new TransactionTemplate(transactionManager);
        this.requiresNewTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public void reportPublished(Long reportId) {
        afterCommit("onReportPublished", reportId, orchestrationService::onReportPublished);
    }

    public void reportUpdated(Long reportId) {
        afterCommit("onReportUpdated", reportId, orchestrationService::onReportUpdated);
    }

    public void reportWithdrawn(Long reportId) {
        afterCommit("onReportWithdrawn", reportId, orchestrationService::onReportWithdrawn);
    }

    private void afterCommit(String action, Long reportId, Consumer<Long> task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()
                && TransactionSynchronizationManager.isActualTransactionActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    executeWithRetry(action, reportId, task);
                }
            });
        } else {
            executeWithRetry(action, reportId, task);
        }
    }

    private void executeWithRetry(String action, Long reportId, Consumer<Long> task) {
        RuntimeException lastConflict = null;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                requiresNewTransaction.executeWithoutResult(status -> task.accept(reportId));
                return;
            } catch (RuntimeException e) {
                if (isNotificationFailure(e)) {
                    // Bildirim kaynaklı hata: matching transaction'ı geri alınmıştır, öneri oluşmamıştır.
                    // Retry edilmez (aynı hata tekrarı önlemek için); operasyonel olarak açıkça loglanır.
                    log.error("Eşleştirme bildirim hatası nedeniyle geri alındı; eşleşme önerisi oluşturulamadı "
                                    + "({} raporId={}, bildirim={})",
                            action, reportId, e.getMessage(), e);
                    return;
                }
                if (!isRetryableConflict(e)) {
                    log.error("Eşleştirme kalıcı hata ile durdu ({} raporId={}, hata={})",
                            action, reportId, e.getClass().getName(), e);
                    return;
                }
                lastConflict = e;
                log.info("Eşleştirme çakışması ({} raporId={}, neden={}) — yeniden deneniyor, deneme {}/{}",
                        action, reportId, e.getClass().getSimpleName(), attempt, MAX_ATTEMPTS);
            }
        }
        log.error("Eşleştirme {} denemede tamamlanamadı (raporId={}, işlem={}); manuel inceleme gerekebilir.",
                MAX_ATTEMPTS, reportId, action, lastConflict);
    }

    /** İstisna zincirinde bildirim oluşturma hatası (NotificationCreationException) var mı? */
    static boolean isNotificationFailure(Throwable throwable) {
        Throwable current = throwable;
        int guard = 0;
        while (current != null && guard++ < 20) {
            if (current instanceof NotificationCreationException) {
                return true;
            }
            current = current.getCause() == current ? null : current.getCause();
        }
        return false;
    }

    /**
     * Yalnızca güvenle yeniden denenebilir çakışmaları tanır:
     * <ul>
     *   <li>{@code uk_matches_lost_found} unique constraint ihlali (SQLState 23505 + kısıt adı)</li>
     *   <li>İyimser kilitleme çakışması (yönetici kararıyla eşzamanlı güncelleme)</li>
     * </ul>
     * CHECK/NOT NULL/FK ihlalleri ve diğer tüm hatalar retry edilmez.
     */
    static boolean isRetryableConflict(Throwable throwable) {
        Throwable current = throwable;
        int guard = 0;
        while (current != null && guard++ < 20) {
            if (current instanceof OptimisticLockingFailureException
                    || current instanceof OptimisticLockException) {
                return true;
            }
            if (current instanceof org.hibernate.exception.ConstraintViolationException constraintViolation) {
                return isMatchPairUniqueViolation(constraintViolation.getConstraintName(),
                        constraintViolation.getSQLException());
            }
            if (current instanceof SQLException sqlException) {
                // Hibernate/Spring sarmalayıcısı olmadan gelen SQL hatası: yalnızca unique + beklenen kısıt adı retry edilir.
                return isMatchPairUniqueViolation(null, sqlException);
            }
            current = current.getCause() == current ? null : current.getCause();
        }
        return false;
    }

    private static boolean isMatchPairUniqueViolation(String constraintName, SQLException sqlException) {
        boolean uniqueState = sqlException != null && "23505".equals(sqlException.getSQLState());
        if (constraintName != null && !constraintName.isBlank()) {
            // Kısıt adı verilmişse ad mutlaka beklenen çift kısıtı olmalı; SQLException varsa state de unique olmalı.
            boolean stateOk = sqlException == null || uniqueState;
            return MATCH_PAIR_UNIQUE_CONSTRAINT.equalsIgnoreCase(constraintName) && stateOk;
        }
        return uniqueState && sqlException.getMessage() != null
                && sqlException.getMessage().contains(MATCH_PAIR_UNIQUE_CONSTRAINT);
    }
}
