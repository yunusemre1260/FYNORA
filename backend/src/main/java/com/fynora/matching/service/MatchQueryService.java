package com.fynora.matching.service;

import com.fynora.common.exception.ApiException;
import com.fynora.institution.service.InstitutionAccessService;
import com.fynora.matching.dto.AdminMatchResponse;
import com.fynora.matching.dto.AdminMatchResponse.MatchReportBrief;
import com.fynora.matching.dto.MatchDetailResponse;
import com.fynora.matching.dto.MatchSummaryResponse;
import com.fynora.matching.dto.ScoreBreakdownItem;
import com.fynora.matching.entity.MatchSuggestion;
import com.fynora.matching.entity.MatchSuggestion.MatchStatus;
import com.fynora.matching.repository.MatchSuggestionRepository;
import com.fynora.report.dto.PhotoResponse;
import com.fynora.report.dto.ReportDetailResponse;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.report.repository.ReportPhotoRepository;
import com.fynora.security.CurrentUserService;
import com.fynora.user.entity.User;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Eşleşme önerilerinin yetkilendirilmiş okuma ve yönetici karar (ret) işlemleri.
 */
@Service
public class MatchQueryService {

    static final int MAX_PAGE_SIZE = 100;
    static final Set<String> SORTABLE_FIELDS = Set.of("id", "createdAt", "updatedAt", "similarityScore", "status");

    private final MatchSuggestionRepository matchRepository;
    private final ItemReportRepository reportRepository;
    private final ReportPhotoRepository photoRepository;
    private final InstitutionAccessService accessService;
    private final CurrentUserService currentUserService;

    public MatchQueryService(MatchSuggestionRepository matchRepository,
                             ItemReportRepository reportRepository,
                             ReportPhotoRepository photoRepository,
                             InstitutionAccessService accessService,
                             CurrentUserService currentUserService) {
        this.matchRepository = matchRepository;
        this.reportRepository = reportRepository;
        this.photoRepository = photoRepository;
        this.accessService = accessService;
        this.currentUserService = currentUserService;
    }

    // --- Kullanıcı (ilan sahibi) uçları ---

    @Transactional(readOnly = true)
    public List<MatchSummaryResponse> listForMyReport(Long reportId) {
        User user = currentUserService.requireCurrentUser();
        ItemReport report = findReport(reportId);
        requireOwner(report, user);
        return matchRepository.findByLostReportIdOrFoundReportIdOrderBySimilarityScoreDesc(reportId, reportId)
                .stream()
                .filter(this::visibleToOwner)
                .map(suggestion -> toSummary(suggestion, report))
                .toList();
    }

    @Transactional(readOnly = true)
    public MatchDetailResponse getMyMatchDetail(Long reportId, Long matchId) {
        User user = currentUserService.requireCurrentUser();
        ItemReport report = findReport(reportId);
        requireOwner(report, user);
        MatchSuggestion suggestion = matchRepository.findById(matchId)
                .orElseThrow(() -> ApiException.notFound("Eşleşme bulunamadı."));
        boolean involvesReport = suggestion.getLostReport().getId().equals(reportId)
                || suggestion.getFoundReport().getId().equals(reportId);
        if (!involvesReport || !visibleToOwner(suggestion)) {
            throw ApiException.notFound("Eşleşme bulunamadı.");
        }
        ItemReport counter = suggestion.getLostReport().getId().equals(reportId)
                ? suggestion.getFoundReport()
                : suggestion.getLostReport();
        List<PhotoResponse> photos = photoRepository.findByItemReportIdOrderByDisplayOrderAsc(counter.getId())
                .stream().map(PhotoResponse::of).toList();
        return new MatchDetailResponse(
                toSummary(suggestion, report),
                ReportDetailResponse.of(counter, photos),
                ownerVisibleBreakdown(suggestion));
    }

    /**
     * İlan sahibine ayırt edici özellik puanı gösterilmez: kendi ilanını değiştirip puanı izleyerek
     * karşı ilanın gizli özelliklerini tahmin etmesi engellenir.
     */
    private static List<ScoreBreakdownItem> ownerVisibleBreakdown(MatchSuggestion suggestion) {
        return ScoreBreakdownItem.parse(suggestion.getScoreBreakdown()).stream()
                .filter(item -> !MatchScoringService.Criterion.DISTINGUISHING_FEATURES.name().equals(item.criterion()))
                .toList();
    }

