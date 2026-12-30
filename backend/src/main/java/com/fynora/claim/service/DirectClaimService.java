package com.fynora.claim.service;

import com.fynora.report.service.DirectHandoverRules;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.claim.dto.DirectHandoverDtos.FinderClaimResponse;
import com.fynora.claim.dto.MyClaimDetailResponse;
import com.fynora.claim.entity.DirectHandover;
import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.claim.repository.DirectHandoverRepository;
import com.fynora.claim.repository.OwnershipClaimRepository;
import com.fynora.common.exception.ApiException;
import com.fynora.handover.service.HandoverService;
import com.fynora.notification.service.NotificationService;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.HandoverMode;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.report.service.ReportModerationService;
import com.fynora.security.AuthRateLimiter;
import com.fynora.security.CurrentUserService;
import com.fynora.user.entity.User;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kurum olmadan teslim: cevabı bulan kişi değerlendirir, iki taraf kalabalık bir yerde buluşmayı ayarlar, bulan kişi
 * sahibin söylediği kodu girince ilan kapanır. Taraflar birbirinin adını ve iletişim bilgisini görmez; anlaşmazlıkta
 * süper yönetici mevcut talep ekranından karar verir.
 */
@Service
public class DirectClaimService {

    /** Arayüzdeki listeyle aynıdır: serbest yer yazılamaz. */
    static final Set<String> PLACES = Set.of("Kütüphane girişi", "Yemekhane girişi", "Kantin", "Öğrenci işleri önü",
            "Güvenlik noktası", "Kampüs ana girişi");
    static final Duration MAX_AHEAD = Duration.ofDays(14);
    static final LocalTime EARLIEST = LocalTime.of(8, 0);
    static final LocalTime LATEST = LocalTime.of(20, 0);
    private static final ZoneId ZONE = ZoneId.of("Europe/Istanbul");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final OwnershipClaimRepository claimRepository;
    private final DirectHandoverRepository directRepository;
    private final ItemReportRepository reportRepository;
    private final ClaimService claimService;
    private final HandoverService handoverService;
    private final ClaimResponseMapper mapper;
    private final CurrentUserService currentUserService;
    private final NotificationService notificationService;
    private final AuthRateLimiter rateLimiter;
    private final DirectHandoverRules directRules;

    public DirectClaimService(OwnershipClaimRepository claimRepository, DirectHandoverRepository directRepository,
                              ItemReportRepository reportRepository, ClaimService claimService,
                              HandoverService handoverService, ClaimResponseMapper mapper,
                              CurrentUserService currentUserService, NotificationService notificationService,
                              AuthRateLimiter rateLimiter, DirectHandoverRules directRules) {
        this.claimRepository = claimRepository;
        this.directRepository = directRepository;
        this.reportRepository = reportRepository;
        this.claimService = claimService;
        this.handoverService = handoverService;
        this.mapper = mapper;
        this.currentUserService = currentUserService;
        this.notificationService = notificationService;
        this.rateLimiter = rateLimiter;
        this.directRules = directRules;
    }

    /** İlana gelen cevaplar; yalnızca ilanı veren kişi görür. */
    @Transactional(readOnly = true)
    public List<FinderClaimResponse> listForFinder(Long reportId) {
        User user = currentUserService.requireCurrentUser();
        ItemReport report = reportRepository.findById(reportId)
                .orElseThrow(() -> ApiException.notFound("İlan bulunamadı."));
        if (!isFinder(report, user)) {
            throw ApiException.forbidden("Bu ilana erişim yetkiniz yok.");
        }
        if (!report.isDirectHandover()) {
            return List.of();
        }
        return claimRepository.findByItemReportId(reportId).stream()
                .filter(claim -> claim.getAnonymizedAt() == null && claim.getStatus() != ClaimStatus.CANCELLED)
                .sorted(Comparator.comparing(OwnershipClaim::getId))
                .map(claim -> mapper.toFinderClaim(claim, user))
                .toList();
    }

