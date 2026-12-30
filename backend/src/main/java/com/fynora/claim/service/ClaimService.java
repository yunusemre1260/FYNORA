package com.fynora.claim.service;

import com.fynora.report.service.ListingRules;
import com.fynora.claim.repository.DirectHandoverRepository;
import com.fynora.claim.entity.DirectHandover;
import com.fynora.claim.dto.AdminClaimDetailResponse;
import com.fynora.claim.dto.AdminClaimSummaryResponse;
import com.fynora.claim.dto.ClaimCreateRequest;
import com.fynora.claim.dto.ClaimEvidenceTextRequest;
import com.fynora.claim.dto.ClaimSummaryResponse;
import com.fynora.claim.dto.MyClaimDetailResponse;
import com.fynora.claim.entity.ClaimEvidence;
import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.claim.repository.ClaimEvidenceRepository;
import com.fynora.claim.repository.OwnershipClaimRepository;
import com.fynora.common.exception.ApiException;
import com.fynora.matching.entity.MatchSuggestion;
import com.fynora.matching.entity.MatchSuggestion.MatchStatus;
import com.fynora.matching.repository.MatchSuggestionRepository;
import com.fynora.notification.service.NotificationService;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.security.CurrentUserService;
import com.fynora.user.entity.User;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sahiplik talebi yaşam döngüsü:
 * <pre>
 *   (oluşturma) ─▶ PENDING ──onay (yönetici)──▶ APPROVED ──teslim (yönetici)──▶ COMPLETED
 *                    ├──ret (yönetici)──▶ REJECTED
 *                    └──iptal (sahibi)──▶ CANCELLED
 *   APPROVED ──iptal (sahibi)──▶ CANCELLED
 *   APPROVED ──onayı geri alma (yönetici)──▶ REJECTED
 * </pre>
 * Otomatik eşleşme puanı sahiplik kanıtı değildir; onay ve teslim daima yetkili yönetici tarafından yapılır.
 */
@Service
public class ClaimService {

    static final int MAX_EVIDENCES = 5;
    /** Onay sırasında otomatik reddedilen taleplerin notu; onay düşerse bu talepler yeniden incelemeye alınır. */
    static final String AUTO_REJECT_NOTE = "Başka bir sahiplik talebi onaylandığı için otomatik reddedildi.";
    static final int MAX_DECISION_NOTE_LENGTH = 1000;
    static final int MAX_PAGE_SIZE = 100;
    static final Set<String> SORTABLE_FIELDS =
            Set.of("id", "createdAt", "updatedAt", "status", "decidedAt");

    private final OwnershipClaimRepository claimRepository;
    private final ClaimEvidenceRepository evidenceRepository;
    private final ItemReportRepository reportRepository;
    private final MatchSuggestionRepository matchRepository;
    private final ClaimAccessService accessService;
    private final ClaimResponseMapper mapper;
    private final CurrentUserService currentUserService;
    private final NotificationService notificationService;
    private final DirectHandoverRepository directRepository;
    private final ListingRules listingRules;

    public ClaimService(OwnershipClaimRepository claimRepository,
                        ClaimEvidenceRepository evidenceRepository,
                        ItemReportRepository reportRepository,
                        MatchSuggestionRepository matchRepository,
                        ClaimAccessService accessService,
                        ClaimResponseMapper mapper,
                        CurrentUserService currentUserService,
                        NotificationService notificationService,
                        DirectHandoverRepository directRepository,
                        ListingRules listingRules) {
        this.claimRepository = claimRepository;
        this.evidenceRepository = evidenceRepository;
        this.reportRepository = reportRepository;
        this.matchRepository = matchRepository;
        this.accessService = accessService;
        this.mapper = mapper;
        this.currentUserService = currentUserService;
        this.notificationService = notificationService;
        this.directRepository = directRepository;
        this.listingRules = listingRules;
    }

    // --- Talep sahibi işlemleri ---

