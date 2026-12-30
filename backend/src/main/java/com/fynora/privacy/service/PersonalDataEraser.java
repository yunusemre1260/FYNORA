package com.fynora.privacy.service;

import com.fynora.claim.entity.ClaimEvidence;
import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.claim.repository.ClaimEvidenceRepository;
import com.fynora.claim.repository.OwnershipClaimRepository;
import com.fynora.handover.repository.HandoverRepository;
import com.fynora.matching.entity.MatchSuggestion;
import com.fynora.matching.service.MatchDispatcher;
import com.fynora.privacy.entity.DiscardedFile;
import com.fynora.privacy.repository.DiscardedFileRepository;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ReportPhoto;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.storage.StorageService;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * İlan ve talepleri bağlı verileriyle birlikte yok eder. Başka bir kaydın (ör. teslim tutanağı) dayandığı satır
 * silinmez, içindeki kişisel veri kalıcı olarak temizlenir. Çağıranın transaction'ı içinde çalışır.
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class PersonalDataEraser {

    static final String ERASED = "Silindi";

    /** Dosyalar yalnızca silme işlemi kesinleşince depodan kaldırılır. */
    record FilesDiscardedEvent(List<Long> discardedFileIds) {
    }

    private final EntityManager entityManager;
    private final ItemReportRepository reportRepository;
    private final OwnershipClaimRepository claimRepository;
    private final ClaimEvidenceRepository evidenceRepository;
    private final HandoverRepository handoverRepository;
    private final DiscardedFileRepository discardedFileRepository;
    private final StorageService storageService;
    private final MatchDispatcher matchDispatcher;
    private final ApplicationEventPublisher events;

    public PersonalDataEraser(EntityManager entityManager, ItemReportRepository reportRepository,
                              OwnershipClaimRepository claimRepository, ClaimEvidenceRepository evidenceRepository,
                              HandoverRepository handoverRepository, DiscardedFileRepository discardedFileRepository,
                              StorageService storageService, MatchDispatcher matchDispatcher,
                              ApplicationEventPublisher events) {
        this.entityManager = entityManager;
        this.reportRepository = reportRepository;
        this.claimRepository = claimRepository;
        this.evidenceRepository = evidenceRepository;
        this.handoverRepository = handoverRepository;
        this.discardedFileRepository = discardedFileRepository;
        this.storageService = storageService;
        this.matchDispatcher = matchDispatcher;
        this.events = events;
    }

    /** Talebi olmayan ilanı siler; talebi olan ilanın içeriğini temizler (talep ve teslim kaydı ilana bağlıdır). */
    public void eraseReport(ItemReport report) {
        Long id = report.getId();
        discard(report.getPhotos().stream().map(ReportPhoto::getStorageKey).toList());
        update("delete from Notification n where n.referenceType in ('ItemReport', 'FlaggedReport', 'FoundReport') "
                + "and n.referenceId = :id", id);
        update("delete from ReportFlag f where f.itemReport.id = :id", id);
        if (claimRepository.findByItemReportId(id).isEmpty()) {
            // Toplu sorgu yerine tek tek: aynı işlemde yüklenmiş eşleşme veya talep silinen ilana bağlı kalmasın.
            for (MatchSuggestion match : entityManager.createQuery("select m from MatchSuggestion m "
                    + "where m.lostReport.id = :id or m.foundReport.id = :id", MatchSuggestion.class)
                    .setParameter("id", id).getResultList()) {
                entityManager.createQuery("select c from OwnershipClaim c where c.matchSuggestion.id = :id",
                        OwnershipClaim.class).setParameter("id", match.getId()).getResultList()
                        .forEach(claim -> claim.setMatchSuggestion(null));
                update("delete from Notification n where n.referenceType = 'MatchSuggestion' and n.referenceId = :id",
                        match.getId());
                entityManager.remove(match);
            }
            entityManager.flush();
            reportRepository.delete(report);
        } else {
            report.setTitle("Silinmiş ilan");
            report.setDescription(ERASED);
            report.setLocation(ERASED);
            report.setBrand(null);
            report.setColor(null);
            report.setModel(null);
            report.setDistinguishingFeatures(null);
            report.setModerationNote(null);
            report.setPrivateDetail(null);
            report.setDropOffPlace(null);
            report.setOwnerQuestion(null);
            report.getPhotos().clear();
            report.setAnonymizedAt(Instant.now());
            if (report.getStatus() == ReportStatus.PUBLISHED || report.getStatus() == ReportStatus.PENDING_REVIEW) {
                report.setStatus(ReportStatus.CLOSED);
                matchDispatcher.reportWithdrawn(id);
            }
        }
        reportRepository.flush();
    }

    /** Teslimle sonuçlanmamış talebi siler; teslim edilmiş talebin metnini ve kanıtlarını temizler. */
    public void eraseClaim(OwnershipClaim claim) {
        List<ClaimEvidence> evidences = evidenceRepository.findByClaimId(claim.getId());
        discard(evidences.stream().map(ClaimEvidence::getStorageKey).toList());
        evidenceRepository.deleteAllInBatch(evidences);
        update("delete from Notification n where n.referenceType in ('OwnershipClaim', 'DirectProblem') "
                + "and n.referenceId = :id", claim.getId());
        update("delete from DirectHandover d where d.claim.id = :id", claim.getId());
        if (handoverRepository.existsByClaimId(claim.getId())) {
            claim.setJustification(ERASED);
            claim.setVerificationDetails(null);
            claim.setDecisionNote(null);
            claim.setAnonymizedAt(Instant.now());
            claimRepository.flush();
        } else {
            update("delete from OwnershipClaim c where c.id = :id", claim.getId());
            entityManager.detach(claim);
        }
    }

    /** Dosyayı silinecekler listesine alır; işlem geri alınırsa dosyaya dokunulmaz. */
    private void discard(List<String> storageKeys) {
        List<DiscardedFile> files = new ArrayList<>();
        for (String key : storageKeys) {
            if (key != null && !key.isBlank()) {
                files.add(new DiscardedFile(key));
            }
        }
        if (!files.isEmpty()) {
            events.publishEvent(new FilesDiscardedEvent(
                    discardedFileRepository.saveAllAndFlush(files).stream().map(DiscardedFile::getId).toList()));
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onFilesDiscarded(FilesDiscardedEvent event) {
        removeFiles(discardedFileRepository.findAllById(event.discardedFileIds()));
    }

    /** Depodan silinemeyen dosya listede kalır ve bir sonraki çalıştırmada yeniden denenir. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void retryDiscardedFiles() {
        removeFiles(discardedFileRepository.findAll());
    }

    private void removeFiles(List<DiscardedFile> files) {
        for (DiscardedFile file : files) {
            if (storageService.tryDelete(file.getStorageKey())) {
                discardedFileRepository.delete(file);
            }
        }
    }

    private void update(String jpql, Long id) {
        entityManager.flush();
        entityManager.createQuery(jpql).setParameter("id", id).executeUpdate();
    }
}
