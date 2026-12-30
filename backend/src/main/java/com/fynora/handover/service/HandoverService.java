package com.fynora.handover.service;

import com.fynora.claim.dto.AdminClaimDetailResponse;
import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.claim.repository.OwnershipClaimRepository;
import com.fynora.claim.service.ClaimAccessService;
import com.fynora.claim.service.ClaimResponseMapper;
import com.fynora.common.exception.ApiException;
import com.fynora.handover.entity.Handover;
import com.fynora.handover.entity.Handover.HandoverStatus;
import com.fynora.handover.repository.HandoverRepository;
import com.fynora.matching.entity.MatchSuggestion;
import com.fynora.matching.entity.MatchSuggestion.MatchStatus;
import com.fynora.matching.repository.MatchSuggestionRepository;
import com.fynora.notification.service.NotificationService;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.security.CurrentUserService;
import com.fynora.user.entity.User;
import jakarta.persistence.OptimisticLockException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Eşya teslim süreci.
 *
 * <p>Kurallar:</p>
 * <ul>
 *   <li>Yalnızca sahiplik talebi onaylanmış ({@code APPROVED}) ilanlar teslim edilebilir; sahiplik
 *       doğrulaması olmadan teslim tamamlanamaz.</li>
 *   <li>Teslim tamamlandığında talep {@code COMPLETED}, ilgili FOUND ilan {@code CLOSED},
 *       ilgili eşleşme(ler) {@code ACCEPTED} olur.</li>
 *   <li>Yalnızca {@code PENDING} eşleşmeler kabul edilir; yöneticinin {@code REJECTED} kararı,
 *       önceden {@code ACCEPTED} olmuş kayıtlar ve başka kullanıcının eşleşmeleri değiştirilmez.</li>
 *   <li>İlanın diğer {@code PENDING} eşleşmeleri aynı transaction içinde {@code EXPIRED} yapılır
 *       (commit-sonrası dispatcher'a bağımlı değildir).</li>
 *   <li>Aynı ilan için eşzamanlı ikinci teslim, ilan ve talep satır kilitleriyle engellenir.</li>
 *   <li>İlandaki diğer bekleyen/onaylı talepler tutarlılık için otomatik {@code REJECTED} yapılır.</li>
 * </ul>
 */
@Service
public class HandoverService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private static final String CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int CODE_LENGTH = 8;
    private static final int MAX_NOTES_LENGTH = 1000;

    private final OwnershipClaimRepository claimRepository;
    private final HandoverRepository handoverRepository;
    private final ItemReportRepository reportRepository;
    private final MatchSuggestionRepository matchRepository;
    private final ClaimAccessService accessService;
    private final ClaimResponseMapper mapper;
    private final CurrentUserService currentUserService;
    private final NotificationService notificationService;

    public HandoverService(OwnershipClaimRepository claimRepository,
                           HandoverRepository handoverRepository,
                           ItemReportRepository reportRepository,
                           MatchSuggestionRepository matchRepository,
                           ClaimAccessService accessService,
                           ClaimResponseMapper mapper,
                           CurrentUserService currentUserService,
                           NotificationService notificationService) {
        this.claimRepository = claimRepository;
        this.handoverRepository = handoverRepository;
        this.reportRepository = reportRepository;
        this.matchRepository = matchRepository;
        this.accessService = accessService;
        this.mapper = mapper;
        this.currentUserService = currentUserService;
        this.notificationService = notificationService;
    }

    @Transactional
    public AdminClaimDetailResponse completeHandover(Long claimId, String notes) {
        User manager = currentUserService.requireCurrentUser();
        // Kilit sırası her yerde: önce ilan, sonra talep. İlan kimliği entity yüklemeden
        // scalar projeksiyonla alınır; böylece kilitli okumalar DB'deki güncel durumu taze yükler.
        Long reportId = claimRepository.findReportIdForClaim(claimId)
                .orElseThrow(() -> ApiException.notFound("Sahiplik talebi bulunamadı."));
        ItemReport report = reportRepository.findForClaimUpdateById(reportId)
                .orElseThrow(() -> ApiException.notFound("İlan bulunamadı."));
        OwnershipClaim claim = claimRepository.findForUpdateById(claimId)
                .orElseThrow(() -> ApiException.notFound("Sahiplik talebi bulunamadı."));
        accessService.assertCanManageClaim(manager, claim);
        if (claim.getStatus() != ClaimStatus.APPROVED) {
            throw ApiException.conflict("Sahiplik doğrulaması tamamlanmadan teslim yapılamaz; "
                    + "yalnızca onaylanmış talepler teslim edilebilir.");
        }
        ClaimAccessService.assertNotOwnClaim(manager, claim);
        finish(claim, report, manager, notes);
        notificationService.notifyHandoverCompleted(claim);
        return mapper.toAdminDetail(claimRepository.findById(claimId).orElse(claim));
    }

    /**
     * Teslimi kaydeder, talebi tamamlar ve ilanı kapatır. Onaylı talep ve ilan çağıran tarafından kilitlenmiş,
     * {@code performer}'ın yetkisi doğrulanmış olmalıdır.
     */
    @Transactional
    public void finish(OwnershipClaim claim, ItemReport report, User performer, String notes) {
        if (handoverRepository.existsByClaimId(claim.getId())) {
            throw ApiException.conflict("Bu talep için teslim zaten tamamlanmış.");
        }
        String validatedNotes = validateNotes(notes);
        if (report.getStatus() != ReportStatus.PUBLISHED) {
            throw ApiException.conflict("İlan yayında olmadığı için teslim tamamlanamaz.");
        }
        Instant now = Instant.now();

        Handover handover = new Handover();
        handover.setClaim(claim);
        handover.setPerformedBy(performer);
        handover.setReceivedBy(claim.getClaimant());
        handover.setHandedOverAt(now);
        handover.setConfirmationCode(generateConfirmationCode());
        handover.setNotes(validatedNotes);
        handover.setStatus(HandoverStatus.COMPLETED);
        handoverRepository.saveAndFlush(handover);

        // Talebi tamamla, ilanı kapat.
        claim.setStatus(ClaimStatus.COMPLETED);
        report.setStatus(ReportStatus.CLOSED);

        // İlgili eşleşme(ler) yalnızca PENDING ise ACCEPTED olur; REJECTED/ACCEPTED kararları korunur.
        Set<Long> acceptedSuggestionIds = acceptRelatedSuggestions(claim, report);

        // Eşyasına kavuşan kişinin kayıp ilanı da yayından kalkar.
        closeClaimantsLostReport(claim, report);

        // İlanın ilgili olmayan diğer PENDING eşleşmeleri aynı transaction içinde EXPIRED yapılır.
        expireRemainingPendingSuggestions(report.getId(), acceptedSuggestionIds);

        // İlandaki diğer aktif talepler tutarlı biçimde reddedilir.
        rejectOtherClaims(report.getId(), claim.getId(), performer, now);

        flushWithConflictHandling();
    }

    /**
     * Teslim edilen ilanla ilişkili ve talebin sahibine ait {@code PENDING} eşleşmeleri ACCEPTED yapar.
     * {@code REJECTED}, {@code EXPIRED} veya başka kullanıcı/rapora ait eşleşmelere dokunulmaz.
     *
     * @return kabul edilen (veya zaten ACCEPTED olan ilgili) eşleşme kimlikleri
     */
    private Set<Long> acceptRelatedSuggestions(OwnershipClaim claim, ItemReport report) {
        Long claimantId = claim.getClaimant().getId();
        List<MatchSuggestion> candidates = new ArrayList<>();
        if (claim.getMatchSuggestion() != null) {
            candidates.add(claim.getMatchSuggestion());
        }
        candidates.addAll(matchRepository.findWithReportersByFoundReportId(report.getId()));

        Set<Long> seen = new HashSet<>();
        Set<Long> relatedSuggestionIds = new HashSet<>();
        for (MatchSuggestion suggestion : candidates) {
            if (suggestion.getId() == null || !seen.add(suggestion.getId())) {
                continue;
            }
            if (!isRelatedToClaim(suggestion, report.getId(), claimantId)) {
                continue;
            }
            relatedSuggestionIds.add(suggestion.getId());
            if (suggestion.getStatus() == MatchStatus.PENDING) {
                suggestion.setStatus(MatchStatus.ACCEPTED);
            }
            // Zaten ACCEPTED ise olduğu gibi kalır; REJECTED/EXPIRED yönetici/iş kuralı kararı korunur.
        }
        return relatedSuggestionIds;
    }

    /**
     * Teslim edilen eşyanın kayıp ilanını kapatır. Talebe bağlı eşleşme esas alınır; bağlı eşleşme yoksa ancak
     * tek bir aday varsa kapatılır. Birden fazla adayda hangisinin teslim edildiği bilinemeyeceği için
     * (ör. iki ayrı cüzdan) ilanlara dokunulmaz.
     */
    private void closeClaimantsLostReport(OwnershipClaim claim, ItemReport foundReport) {
        Long claimantId = claim.getClaimant().getId();
        List<MatchSuggestion> candidates = claim.getMatchSuggestion() != null
                ? List.of(claim.getMatchSuggestion())
                : matchRepository.findWithReportersByFoundReportId(foundReport.getId());
        List<ItemReport> lostReports = candidates.stream()
                .filter(suggestion -> suggestion.getStatus() == MatchStatus.ACCEPTED)
                .filter(suggestion -> isRelatedToClaim(suggestion, foundReport.getId(), claimantId))
                .map(MatchSuggestion::getLostReport)
                .filter(lost -> lost.getStatus() == ReportStatus.PUBLISHED)
                .toList();
        if (lostReports.size() != 1) {
            return;
        }
        ItemReport lost = lostReports.get(0);
        lost.setStatus(ReportStatus.CLOSED);
        for (MatchSuggestion other : matchRepository.findByLostReportIdAndStatus(lost.getId(), MatchStatus.PENDING)) {
            if (other.getStatus() == MatchStatus.PENDING) {
                other.setStatus(MatchStatus.EXPIRED);
            }
        }
    }

    /** Eşleşme bu ilan (foundReport) ile talebin sahibinin ilanına (lostReport) mı ait? */
    private static boolean isRelatedToClaim(MatchSuggestion suggestion, Long reportId, Long claimantId) {
        if (suggestion.getFoundReport() == null || !reportId.equals(suggestion.getFoundReport().getId())) {
            return false;
        }
        return suggestion.getLostReport() != null
                && suggestion.getLostReport().getReporter() != null
                && claimantId.equals(suggestion.getLostReport().getReporter().getId());
    }

    private void expireRemainingPendingSuggestions(Long reportId, Set<Long> handledSuggestionIds) {
        List<MatchSuggestion> pending = matchRepository.findByFoundReportIdAndStatus(reportId, MatchStatus.PENDING);
        for (MatchSuggestion suggestion : pending) {
            if (suggestion.getStatus() == MatchStatus.PENDING
                    && !handledSuggestionIds.contains(suggestion.getId())) {
                suggestion.setStatus(MatchStatus.EXPIRED);
            }
        }
    }

    private void rejectOtherClaims(Long reportId, Long completedClaimId, User manager, Instant decidedAt) {
        for (OwnershipClaim other : claimRepository.findByItemReportId(reportId)) {
            if (other.getId().equals(completedClaimId)) {
                continue;
            }
            if (other.getStatus() == ClaimStatus.PENDING || other.getStatus() == ClaimStatus.APPROVED) {
                other.setStatus(ClaimStatus.REJECTED);
                other.setDecidedBy(manager);
                other.setDecidedAt(decidedAt);
                other.setDecisionNote("İlan başka bir talep sahibine teslim edildiği için otomatik reddedildi.");
                // Teslim nedeniyle otomatik reddedilen talebin sahibine güvenli CLAIM_REJECTED bildirimi.
                notificationService.notifyClaimAutoRejected(other, true);
            }
        }
    }

    private void flushWithConflictHandling() {
        try {
            claimRepository.flush();
        } catch (OptimisticLockingFailureException | OptimisticLockException e) {
            throw ApiException.conflict("Talep veya eşleşme eşzamanlı olarak güncellendi; lütfen tekrar deneyin.");
        }
    }

    private static String validateNotes(String notes) {
        if (notes == null) {
            return null;
        }
        String trimmed = notes.trim();
        if (trimmed.length() > MAX_NOTES_LENGTH) {
            throw ApiException.badRequest("Teslim notu en fazla " + MAX_NOTES_LENGTH + " karakter olabilir.");
        }
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String generateConfirmationCode() {
        StringBuilder code = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            code.append(CODE_ALPHABET.charAt(SECURE_RANDOM.nextInt(CODE_ALPHABET.length())));
        }
        return code.toString();
    }
}
