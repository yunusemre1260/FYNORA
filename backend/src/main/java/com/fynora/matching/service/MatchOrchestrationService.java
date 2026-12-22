package com.fynora.matching.service;

import com.fynora.category.repository.CategoryRepository;
import com.fynora.matching.config.MatchingProperties;
import com.fynora.matching.entity.MatchSuggestion;
import com.fynora.matching.entity.MatchSuggestion.MatchStatus;
import com.fynora.matching.repository.MatchSuggestionRepository;
import com.fynora.matching.service.MatchScoringService.MatchScore;
import com.fynora.notification.service.NotificationCreationException;
import com.fynora.notification.service.NotificationService;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.report.repository.ItemReportRepository;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Eşleştirme orkestrasyonu: tetikleyiciler, aday seçimi, puan yükseltme (upsert) ve
 * geçerliliğini kaybeden önerilerin süresi dolması.
 *
 * <p>İş kuralları: yalnızca PUBLISHED ilanlar; LOST↔FOUND; aynı ilan veya aynı kullanıcı hariç;
 * çift başına tek kayıt; ACCEPTED ve REJECTED kararları otomatik değiştirilmez;
 * PENDING kayıtlar güncellenir, geçersiz hâle gelenler EXPIRED olur.</p>
 */
@Service
public class MatchOrchestrationService {

    private static final Logger log = LoggerFactory.getLogger(MatchOrchestrationService.class);

    private final ItemReportRepository reportRepository;
    private final MatchSuggestionRepository matchRepository;
    private final CategoryRepository categoryRepository;
    private final MatchScoringService scoringService;
    private final MatchingProperties properties;
    private final NotificationService notificationService;

    public MatchOrchestrationService(ItemReportRepository reportRepository,
                                     MatchSuggestionRepository matchRepository,
                                     CategoryRepository categoryRepository,
                                     MatchScoringService scoringService,
                                     MatchingProperties properties,
                                     NotificationService notificationService) {
        this.reportRepository = reportRepository;
        this.matchRepository = matchRepository;
        this.categoryRepository = categoryRepository;
        this.scoringService = scoringService;
        this.properties = properties;
        this.notificationService = notificationService;
    }

    /** İlan yayına alındığında (oluşturma veya moderasyon onayı) çağrılır. */
    @Transactional
    public void onReportPublished(Long reportId) {
        matchReport(reportId);
    }

    /** İlan güncellendiğinde çağrılır: yayındaysa yeniden puanlanır, değilse bekleyen öneriler düşürülür. */
    @Transactional
    public void onReportUpdated(Long reportId) {
        ItemReport report = reportRepository.findForMatchingById(reportId).orElse(null);
        if (report == null) {
            return;
        }
        if (report.getStatus() == ReportStatus.PUBLISHED) {
            scoreAndUpsert(report);
        } else {
            expirePendingInternal(report.getId());
        }
    }

    /** İlan yayından çekildiğinde (kapatma, arşivleme, red) çağrılır. */
    @Transactional
    public void onReportWithdrawn(Long reportId) {
        expirePendingForReport(reportId);
    }

    /** İlgili ilanı içeren tüm PENDING önerileri EXPIRED yapar; ACCEPTED/REJECTED dokunulmaz. */
    @Transactional
    public void expirePendingForReport(Long reportId) {
        expirePendingInternal(reportId);
    }

    private void matchReport(Long reportId) {
        ItemReport report = reportRepository.findForMatchingById(reportId).orElse(null);
        if (report == null) {
            return;
        }
        if (report.getStatus() != ReportStatus.PUBLISHED) {
            expirePendingInternal(report.getId());
            return;
        }
        scoreAndUpsert(report);
    }

    private void expirePendingInternal(Long reportId) {
        List<MatchSuggestion> toExpire = new ArrayList<>();
        toExpire.addAll(matchRepository.findByLostReportIdAndStatus(reportId, MatchStatus.PENDING));
        toExpire.addAll(matchRepository.findByFoundReportIdAndStatus(reportId, MatchStatus.PENDING));
        if (toExpire.isEmpty()) {
            return;
        }
        for (MatchSuggestion suggestion : toExpire) {
            suggestion.setStatus(MatchStatus.EXPIRED);
        }
        matchRepository.flush();
    }