    // --- Yönetim uçları ---

    @Transactional(readOnly = true)
    public Page<AdminMatchResponse> listForAdmin(MatchStatus status, Long institutionId, Pageable pageable) {
        User user = currentUserService.requireCurrentUser();
        Pageable sanitized = sanitize(pageable);
        List<Long> scopeIds = resolveScope(user, institutionId);
        final List<Long> scope = scopeIds;

        Specification<MatchSuggestion> specification = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            if (scope != null) {
                Join<MatchSuggestion, ItemReport> lost = root.join("lostReport", JoinType.LEFT);
                Join<MatchSuggestion, ItemReport> found = root.join("foundReport", JoinType.LEFT);
                predicates.add(cb.or(
                        lost.get("institution").get("id").in(scope),
                        found.get("institution").get("id").in(scope)));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        return matchRepository.findAll(specification, sanitized).map(this::toAdminResponse);
    }

    @Transactional(readOnly = true)
    public AdminMatchResponse getAdminDetail(Long matchId) {
        User user = currentUserService.requireCurrentUser();
        MatchSuggestion suggestion = findSuggestion(matchId);
        assertCanManage(user, suggestion);
        return toAdminResponse(suggestion);
    }

    @Transactional
    public AdminMatchResponse dismiss(Long matchId, String note) {
        User user = currentUserService.requireCurrentUser();
        // Satır kilidi: eşzamanlı dismiss çağrıları sıraya girer; otomatik eşleştirme
        // güncellemesi de bu kilit bırakılana kadar bekler ve iyimser kilit çakışmasıyla
        // güncel REJECTED durumunu okur (lost update olmaz).
        MatchSuggestion suggestion = matchRepository.findForUpdateById(matchId)
                .orElseThrow(() -> ApiException.notFound("Eşleşme bulunamadı."));
        assertCanManage(user, suggestion);
        if (suggestion.getStatus() != MatchStatus.PENDING) {
            throw ApiException.conflict("Yalnızca bekleyen eşleşme önerileri reddedilebilir.");
        }
        String validatedNote = validateDecisionNote(note);
        suggestion.setStatus(MatchStatus.REJECTED);
        suggestion.setDecidedBy(user);
        suggestion.setDecidedAt(Instant.now());
        suggestion.setDecisionNote(validatedNote);
        try {
            matchRepository.flush();
        } catch (OptimisticLockingFailureException | OptimisticLockException e) {
            // Savunma amaçlı: satır kilidi normalde bunu engeller; yine de olursa 409 döner.
            throw ApiException.conflict("Eşleşme önerisi eşzamanlı olarak güncellendi; lütfen tekrar deneyin.");
        }
        return toAdminResponse(suggestion);
    }

    // --- Yetkilendirme ---

    /**
     * SUPER_ADMIN için isteğe bağlı kurum filtresi kullanılabilir (null = tümü).
     * INSTITUTION_MANAGER için kapsam daima yönettiği kurumlarla sınırlanır; kapsam dışı
     * kurum parametresi genişletme girişimi 403 ile reddedilir.
     */
    private List<Long> resolveScope(User user, Long institutionId) {
        if (CurrentUserService.isSuperAdmin(user)) {
            return institutionId != null ? List.of(institutionId) : null;
        }
        List<Long> managed = accessService.managedInstitutionIds(user.getId());
        if (managed.isEmpty()) {
            throw ApiException.forbidden("Eşleşme yönetimi için kurum yöneticisi yetkiniz yok.");
        }
        if (institutionId != null && !managed.contains(institutionId)) {
            throw ApiException.forbidden("Bu kurum kapsamı dışındadır.");
        }
        return institutionId != null ? List.of(institutionId) : managed;
    }

    private void assertCanManage(User user, MatchSuggestion suggestion) {
        if (CurrentUserService.isSuperAdmin(user)) {
            return;
        }
        boolean canManage = accessService.canManageReport(user, suggestion.getLostReport())
                || accessService.canManageReport(user, suggestion.getFoundReport());
        if (!canManage) {
            throw ApiException.forbidden("Bu eşleşme üzerinde yönetim yetkiniz yok.");
        }
    }

    private static void requireOwner(ItemReport report, User user) {
        if (report.getReporter() == null || !report.getReporter().getId().equals(user.getId())) {
            throw ApiException.forbidden("Bu ilanın eşleşmelerine erişim yetkiniz yok.");
        }
    }

    private boolean visibleToOwner(MatchSuggestion suggestion) {
        return suggestion.getStatus() == MatchStatus.PENDING || suggestion.getStatus() == MatchStatus.ACCEPTED;
    }

    // --- Dönüşüm yardımcıları ---

    private ItemReport findReport(Long reportId) {
        return reportRepository.findById(reportId).orElseThrow(() -> ApiException.notFound("İlan bulunamadı."));
    }

    private MatchSuggestion findSuggestion(Long matchId) {
        return matchRepository.findById(matchId).orElseThrow(() -> ApiException.notFound("Eşleşme bulunamadı."));
    }

    private MatchSummaryResponse toSummary(MatchSuggestion suggestion, ItemReport ownReport) {
        ItemReport counter = suggestion.getLostReport().getId().equals(ownReport.getId())
                ? suggestion.getFoundReport()
                : suggestion.getLostReport();
        BigDecimal similarity = suggestion.getSimilarityScore() != null
                ? suggestion.getSimilarityScore() : BigDecimal.ZERO;
        int percent = (int) Math.round(similarity.doubleValue() * 100);
        return new MatchSummaryResponse(
                suggestion.getId(),
                ownReport.getId(),
                ownReport.getTitle(),
                ownReport.getType(),
                counter.getId(),
                counter.getTitle(),
                counter.getType(),
                similarity,
                percent,
                confidenceLabel(percent),
                suggestion.getStatus(),
                suggestion.getCreatedAt());
    }

    private AdminMatchResponse toAdminResponse(MatchSuggestion suggestion) {
        BigDecimal similarity = suggestion.getSimilarityScore() != null
                ? suggestion.getSimilarityScore() : BigDecimal.ZERO;
        int percent = (int) Math.round(similarity.doubleValue() * 100);
        return new AdminMatchResponse(
                suggestion.getId(),
                suggestion.getStatus(),
                similarity,
                percent,
                suggestion.getScoreBreakdown(),
                ScoreBreakdownItem.parse(suggestion.getScoreBreakdown()),
                toBrief(suggestion.getLostReport()),
                toBrief(suggestion.getFoundReport()),
                suggestion.getDecidedBy() != null ? suggestion.getDecidedBy().getId() : null,
                suggestion.getDecidedAt(),
                suggestion.getDecisionNote(),
                suggestion.getCreatedAt(),
                suggestion.getUpdatedAt());
    }

    private static MatchReportBrief toBrief(ItemReport report) {
        return new MatchReportBrief(
                report.getId(),
                report.getTitle(),
                report.getType(),
                report.getStatus(),
                report.getCategory() != null ? report.getCategory().getId() : null,
                report.getCategory() != null ? report.getCategory().getName() : null,
                report.getInstitution() != null ? report.getInstitution().getId() : null,
                report.getInstitution() != null ? report.getInstitution().getName() : null,
                report.getReporter() != null ? report.getReporter().getId() : null,
                report.getLocation(),
                report.getIncidentAt());
    }

    private static String confidenceLabel(int percent) {
        if (percent >= 80) {
            return "HIGH";
        }
        if (percent >= 65) {
            return "MEDIUM";
        }
        return "LOW";
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** Servis katmanında da uygulanan karar notu doğrulaması (controller dışından çağrılara karşı). */
    static final int MAX_DECISION_NOTE_LENGTH = 1000;

    private static String validateDecisionNote(String note) {
        if (note == null) {
            return null;
        }
        String trimmed = note.trim();
        if (trimmed.length() > MAX_DECISION_NOTE_LENGTH) {
            throw ApiException.badRequest(
                    "Karar notu en fazla " + MAX_DECISION_NOTE_LENGTH + " karakter olabilir.");
        }
        return trimmed.isEmpty() ? null : trimmed;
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
