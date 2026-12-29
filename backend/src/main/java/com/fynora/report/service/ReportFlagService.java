package com.fynora.report.service;

import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.claim.repository.OwnershipClaimRepository;
import com.fynora.common.exception.ApiException;
import com.fynora.institution.service.InstitutionAccessService;
import com.fynora.matching.service.MatchDispatcher;
import com.fynora.notification.service.NotificationService;
import com.fynora.report.dto.ReportFlagDtos.FlagResponse;
import com.fynora.report.dto.ReportFlagDtos.FlaggedReportResponse;
import com.fynora.report.dto.ReportSummaryResponse;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ReportFlag;
import com.fynora.report.entity.ReportFlag.FlagReason;
import com.fynora.report.entity.ReportFlag.FlagStatus;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.report.repository.ReportFlagRepository;
import com.fynora.report.repository.ReportFlagRepository.FlaggedRow;
import com.fynora.security.CurrentUserService;
import com.fynora.user.entity.User;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Yayındaki ilanın kullanıcılarca bildirilmesi.
 *
 * <p>Bildirim tek başına ilan kaldırmaz. {@value #THRESHOLD} farklı kişi bildirince ilan yöneticinin önüne düşer;
 * yalnızca beklemenin zarar verebileceği sebeplerde ({@link FlagReason#hides()}) karar verilene kadar gizlenir.</p>
 */
@Service
public class ReportFlagService {

    /** İlanın yöneticiye düşmesi (ve gizlenmesi) için gereken farklı kişi sayısı. */
    public static final int THRESHOLD = 3;
    static final int DAILY_LIMIT = 5;
    /** Bu kadar bildirimi haksız bulunan kişinin sonraki bildirimleri sayılmaz. */
    static final int UNRELIABLE_AFTER = 3;
    static final String HIDDEN_NOTE = "Birden fazla kullanıcı kişisel bilgi veya uygunsuz içerik bildirdi.";

    private final ReportFlagRepository flagRepository;
    private final ItemReportRepository reportRepository;
    private final OwnershipClaimRepository claimRepository;
    private final CurrentUserService currentUserService;
    private final InstitutionAccessService accessService;
    private final ListingRules listingRules;
    private final NotificationService notificationService;
    private final MatchDispatcher matchDispatcher;

    public ReportFlagService(ReportFlagRepository flagRepository, ItemReportRepository reportRepository,
                             OwnershipClaimRepository claimRepository, CurrentUserService currentUserService,
                             InstitutionAccessService accessService, ListingRules listingRules,
                             NotificationService notificationService, MatchDispatcher matchDispatcher) {
        this.flagRepository = flagRepository;
        this.reportRepository = reportRepository;
        this.claimRepository = claimRepository;
        this.currentUserService = currentUserService;
        this.accessService = accessService;
        this.listingRules = listingRules;
        this.notificationService = notificationService;
        this.matchDispatcher = matchDispatcher;
    }

    @Transactional
    public void flag(Long reportId, FlagReason reason) {
        User user = currentUserService.requireCurrentUser();
        listingRules.assertVerified(user);
        // Satır kilidi: aynı ilana aynı anda gelen bildirimler sıraya girer, eşik bir kez aşılır.
        ItemReport report = reportRepository.findForClaimUpdateById(reportId)
                .filter(r -> r.getStatus() == ReportStatus.PUBLISHED)
                .orElseThrow(() -> ApiException.notFound("İlan bulunamadı."));
        if (report.getReporter().getId().equals(user.getId())) {
            throw ApiException.conflict("Kendi ilanınızı bildiremezsiniz; ilan sayfanızdan düzenleyebilir "
                    + "veya kapatabilirsiniz.");
        }
        List<ReportFlag> flags = flagRepository.findByItemReportIdOrderByIdAsc(reportId).stream()
                .filter(f -> !f.isStale()).toList();
        if (flags.stream().anyMatch(f -> f.getUser().getId().equals(user.getId()))) {
            throw ApiException.conflict("Bu ilanı zaten bildirdiniz.");
        }
        if (flags.stream().anyMatch(f -> f.getStatus() == FlagStatus.DISMISSED && f.getReason() == reason)) {
            throw ApiException.conflict("Bu ilan aynı sebeple incelendi ve sorun bulunmadı.");
        }
        if (flagRepository.countByUserIdAndCreatedAtAfter(user.getId(), Instant.now().minus(ListingRules.WINDOW))
                >= DAILY_LIMIT) {
            throw ApiException.conflict("Günde en fazla " + DAILY_LIMIT + " ilan bildirebilirsiniz.");
        }
        boolean counted = flagRepository.countByUserIdAndStatus(user.getId(), FlagStatus.DISMISSED) < UNRELIABLE_AFTER;
        flagRepository.saveAndFlush(new ReportFlag(report, user, reason, counted));
        if (!counted) {
            return;
        }
        List<ReportFlag> open = countedOpen(flags);
        boolean hide = reason.hides() && hiding(open) + 1 >= THRESHOLD && !hasApprovedClaim(reportId);
        if (hide) {
            report.setStatus(ReportStatus.PENDING_REVIEW);
            report.setModerationNote(HIDDEN_NOTE);
            matchDispatcher.reportUpdated(reportId);
            notificationService.notifyReportHidden(report);
        }
        if (hide || open.size() + 1 == THRESHOLD) {
            notificationService.notifyReportFlagged(report);
        }
    }

    /** İlan bildirimler yüzünden gizli mi? Sahibinin düzenlemesi ilanı kendiliğinden yeniden yayınlatmaz. */
    @Transactional(readOnly = true)
    public boolean isHeld(ItemReport report) {
        return report.getStatus() == ReportStatus.PENDING_REVIEW && hiding(countedOpen(
                flagRepository.findByItemReportIdOrderByIdAsc(report.getId()))) >= THRESHOLD;
    }

    @Transactional(readOnly = true)
    public boolean hasOpen(Long reportId) {
        return flagRepository.existsByItemReportIdAndStatus(reportId, FlagStatus.OPEN);
    }

    /** Yöneticinin ilan hakkındaki kararı bekleyen bildirimleri de sonuçlandırır. */
    @Transactional
    public void decide(Long reportId, boolean upheld) {
        flagRepository.decideOpen(reportId, upheld ? FlagStatus.UPHELD : FlagStatus.DISMISSED, Instant.now());
    }

    /** İçerik değişti: eski "sorun yok" kararı yeni içeriği korumaz. */
    @Transactional
    public void contentChanged(Long reportId) {
        flagRepository.markDecidedStale(reportId);
    }

    @Transactional(readOnly = true)
    public List<FlaggedReportResponse> listFlagged() {
        User user = currentUserService.requireCurrentUser();
        List<FlaggedRow> rows = flagRepository.findFlaggedPublished(THRESHOLD);
        Map<Long, ItemReport> reports = reportRepository.findDetailsForIds(
                rows.stream().map(FlaggedRow::getReportId).toList()).stream()
                .filter(report -> accessService.canManageReport(user, report))
                .collect(Collectors.toMap(ItemReport::getId, Function.identity()));
        return rows.stream().filter(row -> reports.containsKey(row.getReportId()))
                .map(row -> new FlaggedReportResponse(
                        ReportSummaryResponse.of(reports.get(row.getReportId())), row.getFlagCount()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<FlagResponse> listFor(Long reportId) {
        ItemReport report = reportRepository.findById(reportId)
                .orElseThrow(() -> ApiException.notFound("İlan bulunamadı."));
        accessService.assertCanManageReport(currentUserService.requireCurrentUser(), report);
        return flagRepository.findByItemReportIdOrderByIdAsc(reportId).stream().map(FlagResponse::of).toList();
    }

    private static List<ReportFlag> countedOpen(List<ReportFlag> flags) {
        return flags.stream().filter(f -> f.getStatus() == FlagStatus.OPEN && f.isCounted()).toList();
    }

    private static long hiding(List<ReportFlag> flags) {
        return flags.stream().filter(f -> f.getReason().hides()).count();
    }

    /** Onaylı talebi olan ilan gizlenirse teslim tamamlanamaz; yöneticiye yine de haber verilir. */
    private boolean hasApprovedClaim(Long reportId) {
        return claimRepository.existsByItemReportIdAndStatus(reportId, ClaimStatus.APPROVED);
    }
}