    /**
     * Buluşma olmadıysa veya sahibi çıkmadıysa bulan kişi eşyayı görevliye bırakır. İlan ve kabul edilmiş cevap
     * geçerli kalır; varsa kararlaştırılmış buluşma ve kodu silinir.
     */
    @Transactional
    public void dropOff(Long reportId, String place) {
        User user = currentUserService.requireCurrentUser();
        ItemReport report = reportRepository.findForClaimUpdateById(reportId)
                .orElseThrow(() -> ApiException.notFound("İlan bulunamadı."));
        if (!isFinder(report, user)) {
            throw ApiException.forbidden("Bu ilana erişim yetkiniz yok.");
        }
        if (report.getHandoverMode() != HandoverMode.IN_PERSON || (report.getStatus() != ReportStatus.PUBLISHED
                && report.getStatus() != ReportStatus.PENDING_REVIEW)) {
            throw ApiException.conflict("Bu ilanda eşya zaten elden verilmeyecek veya ilan kapandı.");
        }
        directRules.dropOff(report, place);
        reportRepository.saveAndFlush(report);
        claimRepository.findByItemReportId(reportId).stream()
                .filter(claim -> claim.getStatus() == ClaimStatus.APPROVED)
                .forEach(claim -> {
                    directRepository.findByClaimId(claim.getId()).ifPresent(DirectHandover::clearMeeting);
                    notificationService.notifyDroppedOff(claim);
                });
    }

    @Transactional
    public FinderClaimResponse accept(Long claimId) {
        Party party = lockAsFinder(claimId);
        claimService.applyApproval(party.report(), party.claim(), party.user(), null);
        return mapper.toFinderClaim(party.claim(), party.user());
    }

    @Transactional
    public FinderClaimResponse reject(Long claimId) {
        Party party = lockAsFinder(claimId);
        claimService.applyRejection(party.claim(), party.user(), null);
        return mapper.toFinderClaim(party.claim(), party.user());
    }

    /** Karşı taraf gelmediyse veya karar yanlışsa kabulü geri alır; diğer cevaplar yeniden değerlendirilir. */
    @Transactional
    public FinderClaimResponse revoke(Long claimId) {
        Party party = lockAsFinder(claimId);
        claimService.applyRevocation(party.claim(), party.user(), null);
        return mapper.toFinderClaim(party.claim(), party.user());
    }

    @Transactional
    public void propose(Long claimId, String place, Instant meetingAt) {
        Party party = lockForMeeting(claimId);
        if (!PLACES.contains(place)) {
            throw ApiException.badRequest("Buluşma yerini listeden seçin.");
        }
        Instant now = Instant.now();
        if (!meetingAt.isAfter(now) || meetingAt.isAfter(now.plus(MAX_AHEAD))) {
            throw ApiException.badRequest("Buluşma önümüzdeki " + MAX_AHEAD.toDays() + " gün içinde olmalıdır.");
        }
        LocalTime time = meetingAt.atZone(ZONE).toLocalTime();
        if (time.isBefore(EARLIEST) || time.isAfter(LATEST)) {
            throw ApiException.badRequest("Güvenliğiniz için buluşma saati " + EARLIEST + " ile " + LATEST
                    + " arasında olmalıdır.");
        }
        DirectHandover direct = directOf(party.claim());
        direct.propose(place, meetingAt, party.user());
        directRepository.saveAndFlush(direct);
        notificationService.notifyMeeting(party.claim(), !party.finder(), false);
    }

    /** Yer ve saat, kabul eden kişinin ekranda gördüğüyle aynı değilse öneri arada değişmiştir. */
    @Transactional
    public void acceptMeeting(Long claimId, String place, Instant meetingAt) {
        Party party = lockForMeeting(claimId);
        DirectHandover direct = directOf(party.claim());
        if (direct.getProposedBy() == null || direct.getAcceptedAt() != null
                || direct.getProposedBy().getId().equals(party.user().getId())) {
            throw ApiException.conflict("Kabul edebileceğiniz bir buluşma önerisi yok.");
        }
        if (!direct.getPlace().equals(place) || !direct.getMeetingAt().equals(meetingAt)) {
            throw ApiException.conflict("Buluşma önerisi değişti. Sayfayı yenileyip yeni öneriye bakın.");
        }
        if (!direct.getMeetingAt().isAfter(Instant.now())) {
            throw ApiException.conflict("Önerilen saat geçti. Yeni bir saat önerin.");
        }
        direct.accept("%04d".formatted(RANDOM.nextInt(10_000)), Instant.now());
        directRepository.saveAndFlush(direct);
        notificationService.notifyMeeting(party.claim(), !party.finder(), true);
    }

