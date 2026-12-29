package com.fynora.privacy.service;

import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.handover.entity.Handover;
import com.fynora.privacy.config.RetentionProperties;
import com.fynora.privacy.entity.DisposalRecord;
import com.fynora.privacy.repository.DisposalRecordRepository;
import com.fynora.report.entity.ItemReport;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.ToIntFunction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Süresi dolan kayıtları imha eder ({@link RetentionProperties}; boş süre uygulanmaz).
 *
 * <p>Ücretsiz sunucu boşta uyuduğu için belirli bir saate bağlı değildir: her açılıştan kısa süre sonra ve ardından
 * günde bir çalışır. Her tür ayrı transaction'dadır; birinin hatası diğerlerini durdurmaz.</p>
 */
@Component
public class RetentionJob {

    private static final Logger log = LoggerFactory.getLogger(RetentionJob.class);
    private static final int BATCH = 200;

    private final RetentionProperties periods;
    private final EntityManager entityManager;
    private final PersonalDataEraser eraser;
    private final DisposalRecordRepository disposalRepository;
    private final TransactionTemplate transaction;

    public RetentionJob(RetentionProperties periods, EntityManager entityManager, PersonalDataEraser eraser,
                        DisposalRecordRepository disposalRepository, PlatformTransactionManager transactionManager) {
        this.periods = periods;
        this.entityManager = entityManager;
        this.eraser = eraser;
        this.disposalRepository = disposalRepository;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    @Scheduled(initialDelayString = "PT2M", fixedDelayString = "PT24H")
    public void run() {
        Instant now = Instant.now();
        // Yeniden talep açılmasını engelleyen kural bozulmasın diye yayındaki ilanın eski talebi silinmez.
        step("CLAIM", periods.closedClaimDays(), now, cutoff -> {
            List<OwnershipClaim> claims = entityManager.createQuery("""
                    select c from OwnershipClaim c where c.status in (REJECTED, CANCELLED) and c.updatedAt < :cutoff
                    and c.itemReport.status <> PUBLISHED order by c.id""", OwnershipClaim.class)
                    .setParameter("cutoff", cutoff).setMaxResults(BATCH).getResultList();
            claims.forEach(eraser::eraseClaim);
            return claims.size();
        });
        step("HANDOVER", periods.handoverDays(), now, cutoff -> {
            List<Handover> handovers = entityManager.createQuery("""
                    select h from Handover h join fetch h.claim c where h.handedOverAt < :cutoff
                    and (c.anonymizedAt is null or h.receivedByName is not null or h.notes is not null
                         or h.confirmationCode is not null) order by h.id""", Handover.class)
                    .setParameter("cutoff", cutoff).setMaxResults(BATCH).getResultList();
            for (Handover handover : handovers) {
                handover.setReceivedByName(null);
                handover.setNotes(null);
                handover.setConfirmationCode(null);
                eraser.eraseClaim(handover.getClaim());
            }
            return handovers.size();
        });
        // Teslim kaydı saklandığı sürece hangi eşyanın teslim edildiği de ispatlanabilmelidir; ilanı ondan önce silinmez.
        step("REPORT", periods.closedReportDays(), now, cutoff -> {
            List<ItemReport> reports = entityManager.createQuery("""
                    select r from ItemReport r where r.status in (CLOSED, ARCHIVED, REJECTED)
                    and r.updatedAt < :cutoff and r.anonymizedAt is null
                    and not exists (select 1 from OwnershipClaim c where c.itemReport = r
                                    and (c.status in (PENDING, APPROVED)
                                         or (c.status = COMPLETED and c.anonymizedAt is null)))
                    order by r.id""", ItemReport.class)
                    .setParameter("cutoff", cutoff).setMaxResults(BATCH).getResultList();
            reports.forEach(eraser::eraseReport);
            return reports.size();
        });
        step("NOTIFICATION", periods.notificationDays(), now,
                cutoff -> delete("delete from Notification n where n.createdAt < :cutoff", cutoff));
        step("PRIVACY_REQUEST", periods.privacyRequestDays(), now, cutoff -> delete(
                "delete from PrivacyRequest r where r.status <> OPEN and r.answeredAt < :cutoff", cutoff));
        step("ACCESS_RECORD", periods.accessRecordDays(), now,
                cutoff -> delete("delete from AccessRecord a where a.createdAt < :cutoff", cutoff));
        step("DISPOSAL_RECORD", periods.disposalRecordDays(), now,
                cutoff -> delete("delete from DisposalRecord d where d.createdAt < :cutoff", cutoff));
        // Bunlar saklama kararı gerektirmez: süresi geçmiş şifre kodu ve silinmesi yarım kalmış dosya.
        guarded("PASSWORD_TOKEN", () -> transaction.executeWithoutResult(status ->
                delete("delete from PasswordResetToken t where t.expiresAt < :cutoff", now)));
        guarded("FILE", eraser::retryDiscardedFiles);
    }

    private void step(String category, Integer days, Instant now, ToIntFunction<Instant> action) {
        if (days == null) {
            return;
        }
        guarded(category, () -> transaction.executeWithoutResult(status -> {
            int count = action.applyAsInt(now.minus(Duration.ofDays(days)));
            if (count > 0) {
                disposalRepository.save(new DisposalRecord(category, "RETENTION_EXPIRED", count, null));
                log.info("Saklama süresi dolan kayıtlar imha edildi: {} ({})", category, count);
            }
        }));
    }

    private void guarded(String category, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            log.error("İmha adımı tamamlanamadı: {}", category, e);
        }
    }

    private int delete(String jpql, Instant cutoff) {
        return entityManager.createQuery(jpql).setParameter("cutoff", cutoff).executeUpdate();
    }
}