    @Transactional
    public MyClaimDetailResponse create(ClaimCreateRequest request) {
        User claimant = currentUserService.requireCurrentUser();
        String justification = requireText("Sahiplik açıklaması", request.justification(), 4000);
        String verificationDetails = requireText("Doğrulama bilgileri", request.verificationDetails(), 4000);
        List<ClaimEvidenceTextRequest> evidenceRequests =
                request.evidences() != null ? request.evidences() : List.of();
        if (evidenceRequests.size() > MAX_EVIDENCES) {
            throw ApiException.badRequest("En fazla " + MAX_EVIDENCES + " metin kanıtı eklenebilir.");
        }
        List<String> evidenceDescriptions = new ArrayList<>();
        for (ClaimEvidenceTextRequest evidenceRequest : evidenceRequests) {
            evidenceDescriptions.add(requireText("Kanıt açıklaması", evidenceRequest.description(), 1000));
        }
        // İlan satırı kilitlenir: talep oluşturma, onay ve teslim ile serileşir.
        ItemReport report = reportRepository.findForClaimUpdateById(request.itemReportId())
                .orElseThrow(() -> ApiException.notFound("İlan bulunamadı."));
        if (report.getType() != ReportType.FOUND) {
            throw ApiException.badRequest("Sahiplik talebi yalnızca buluntu (FOUND) ilanları için oluşturulabilir.");
        }
        if (report.getStatus() != ReportStatus.PUBLISHED) {
            throw ApiException.conflict("Yalnızca yayındaki ilanlar için sahiplik talebi oluşturulabilir.");
        }
        if (report.getReporter() != null && report.getReporter().getId().equals(claimant.getId())) {
            throw ApiException.conflict("Kendi ilanınıza sahiplik talebi oluşturamazsınız.");
        }
        if (report.isDirectHandover()) {
            // Cevabı başka bir kullanıcı okuyacağı için hesap doğrulanmış olmalı ve iletişim bilgisi içermemelidir.
            listingRules.assertVerified(claimant);
            DirectClaimService.assertNoContact(justification, verificationDetails);
            if (!evidenceDescriptions.isEmpty()) {
                throw ApiException.badRequest("Bu ilanda kanıt eklenmez; gizli soruyu cevaplamanız yeterlidir.");
            }
        }
        claimRepository.findByClaimantIdAndItemReportId(claimant.getId(), report.getId()).ifPresent(existing -> {
            if (existing.getStatus() == ClaimStatus.PENDING || existing.getStatus() == ClaimStatus.APPROVED) {
                throw ApiException.conflict("Bu ilan için zaten aktif bir sahiplik talebiniz bulunuyor.");
            }
            throw ApiException.conflict("Bu ilan için daha önce sahiplik talebi oluşturdunuz; yeniden talep oluşturulamaz.");
        });
        MatchSuggestion suggestion = resolveSuggestion(request.matchSuggestionId(), report, claimant);

        OwnershipClaim claim = new OwnershipClaim();
        claim.setClaimant(claimant);
        claim.setItemReport(report);
        claim.setInstitution(report.getInstitution());
        claim.setMatchSuggestion(suggestion);
        claim.setJustification(justification);
        claim.setVerificationDetails(verificationDetails);
        claim.setStatus(ClaimStatus.PENDING);
        OwnershipClaim saved = claimRepository.saveAndFlush(claim);

        for (String evidenceDescription : evidenceDescriptions) {
            ClaimEvidence evidence = new ClaimEvidence();
            evidence.setClaim(saved);
            evidence.setDescription(evidenceDescription);
            evidenceRepository.save(evidence);
        }
        evidenceRepository.flush();
        notificationService.notifyClaimCreated(saved);
        return mapper.toMyDetail(saved);
    }

    @Transactional(readOnly = true)
    public Page<ClaimSummaryResponse> listMy(Pageable pageable) {
        User user = currentUserService.requireCurrentUser();
        return claimRepository.findByClaimantId(user.getId(), sanitize(pageable)).map(ClaimSummaryResponse::of);
    }

    @Transactional(readOnly = true)
    public MyClaimDetailResponse getMyClaim(Long claimId) {
        User user = currentUserService.requireCurrentUser();
        OwnershipClaim claim = claimRepository.findById(claimId)
                .orElseThrow(() -> ApiException.notFound("Sahiplik talebi bulunamadı."));
        requireClaimant(claim, user);
        return mapper.toMyDetail(claim);
    }

    /** Talep sahibi kendi PENDING veya APPROVED talebini iptal edebilir. */
    @Transactional
    public MyClaimDetailResponse cancel(Long claimId) {
        User user = currentUserService.requireCurrentUser();
        // Kilit sırası onay/teslim ile aynıdır: önce ilan, sonra talep.
        claimRepository.findReportIdForClaim(claimId).ifPresent(reportRepository::findForClaimUpdateById);
        OwnershipClaim claim = claimRepository.findForUpdateById(claimId)
                .orElseThrow(() -> ApiException.notFound("Sahiplik talebi bulunamadı."));
        requireClaimant(claim, user);
        if (claim.getStatus() != ClaimStatus.PENDING && claim.getStatus() != ClaimStatus.APPROVED) {
            throw ApiException.conflict("Yalnızca bekleyen veya onaylanmış talepler iptal edilebilir.");
        }
        if (claim.getStatus() == ClaimStatus.APPROVED) {
            reopenAutoRejectedClaims(claim);
        }
        claim.setStatus(ClaimStatus.CANCELLED);
        flushWithConflictHandling();
        notificationService.notifyClaimCancelled(claim);
        OwnershipClaim refreshed = claimRepository.findById(claimId).orElse(claim);
        return mapper.toMyDetail(refreshed);
    }