    /**
     * İlanı satır kilidi altında (çağıran taraf yüklerken kilitler) karşı türdeki adaylarla karşılaştırır.
     */
    private void scoreAndUpsert(ItemReport report) {
        ReportType counterpartType = report.getType() == ReportType.LOST ? ReportType.FOUND : ReportType.LOST;
        boolean reportIsLost = report.getType() == ReportType.LOST;

        CategoryCatalog catalog = CategoryCatalog.fromEntities(categoryRepository.findAll());

        Instant incidentAt = report.getIncidentAt();
        Duration window = Duration.ofDays(properties.maxDateWindowDays());
        Instant from = incidentAt.minus(window);
        Instant to = incidentAt.plus(window);
        Long institutionId = report.getInstitution() != null ? report.getInstitution().getId() : null;
        boolean sameInstitutionOnly = !properties.crossInstitutionAllowed();

        // Tek sorguda toplu aday yükleme (N+1 yok).
        List<ItemReport> candidates = reportRepository.findMatchingCandidates(
                ReportStatus.PUBLISHED,
                counterpartType,
                report.getId(),
                report.getReporter().getId(),
                from,
                to,
                sameInstitutionOnly,
                institutionId,
                PageRequest.of(0, properties.candidateLimit(),
                        Sort.by(Sort.Direction.DESC, "incidentAt")));

        // Bu ilanı içeren mevcut öneriler tek sorguda alınır ve karşı ilan kimliğine göre haritalanır.
        List<MatchSuggestion> existingSuggestions = reportIsLost
                ? matchRepository.findByLostReportId(report.getId())
                : matchRepository.findByFoundReportId(report.getId());
        Map<Long, MatchSuggestion> existingByCounterpart = new HashMap<>();
        for (MatchSuggestion suggestion : existingSuggestions) {
            Long counterpartId = reportIsLost
                    ? suggestion.getFoundReport().getId()
                    : suggestion.getLostReport().getId();
            existingByCounterpart.put(counterpartId, suggestion);
        }

        // Aday limiti (candidate-limit) alanında kalmadığı için aday sorgusuna girmeyen ama
        // mevcut bir eşleşme önerisine sahip karşı ilanlar tek sorguda eklenir. Böylece sırf
        // limit dışında kaldığı için geçerli PENDING öneriler yanlışlıkla EXPIRED yapılmaz.
        Set<Long> candidateIds = new HashSet<>();
        for (ItemReport candidate : candidates) {
            candidateIds.add(candidate.getId());
        }
        List<Long> missingCounterpartIds = existingByCounterpart.keySet().stream()
                .filter(id -> !candidateIds.contains(id))
                .toList();
        List<ItemReport> counterpartsToEvaluate = new ArrayList<>(candidates);
        if (!missingCounterpartIds.isEmpty()) {
            counterpartsToEvaluate.addAll(reportRepository.findDetailsForIds(missingCounterpartIds));
        }

        Set<Long> evaluatedCounterparts = new HashSet<>();
        List<MatchSuggestion> newSuggestions = new ArrayList<>();
        boolean changed = false;

        for (ItemReport candidate : counterpartsToEvaluate) {
            boolean withinWindow = candidate.getIncidentAt() != null
                    && !candidate.getIncidentAt().isBefore(from)
                    && !candidate.getIncidentAt().isAfter(to);
            boolean validCandidate = !candidate.getId().equals(report.getId())
                    && (candidate.getReporter() == null || !candidate.getReporter().getId().equals(report.getReporter().getId()))
                    && candidate.getStatus() == ReportStatus.PUBLISHED
                    && candidate.getType() == counterpartType
                    && withinWindow;

            MatchSuggestion existing = existingByCounterpart.get(candidate.getId());
            evaluatedCounterparts.add(candidate.getId());
            if (!validCandidate) {
                // Mevcut PENDING sahibi için karşı ilan artık kural dışıysa (yayında değil,
                // tarih penceresi dışında vb.) öneri gerçekten değerlendirilmiş ve geçersizdir.
                if (existing != null && existing.getStatus() == MatchStatus.PENDING) {
                    existing.setStatus(MatchStatus.EXPIRED);
                    changed = true;
                }
                continue;
            }

            ItemReport lost = reportIsLost ? report : candidate;
            ItemReport found = reportIsLost ? candidate : report;
            MatchScore score = scoringService.evaluate(lost, found, catalog);
            boolean acceptable = score.eligible() && score.totalScore() >= properties.minScore();

            if (!acceptable) {
                if (existing != null && existing.getStatus() == MatchStatus.PENDING) {
                    existing.setStatus(MatchStatus.EXPIRED);
                    changed = true;
                }
                continue;
            }

            BigDecimal similarity = score.similarityScore();
            String breakdown = score.breakdownString();
            if (existing == null) {
                MatchSuggestion suggestion = new MatchSuggestion();
                suggestion.setLostReport(lost);
                suggestion.setFoundReport(found);
                suggestion.setSimilarityScore(similarity);
                suggestion.setScoreBreakdown(breakdown);
                suggestion.setStatus(MatchStatus.PENDING);
                newSuggestions.add(suggestion);
                existingByCounterpart.put(candidate.getId(), suggestion);
                changed = true;
            } else if (existing.getStatus() == MatchStatus.PENDING || existing.getStatus() == MatchStatus.EXPIRED) {
                // PENDING güncellenir; daha önce geçersizleşip EXPIRED olan çift yeniden geçerliyse canlandırılır.
                existing.setLostReport(lost);
                existing.setFoundReport(found);
                existing.setSimilarityScore(similarity);
                existing.setScoreBreakdown(breakdown);
                existing.setStatus(MatchStatus.PENDING);
                changed = true;
            }
            // ACCEPTED ve REJECTED kararları otomatik olarak değiştirilmez.
        }

        // Karşı ilanı artık yüklenemeyen (ör. kaydı bulunmayan) PENDING öneriler güvenli tarafta kalınarak düşürülür.
        for (Map.Entry<Long, MatchSuggestion> entry : existingByCounterpart.entrySet()) {
            MatchSuggestion suggestion = entry.getValue();
            if (!evaluatedCounterparts.contains(entry.getKey()) && suggestion.getStatus() == MatchStatus.PENDING) {
                suggestion.setStatus(MatchStatus.EXPIRED);
                changed = true;
            }
        }

        if (!newSuggestions.isEmpty()) {
            matchRepository.saveAll(newSuggestions);
        }
        if (changed) {
            // Kısıt ihlallerinin (eşzamanlı çift oluşturma) burada hataya dönüşmesini sağlar.
            matchRepository.flush();
        }
        // Yeni oluşturulan her eşleşme önerisi için ilan sahiplerine bildirim (aynı transaction içinde;
        // NotificationService aynı olay için ikinci bildirim üretilmesini engeller). Bildirim hatası
        // tüm eşleşme transaction'ını geri alır; hangi LOST/FOUND ilanlarını etkilediği hassas kullanıcı
        // bilgisi olmadan (yalnızca kimliklerle) operasyonel olarak loglanır ve hata yukarı taşınır.
        for (MatchSuggestion suggestion : newSuggestions) {
            try {
                notificationService.notifyMatchSuggested(suggestion);
            } catch (NotificationCreationException e) {
                log.error("Eşleştirme bildirim hatası nedeniyle geri alındı; eşleşme önerisi oluşturulamadı "
                                + "(suggestionId={}, lostReportId={}, foundReportId={}, bildirimType={}, neden={})",
                        suggestion.getId(),
                        suggestion.getLostReport() != null ? suggestion.getLostReport().getId() : null,
                        suggestion.getFoundReport() != null ? suggestion.getFoundReport().getId() : null,
                        e.getNotificationType(), e.getMessage(), e);
                throw e;
            }
        }
    }
}
