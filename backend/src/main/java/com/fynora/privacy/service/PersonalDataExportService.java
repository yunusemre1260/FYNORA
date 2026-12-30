package com.fynora.privacy.service;

import com.fynora.claim.repository.DirectHandoverRepository;
import com.fynora.claim.entity.DirectHandover;
import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.claim.repository.ClaimEvidenceRepository;
import com.fynora.claim.repository.OwnershipClaimRepository;
import com.fynora.handover.entity.Handover;
import com.fynora.handover.repository.HandoverRepository;
import com.fynora.notification.repository.NotificationRepository;
import com.fynora.privacy.dto.PrivacyDtos.RequestResponse;
import com.fynora.privacy.repository.PrivacyNoticeViewRepository;
import com.fynora.privacy.repository.PrivacyRequestRepository;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.report.repository.ReportFlagRepository;
import com.fynora.security.AuthRateLimiter;
import com.fynora.security.CurrentUserService;
import com.fynora.user.entity.User;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kullanıcının kendisiyle ilgili kayıtların dökümü (Kanun m. 11/1-b). Başka kişilere ait bilgi (ilana gelen
 * talepler, işlemi yapan yönetici) ve şifre özeti gibi güvenlik verileri dökümde yer almaz.
 */
@Service
public class PersonalDataExportService {

    private final CurrentUserService currentUserService;
    private final AuthRateLimiter rateLimiter;
    private final ItemReportRepository reportRepository;
    private final OwnershipClaimRepository claimRepository;
    private final ClaimEvidenceRepository evidenceRepository;
    private final HandoverRepository handoverRepository;
    private final NotificationRepository notificationRepository;
    private final PrivacyNoticeViewRepository noticeRepository;
    private final PrivacyRequestRepository requestRepository;
    private final ReportFlagRepository flagRepository;
    private final DirectHandoverRepository directRepository;

    public PersonalDataExportService(CurrentUserService currentUserService, AuthRateLimiter rateLimiter,
                                     ItemReportRepository reportRepository, OwnershipClaimRepository claimRepository,
                                     ClaimEvidenceRepository evidenceRepository,
                                     HandoverRepository handoverRepository,
                                     NotificationRepository notificationRepository,
                                     PrivacyNoticeViewRepository noticeRepository,
                                     PrivacyRequestRepository requestRepository,
                                     ReportFlagRepository flagRepository,
                                     DirectHandoverRepository directRepository) {
        this.currentUserService = currentUserService;
        this.rateLimiter = rateLimiter;
        this.reportRepository = reportRepository;
        this.claimRepository = claimRepository;
        this.evidenceRepository = evidenceRepository;
        this.handoverRepository = handoverRepository;
        this.notificationRepository = notificationRepository;
        this.noticeRepository = noticeRepository;
        this.requestRepository = requestRepository;
        this.flagRepository = flagRepository;
        this.directRepository = directRepository;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> exportOwnData() {
        User user = currentUserService.requireCurrentUser();
        Long id = user.getId();
        rateLimiter.checkDataExport(id);
        return fields(
                "olusturulma", Instant.now(),
                "hesap", fields("adSoyad", user.getFullName(), "eposta", user.getEmail(),
                        "kayitTarihi", user.getCreatedAt(), "epostaDogrulandi", user.getEmailVerifiedAt(),
                        "epostaBildirimleri", user.isEmailNotificationsEnabled()),
                "aydinlatmaMetni", noticeRepository.findByUserIdOrderByIdAsc(id).stream()
                        .map(view -> fields("surum", view.getVersion(), "gosterildi", view.getShownAt())).toList(),
                "ilanlar", reportRepository.findByReporterId(id).stream().map(this::report).toList(),
                "sahiplikTalepleri", claimRepository.findByClaimantId(id).stream().map(this::claim).toList(),
                "bulduklarinizinTeslimi", directRepository.findByClaimItemReportReporterIdOrderByIdAsc(id).stream()
                        .map(d -> fields("ilanNo", d.getClaim().getItemReport().getId(), "bulusmaYeri", d.getPlace(),
                                "bulusmaSaati", d.getMeetingAt(), "bildirdiginizSorun", d.getFinderProblem())).toList(),
                "bildirdiginizIlanlar", flagRepository.findByUserIdOrderByIdAsc(id).stream()
                        .map(f -> fields("ilanNo", f.getItemReport().getId(), "sebep", f.getReason(),
                                "sonuc", f.getStatus(), "tarih", f.getCreatedAt())).toList(),
                "bildirimler", notificationRepository.findByRecipientId(id).stream()
                        .map(n -> fields("tarih", n.getCreatedAt(), "baslik", n.getTitle(), "icerik", n.getContent(),
                                "okundu", n.isRead())).toList(),
                "kvkkBasvurulari", requestRepository.findByUserIdOrderByIdDesc(id).stream()
                        .map(RequestResponse::of).toList());
    }

    private Map<String, Object> report(ItemReport r) {
        return fields("no", r.getId(), "tur", r.getType(), "durum", r.getStatus(), "baslik", r.getTitle(),
                "aciklama", r.getDescription(), "konum", r.getLocation(), "olayTarihi", r.getIncidentAt(),
                "marka", r.getBrand(), "renk", r.getColor(), "model", r.getModel(),
                "ayirtEdiciOzellikler", r.getDistinguishingFeatures(), "teslimYolu", r.getHandoverMode(),
                "birakilanYer", r.getDropOffPlace(), "gizliSoru", r.getOwnerQuestion(), "incelemeNotu", r.getModerationNote(),
                "olusturulma", r.getCreatedAt(),
                "fotograflar", r.getPhotos().stream().map(p -> fields("yuklenme", p.getCreatedAt(),
                        "aciklama", p.getCaption(), "adres", "/api/reports/" + r.getId() + "/photos/" + p.getId()))
                        .toList());
    }

    private Map<String, Object> claim(OwnershipClaim c) {
        Handover handover = handoverRepository.findByClaimId(c.getId()).orElse(null);
        DirectHandover direct = directRepository.findByClaimId(c.getId()).orElse(null);
        return fields("no", c.getId(), "ilan", c.getItemReport().getTitle(), "durum", c.getStatus(),
                "aciklama", c.getJustification(), "dogrulamaBilgileri", c.getVerificationDetails(),
                "kararNotu", c.getDecisionNote(), "kararTarihi", c.getDecidedAt(), "olusturulma", c.getCreatedAt(),
                "kanitlar", evidenceRepository.findByClaimIdOrderByIdAsc(c.getId()).stream()
                        .map(e -> fields("aciklama", e.getDescription(), "adres", e.getStorageKey() == null ? null
                                : "/api/claims/" + c.getId() + "/evidences/" + e.getId())).toList(),
                "bulusmaYeri", direct == null ? null : direct.getPlace(),
                "bulusmaSaati", direct == null ? null : direct.getMeetingAt(),
                "bildirdiginizSorun", direct == null ? null : direct.getClaimantProblem(),
                "teslimTarihi", handover == null ? null : handover.getHandedOverAt());
    }

    private static Map<String, Object> fields(Object... namesAndValues) {
        Map<String, Object> map = new LinkedHashMap<>();
        for (int i = 0; i < namesAndValues.length; i += 2) {
            map.put((String) namesAndValues[i], namesAndValues[i + 1]);
        }
        return map;
    }
}