    // --- Yönetim işlemleri ---

    @Transactional(readOnly = true)
    public Page<AdminClaimSummaryResponse> listForAdmin(ClaimStatus status, Long institutionId, Long reportId,
                                                       Pageable pageable) {
        User user = currentUserService.requireCurrentUser();
        Pageable sanitized = sanitize(pageable);
        List<Long> scopeIds = accessService.resolveScope(user, institutionId);
        final List<Long> scope = scopeIds;

        Specification<OwnershipClaim> specification = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (reportId != null) {
                predicates.add(cb.equal(root.get("itemReport").get("id"), reportId));
            }
            if (scope != null) {
                Join<OwnershipClaim, ItemReport> report = root.join("itemReport", JoinType.INNER);
                predicates.add(report.get("institution").get("id").in(scope));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        return claimRepository.findAll(specification, sanitized).map(AdminClaimSummaryResponse::of);
    }

    @Transactional(readOnly = true)
    public AdminClaimDetailResponse getAdminDetail(Long claimId) {
        User user = currentUserService.requireCurrentUser();
        OwnershipClaim claim = claimRepository.findById(claimId)
                .orElseThrow(() -> ApiException.notFound("Sahiplik talebi bulunamadı."));
        accessService.assertCanManageClaim(user, claim);
        return mapper.toAdminDetail(claim);
    }

    /**
     * Talebi onaylar. Aynı ilan için ikinci bir onay engellenir; ilanın diğer bekleyen talepleri
     * tutarlılık için otomatik reddedilir.
     *
     * <p>Kilit sırası her yerde aynıdır: önce ilan satırı, sonra talep satırı. Böylece aynı ilan
     * üzerindeki eşzamanlı onay/teslim işlemleri serileşir ve birbirlerinin diğer talep satırlarını
     * güncellemesinden doğacak kilit döngüsü (deadlock) oluşmaz.</p>
     */
    @Transactional
    public AdminClaimDetailResponse approve(Long claimId, String note) {
        User manager = currentUserService.requireCurrentUser();
        // Kilit öncesi yalnızca scalar projeksiyon okunur; OwnershipClaim persistence context'e
        // eski haliyle yüklenmez. Böylece kilitli okuma DB'deki güncel durumu taze yükler.
        Long reportId = claimRepository.findReportIdForClaim(claimId)
                .orElseThrow(() -> ApiException.notFound("Sahiplik talebi bulunamadı."));
        ItemReport report = reportRepository.findForClaimUpdateById(reportId)
                .orElseThrow(() -> ApiException.notFound("İlan bulunamadı."));
        OwnershipClaim claim = claimRepository.findForUpdateById(claimId)
                .orElseThrow(() -> ApiException.notFound("Sahiplik talebi bulunamadı."));
        accessService.assertCanManageClaim(manager, claim);
        applyApproval(report, claim, manager, note);
        return mapper.toAdminDetail(claimRepository.findById(claimId).orElse(claim));
    }

    @Transactional
    public AdminClaimDetailResponse reject(Long claimId, String note) {
        User manager = currentUserService.requireCurrentUser();
        OwnershipClaim claim = claimRepository.findForUpdateById(claimId)
                .orElseThrow(() -> ApiException.notFound("Sahiplik talebi bulunamadı."));
        accessService.assertCanManageClaim(manager, claim);
        applyRejection(claim, manager, note);
        return mapper.toAdminDetail(claimRepository.findById(claimId).orElse(claim));
    }

    /**
     * Teslim edilmemiş onayı geri alır (ör. sahibi gelmedi veya onay hatalıydı). Talep REJECTED olur;
     * bu onay yüzünden otomatik reddedilen diğer talepler yeniden incelemeye döner.
     */
    @Transactional
    public AdminClaimDetailResponse revokeApproval(Long claimId, String note) {
        User manager = currentUserService.requireCurrentUser();
        Long reportId = claimRepository.findReportIdForClaim(claimId)
                .orElseThrow(() -> ApiException.notFound("Sahiplik talebi bulunamadı."));
        reportRepository.findForClaimUpdateById(reportId)
                .orElseThrow(() -> ApiException.notFound("İlan bulunamadı."));
        OwnershipClaim claim = claimRepository.findForUpdateById(claimId)
                .orElseThrow(() -> ApiException.notFound("Sahiplik talebi bulunamadı."));
        accessService.assertCanManageClaim(manager, claim);
        applyRevocation(claim, manager, note);
        return mapper.toAdminDetail(claimRepository.findById(claimId).orElse(claim));
    }

    // --- Yardımcılar ---

    /** Onayın ortak bölümü: yönetici veya (elden teslimde) eşyayı bulan kişi. İlan ve talep kilitli olmalıdır. */
    void applyApproval(ItemReport report, OwnershipClaim claim, User decider, String note) {
        if (claim.getStatus() != ClaimStatus.PENDING) {
            throw ApiException.conflict("Yalnızca bekleyen talepler onaylanabilir.");
        }
        ClaimAccessService.assertNotOwnClaim(decider, claim);
        String validatedNote = validateNote(note);
        if (report.getStatus() != ReportStatus.PUBLISHED) {
            throw ApiException.conflict("İlan yayında olmadığı için talep onaylanamaz.");
        }
        if (claimRepository.existsByItemReportIdAndStatus(report.getId(), ClaimStatus.APPROVED)
                || claimRepository.existsByItemReportIdAndStatus(report.getId(), ClaimStatus.COMPLETED)) {
            throw ApiException.conflict("Bu ilan için zaten onaylanmış bir sahiplik talebi bulunuyor.");
        }
        Instant now = Instant.now();
        claim.setStatus(ClaimStatus.APPROVED);
        claim.setDecidedBy(decider);
        claim.setDecidedAt(now);
        claim.setDecisionNote(validatedNote);
        rejectOtherActiveClaims(report.getId(), claim.getId(), decider, now, AUTO_REJECT_NOTE);
        flushWithConflictHandling();
        notificationService.notifyClaimApproved(claim);
    }

    void applyRejection(OwnershipClaim claim, User decider, String note) {
        if (claim.getStatus() != ClaimStatus.PENDING) {
            throw ApiException.conflict("Yalnızca bekleyen talepler reddedilebilir.");
        }
        String validatedNote = validateNote(note);
        claim.setStatus(ClaimStatus.REJECTED);
        claim.setDecidedBy(decider);
        claim.setDecidedAt(Instant.now());
        claim.setDecisionNote(validatedNote);
        flushWithConflictHandling();
        notificationService.notifyClaimRejected(claim);
    }

    void applyRevocation(OwnershipClaim claim, User decider, String note) {
        if (claim.getStatus() != ClaimStatus.APPROVED) {
            throw ApiException.conflict("Yalnızca onaylanmış ve teslim edilmemiş taleplerin onayı geri alınabilir.");
        }
        String validatedNote = validateNote(note);
        reopenAutoRejectedClaims(claim);
        claim.setStatus(ClaimStatus.REJECTED);
        claim.setDecidedBy(decider);
        claim.setDecidedAt(Instant.now());
        claim.setDecisionNote(validatedNote);
        flushWithConflictHandling();
        notificationService.notifyClaimRejected(claim);
    }

    /** Onayı düşen talebin buluşmasını siler; onun yüzünden otomatik reddedilmiş talepleri yeniden PENDING yapar. */
    private void reopenAutoRejectedClaims(OwnershipClaim approvedClaim) {
        directRepository.findByClaimId(approvedClaim.getId()).ifPresent(DirectHandover::clearMeeting);
        for (OwnershipClaim other : claimRepository.findByItemReportId(approvedClaim.getItemReport().getId())) {
            if (!other.getId().equals(approvedClaim.getId())
                    && other.getStatus() == ClaimStatus.REJECTED
                    && AUTO_REJECT_NOTE.equals(other.getDecisionNote())) {
                other.setStatus(ClaimStatus.PENDING);
                other.setDecidedBy(null);
                other.setDecidedAt(null);
                other.setDecisionNote(null);
            }
        }
    }

    /** Teslim servisi ile paylaşılan: ilandaki diğer PENDING/APPROVED talepleri REJECTED yapar. */
    void rejectOtherActiveClaims(Long reportId, Long keepClaimId, User manager, Instant decidedAt, String note) {
        for (OwnershipClaim other : claimRepository.findByItemReportId(reportId)) {
            if (other.getId().equals(keepClaimId)) {
                continue;
            }
            if (other.getStatus() == ClaimStatus.PENDING || other.getStatus() == ClaimStatus.APPROVED) {
                other.setStatus(ClaimStatus.REJECTED);
                other.setDecidedBy(manager);
                other.setDecidedAt(decidedAt);
                other.setDecisionNote(note);
                // Otomatik reddedilen talebin sahibine güvenli, sabit içerikli CLAIM_REJECTED bildirimi
                // (aynı transaction içinde; ana işlem rollback olursa bu bildirim de geri alınır).
                notificationService.notifyClaimAutoRejected(other, false);
            }
        }
    }

    private MatchSuggestion resolveSuggestion(Long matchSuggestionId, ItemReport report, User claimant) {
        if (matchSuggestionId == null) {
            return findOwnSuggestion(report, claimant);
        }
        MatchSuggestion suggestion = matchRepository.findById(matchSuggestionId)
                .orElseThrow(() -> ApiException.badRequest("Belirtilen eşleşme önerisi bulunamadı."));
        boolean involvesClaimantsLostReport = suggestion.getFoundReport().getId().equals(report.getId())
                && suggestion.getLostReport().getReporter() != null
                && suggestion.getLostReport().getReporter().getId().equals(claimant.getId());
        boolean usable = suggestion.getStatus() == MatchStatus.PENDING
                || suggestion.getStatus() == MatchStatus.ACCEPTED;
        if (!involvesClaimantsLostReport || !usable) {
            throw ApiException.badRequest("Belirtilen eşleşme önerisi bu talep için geçerli değil.");
        }
        return suggestion;
    }

    /**
     * İlan sayfasından açılan talepte eşleşme kimliği gelmez. Talep sahibinin kendi kayıp ilanıyla bu ilan
     * eşleşmişse en yüksek puanlısı bağlanır; böylece yönetici benzerliği görür. Eşleşme yoksa null döner.
     */
    private MatchSuggestion findOwnSuggestion(ItemReport report, User claimant) {
        return matchRepository.findWithReportersByFoundReportId(report.getId()).stream()
                .filter(suggestion -> suggestion.getStatus() == MatchStatus.PENDING
                        || suggestion.getStatus() == MatchStatus.ACCEPTED)
                .filter(suggestion -> suggestion.getLostReport().getReporter() != null
                        && suggestion.getLostReport().getReporter().getId().equals(claimant.getId()))
                .max(Comparator.comparing(MatchSuggestion::getSimilarityScore))
                .orElse(null);
    }

    private static void requireClaimant(OwnershipClaim claim, User user) {
        if (claim.getClaimant() == null || !claim.getClaimant().getId().equals(user.getId())) {
            throw ApiException.forbidden("Bu sahiplik talebine erişim yetkiniz yok.");
        }
    }

    private static String validateNote(String note) {
        if (note == null) {
            return null;
        }
        String trimmed = note.trim();
        if (trimmed.length() > MAX_DECISION_NOTE_LENGTH) {
            throw ApiException.badRequest("Karar notu en fazla " + MAX_DECISION_NOTE_LENGTH + " karakter olabilir.");
        }
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** Servis katmanı metin doğrulaması: trim, boşluk ve uzunluk kontrolü (controller Bean Validation'ın yedeği). */
    static String requireText(String fieldName, String value, int maxLength) {
        if (value == null || value.isBlank()) {
            throw ApiException.badRequest(fieldName + " boş bırakılamaz.");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw ApiException.badRequest(fieldName + " en fazla " + maxLength + " karakter olabilir.");
        }
        return trimmed;
    }

    /**
     * İyimser kilit çakışması (ör. eşzamanlı kullanıcı iptali ile yönetici onayı) terminal durumu
     * ezmeden 409 Conflict olarak raporlanır; transaction rollback olur.
     */
    private void flushWithConflictHandling() {
        try {
            claimRepository.flush();
        } catch (OptimisticLockingFailureException | OptimisticLockException e) {
            throw ApiException.conflict("Talep eşzamanlı olarak güncellendi; lütfen tekrar deneyin.");
        }
    }

    private static Pageable sanitize(Pageable pageable) {
        int page = Math.max(pageable.getPageNumber(), 0);
        int size = pageable.getPageSize() <= 0 ? 20 : Math.min(pageable.getPageSize(), MAX_PAGE_SIZE);
        Sort sort = Sort.unsorted();
        for (Sort.Order order : pageable.getSort()) {
            if (!SORTABLE_FIELDS.contains(order.getProperty())) {
                throw ApiException.badRequest("Geçersiz sıralama alanı: " + order.getProperty());
            }
            sort = sort.and(Sort.by(order.getDirection(), order.getProperty()));
        }
        if (sort.isUnsorted()) {
            sort = Sort.by(Sort.Direction.DESC, "createdAt");
        }
        return PageRequest.of(page, size, sort);
    }
}