    /** Bulan kişi, eşyayı verirken sahibinden duyduğu kodu girer. */
    @Transactional
    public FinderClaimResponse completeWithCode(Long claimId, String code) {
        Party party = lockAsFinder(claimId);
        DirectHandover direct = directOf(party.claim());
        if (party.claim().getStatus() != ClaimStatus.APPROVED || direct.getCode() == null) {
            throw ApiException.conflict("Önce buluşma yeri ve saati kabul edilmelidir.");
        }
        rateLimiter.checkHandoverCode(claimId);
        if (!direct.getCode().equals(code)) {
            throw ApiException.badRequest("Kod yanlış. Eşya sahibinin ekranındaki 4 rakamı yazın.");
        }
        finish(party, direct);
        return mapper.toFinderClaim(party.claim(), party.user());
    }

    /** Eşya sahibi teslim aldığını bildirir (güvenlikten aldıysa veya bulan kişi kodu girmediyse). */
    @Transactional
    public MyClaimDetailResponse confirmReceived(Long claimId) {
        Party party = lock(claimId);
        if (party.finder()) {
            throw ApiException.forbidden("Teslim alındığını yalnızca eşya sahibi bildirebilir.");
        }
        DirectHandover direct = directOf(party.claim());
        if (party.claim().getStatus() != ClaimStatus.APPROVED
                || (party.report().getHandoverMode() == HandoverMode.IN_PERSON && direct.getAcceptedAt() == null)) {
            throw ApiException.conflict("Teslim henüz bildirilemez.");
        }
        finish(party, direct);
        return mapper.toMyDetail(party.claim());
    }

    /** Taraflardan biri sorun bildirince süper yönetici mevcut talep ekranından karar verir. */
    @Transactional
    public void reportProblem(Long claimId, String note) {
        Party party = lock(claimId);
        if (party.claim().getStatus() == ClaimStatus.CANCELLED) {
            throw ApiException.conflict("İptal edilen talep için sorun bildirilemez.");
        }
        DirectHandover direct = directOf(party.claim());
        if (party.finder()) {
            direct.setFinderProblem(note.trim());
        } else {
            direct.setClaimantProblem(note.trim());
        }
        directRepository.saveAndFlush(direct);
        notificationService.notifyDirectProblem(party.claim());
    }

    // --- Yardımcılar ---

    private record Party(ItemReport report, OwnershipClaim claim, User user, boolean finder) {
    }

    /** Kilit sırası diğer talep işlemleriyle aynıdır: önce ilan, sonra talep. Üçüncü kişiye talebin varlığı söylenmez. */
    private Party lock(Long claimId) {
        User user = currentUserService.requireCurrentUser();
        ItemReport report = claimRepository.findReportIdForClaim(claimId)
                .flatMap(reportRepository::findForClaimUpdateById)
                .orElseThrow(DirectClaimService::notFound);
        OwnershipClaim claim = claimRepository.findForUpdateById(claimId).orElseThrow(DirectClaimService::notFound);
        boolean finder = isFinder(report, user);
        if (!report.isDirectHandover() || (!finder && !claim.getClaimant().getId().equals(user.getId()))) {
            throw notFound();
        }
        return new Party(report, claim, user, finder);
    }

    private Party lockAsFinder(Long claimId) {
        Party party = lock(claimId);
        if (!party.finder()) {
            throw ApiException.forbidden("Bu işlemi yalnızca eşyayı bulan kişi yapabilir.");
        }
        return party;
    }

    private Party lockForMeeting(Long claimId) {
        Party party = lock(claimId);
        if (party.report().getHandoverMode() != HandoverMode.IN_PERSON
                || party.claim().getStatus() != ClaimStatus.APPROVED) {
            throw ApiException.conflict("Buluşma yalnızca cevap kabul edildikten sonra ayarlanır.");
        }
        return party;
    }

    private void finish(Party party, DirectHandover direct) {
        handoverService.finish(party.claim(), party.report(), party.user(), null);
        direct.clearMeeting();
        notificationService.notifyDirectCompleted(party.claim(), !party.finder());
    }

    private DirectHandover directOf(OwnershipClaim claim) {
        return directRepository.findByClaimId(claim.getId())
                .orElseGet(() -> directRepository.save(new DirectHandover(claim)));
    }

    /** Taraflar cevap yoluyla iletişim bilgisi paylaşmasın. */
    static void assertNoContact(String... texts) {
        if (ReportModerationService.containsPersonalData(texts)) {
            throw ApiException.badRequest("Cevabınızı eşyayı bulan kişi okur. "
                    + "Telefon, e-posta veya kimlik numarası yazmayın.");
        }
    }

    private static boolean isFinder(ItemReport report, User user) {
        return report.getReporter() != null && report.getReporter().getId().equals(user.getId());
    }

    private static ApiException notFound() {
        return ApiException.notFound("Sahiplik talebi bulunamadı.");
    }
}
