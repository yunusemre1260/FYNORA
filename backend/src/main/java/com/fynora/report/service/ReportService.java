package com.fynora.report.service;

import java.util.Objects;
import com.fynora.report.entity.ItemReport.HandoverMode;
import com.fynora.category.entity.Category;
import com.fynora.category.service.CategoryService;
import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.claim.repository.OwnershipClaimRepository;
import com.fynora.common.exception.ApiException;
import com.fynora.common.text.SearchText;
import com.fynora.institution.entity.Institution;
import com.fynora.institution.repository.InstitutionRepository;
import com.fynora.institution.service.InstitutionAccessService;
import com.fynora.matching.service.MatchDispatcher;
import com.fynora.notification.service.NotificationService;
import com.fynora.report.dto.MyReportDetailResponse;
import com.fynora.report.dto.PhotoResponse;
import com.fynora.report.dto.ReportCreateRequest;
import com.fynora.report.dto.ReportDetailResponse;
import com.fynora.report.dto.ReportFilter;
import com.fynora.report.dto.ReportSummaryResponse;
import com.fynora.report.dto.ReportUpdateRequest;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ReportPhoto;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.report.repository.ReportPhotoRepository;
import com.fynora.security.CurrentUserService;
import com.fynora.user.entity.User;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * İlan yaşam döngüsü, moderasyon, arama ve yetkilendirme iş kuralları.
 *
 * <p>Durum geçişleri:</p>
 * <pre>
 *   (oluşturma) ──şüpheli değil──▶ PUBLISHED
 *   (oluşturma) ──şüpheli──────▶ PENDING_REVIEW ──onay──▶ PUBLISHED
 *                                               └──red───▶ REJECTED ──düzeltme──▶ PENDING_REVIEW
 *   PENDING_REVIEW / PUBLISHED ──kapat──▶ CLOSED
 *   PUBLISHED / CLOSED / REJECTED ──arşivle (yönetici)──▶ ARCHIVED
 * </pre>
 * {@code CLOSED} ve {@code ARCHIVED} durumundaki ilanlar düzenlenemez. Reddedilen ilan düzeltilebilir
 * ama kendiliğinden yayına giremez; her zaman yeniden yönetici incelemesine düşer.
 */
@Service
public class ReportService {

    /** Olay tarihi için gelecek yönünde küçük saat toleransı. */
    static final Duration FUTURE_TOLERANCE = Duration.ofMinutes(5);
    static final int MAX_PAGE_SIZE = 100;
    static final String RESUBMITTED_NOTE = "Reddedilen ilan düzeltilip yeniden gönderildi.";
    static final Set<String> SORTABLE_FIELDS =
            Set.of("id", "createdAt", "updatedAt", "incidentAt", "publishedAt", "title", "status");

    private final ItemReportRepository reportRepository;
    private final ReportPhotoRepository photoRepository;
    private final CategoryService categoryService;
    private final InstitutionRepository institutionRepository;
    private final InstitutionAccessService accessService;
    private final ReportModerationService moderationService;
    private final CurrentUserService currentUserService;
    private final MatchDispatcher matchDispatcher;
    private final OwnershipClaimRepository claimRepository;
    private final NotificationService notificationService;
    private final ListingRules listingRules;
    private final ReportFlagService flagService;
    private final DirectHandoverRules directRules;

    public ReportService(ItemReportRepository reportRepository,
                         ReportPhotoRepository photoRepository,
                         CategoryService categoryService,
                         InstitutionRepository institutionRepository,
                         InstitutionAccessService accessService,
                         ReportModerationService moderationService,
                         CurrentUserService currentUserService,
                         MatchDispatcher matchDispatcher,
                         OwnershipClaimRepository claimRepository,
                         NotificationService notificationService,
                         ListingRules listingRules, ReportFlagService flagService,
                         DirectHandoverRules directRules) {
        this.reportRepository = reportRepository;
        this.photoRepository = photoRepository;
        this.categoryService = categoryService;
        this.institutionRepository = institutionRepository;
        this.accessService = accessService;
        this.moderationService = moderationService;
        this.currentUserService = currentUserService;
        this.matchDispatcher = matchDispatcher;
        this.claimRepository = claimRepository;
        this.notificationService = notificationService;
        this.listingRules = listingRules;
        this.flagService = flagService;
        this.directRules = directRules;
    }

    // --- Oluşturma ---

    @Transactional
    public ReportDetailResponse create(ReportCreateRequest request) {
        User reporter = currentUserService.requireCurrentUser();
        listingRules.assertCanCreate(reporter);
        Instant incidentAt = validateIncidentAt(request.incidentAt());
        Category category = categoryService.requireUsableCategory(request.categoryId());
        Category subCategory = resolveSubCategory(request.subCategoryId(), category);
        Institution institution = resolveInstitution(request.institutionId());

        ItemReport report = new ItemReport();
        report.setReporter(reporter); // ilan sahibi daima oturum açmış kullanıcıdır
        report.setInstitution(institution);
        report.setCategory(category);
        report.setSubCategory(subCategory);
        report.setType(request.type());
        report.setIncidentAt(incidentAt);
        applyContent(report, request.title(), request.description(), request.location(), request.brand(),
                request.color(), request.model(), request.distinguishingFeatures());
        directRules.apply(report, new DirectHandoverRules.Plan(request.handoverMode(), request.dropOffPlace(),
                request.ownerQuestion(), request.noValuables()));

        Optional<String> violation = violationOf(report);
        if (violation.isPresent()) {
            report.setStatus(ReportStatus.PENDING_REVIEW);
            report.setModerationNote("Otomatik ön inceleme: " + violation.get());
        } else {
            report.setStatus(ReportStatus.PUBLISHED);
            report.setPublishedAt(Instant.now());
        }
        ItemReport saved = reportRepository.save(report);
        if (saved.getStatus() == ReportStatus.PUBLISHED) {
            matchDispatcher.reportPublished(saved.getId());
        }
        return ReportDetailResponse.of(saved, List.of());
    }

    // --- Güncelleme ---

    @Transactional
    public ReportDetailResponse update(Long id, ReportUpdateRequest request) {
        User user = currentUserService.requireCurrentUser();
        ItemReport report = lockReport(id);
        boolean owner = isOwner(report, user);
        boolean manager = accessService.canManageReport(user, report);
        if (!owner && !manager) {
            throw ApiException.forbidden("Bu ilanı düzenleme yetkiniz yok.");
        }
        if (isReadOnly(report.getStatus())) {
            throw ApiException.conflict("Bu durumdaki ilan düzenlenemez.");
        }
        assertNoApprovedClaim(report);

        Instant incidentAt = validateIncidentAt(request.incidentAt());
        Category category = categoryService.requireUsableCategory(request.categoryId());
        Category subCategory = resolveSubCategory(request.subCategoryId(), category);
        report.setCategory(category);
        report.setSubCategory(subCategory);
        report.setType(request.type());
        report.setIncidentAt(incidentAt);
        applyContent(report, request.title(), request.description(), request.location(), request.brand(),
                request.color(), request.model(), request.distinguishingFeatures());
        // Kurum ve ilan sahibi bu istekle değiştirilemez.
        HandoverMode previousMode = report.getHandoverMode();
        String previousQuestion = report.getOwnerQuestion();
        directRules.apply(report, new DirectHandoverRules.Plan(request.handoverMode(), request.dropOffPlace(),
                request.ownerQuestion(), request.noValuables()));
        if ((previousMode != report.getHandoverMode()
                || !Objects.equals(previousQuestion, report.getOwnerQuestion()))
                && claimRepository.existsByItemReportIdAndStatus(id, ClaimStatus.PENDING)) {
            throw ApiException.conflict("Bekleyen cevaplar varken teslim yolu ve gizli soru değiştirilemez. "
                    + "Önce gelen cevapları değerlendirin.");
        }

        flagService.contentChanged(id);
        // İçerik değişti: yayında/incelemedeki ilanlar yeniden ön incelemeden geçirilir.
        if (report.getStatus() == ReportStatus.PUBLISHED || report.getStatus() == ReportStatus.PENDING_REVIEW) {
            Optional<String> violation = violationOf(report).or(() -> flagService.isHeld(report)
                    ? Optional.of(ReportFlagService.HIDDEN_NOTE + " İlan sahibi içeriği güncelledi.")
                    : Optional.empty());
            if (violation.isPresent()) {
                report.setStatus(ReportStatus.PENDING_REVIEW);
                report.setPublishedAt(null);
                report.setModerationNote("Otomatik ön inceleme: " + violation.get());
            } else {
                report.setStatus(ReportStatus.PUBLISHED);
                if (report.getPublishedAt() == null) {
                    report.setPublishedAt(Instant.now());
                }
            }
        } else if (report.getStatus() == ReportStatus.REJECTED) {
            // Yönetici reddettiği için otomatik kurallardan geçse bile yeniden yönetici karar verir.
            String previousNote = report.getModerationNote();
            report.setStatus(ReportStatus.PENDING_REVIEW);
            report.setPublishedAt(null);
            report.setModerationNote(previousNote == null || previousNote.startsWith(RESUBMITTED_NOTE)
                    ? RESUBMITTED_NOTE
                    : RESUBMITTED_NOTE + " Önceki not: " + previousNote);
        }
        matchDispatcher.reportUpdated(report.getId());
        return detailOf(report);
    }

    // --- Kapatma / arşivleme ---

    @Transactional
    public ReportDetailResponse close(Long id) {
        User user = currentUserService.requireCurrentUser();
        ItemReport report = lockReport(id);
        if (!isOwner(report, user) && !accessService.canManageReport(user, report)) {
            throw ApiException.forbidden("Bu ilanı kapatma yetkiniz yok.");
        }
        if (report.getStatus() != ReportStatus.PUBLISHED && report.getStatus() != ReportStatus.PENDING_REVIEW) {
            throw ApiException.conflict("Yalnızca yayındaki veya incelemedeki ilanlar kapatılabilir.");
        }
        assertNoApprovedClaim(report);
        report.setStatus(ReportStatus.CLOSED);
        matchDispatcher.reportWithdrawn(report.getId());
        return detailOf(report);
    }

    @Transactional
    public MyReportDetailResponse archive(Long id) {
        User user = currentUserService.requireCurrentUser();
        ItemReport report = lockReport(id);
        accessService.assertCanManageReport(user, report);
        ReportStatus status = report.getStatus();
        if (status != ReportStatus.PUBLISHED && status != ReportStatus.CLOSED && status != ReportStatus.REJECTED) {
            throw ApiException.conflict("Bu durumdaki ilan arşivlenemez.");
        }
        assertNoApprovedClaim(report);
        report.setStatus(ReportStatus.ARCHIVED);
        flagService.decide(id, true);
        matchDispatcher.reportWithdrawn(report.getId());
        return privateDetailOf(report);
    }

    // --- Görüntüleme ---

    /** Herkese açık detay. Yayında olmayan ilan yalnızca sahibi/yetkiliye görünür; diğerleri için 404. */
    @Transactional(readOnly = true)
    public ReportDetailResponse getPublicDetail(Long id) {
        ItemReport report = findReport(id);
        if (report.getStatus() != ReportStatus.PUBLISHED) {
            Optional<User> viewer = currentUserService.currentUserOrNull();
            boolean allowed = viewer.isPresent()
                    && (isOwner(report, viewer.get()) || accessService.canManageReport(viewer.get(), report));
            if (!allowed) {
                throw ApiException.notFound("İlan bulunamadı.");
            }
        }
        return detailOf(report);
    }

    /** Kullanıcının kendi ilanı (gizli detay ve modereasyon notu dahil). Başkasının ilanı 403. */
    @Transactional(readOnly = true)
    public MyReportDetailResponse getMyReport(Long id) {
        User user = currentUserService.requireCurrentUser();
        ItemReport report = findReport(id);
        if (!isOwner(report, user)) {
            throw ApiException.forbidden("Bu ilana erişim yetkiniz yok.");
        }
        return privateDetailOf(report);
    }

    @Transactional(readOnly = true)
    public Page<ReportSummaryResponse> listPublic(ReportFilter filter, Pageable pageable) {
        Pageable sanitized = sanitize(pageable);
        if (filter.status() != null && filter.status() != ReportStatus.PUBLISHED) {
            return Page.empty(sanitized);
        }
        Page<ItemReport> reports = reportRepository.findAll(publicSpecification(filter), sanitized);
        Map<Long, String> previews = new HashMap<>();
        if (reports.hasContent()) {
            photoRepository.findPreviews(reports.map(ItemReport::getId).getContent())
                    .forEach(row -> previews.putIfAbsent(row.getReportId(), row.getPreview()));
        }
        return reports.map(r -> ReportSummaryResponse.of(r).withPreviewImage(previews.get(r.getId())));
    }

    @Transactional(readOnly = true)
    public Page<ReportSummaryResponse> listMy(Pageable pageable) {
        User user = currentUserService.requireCurrentUser();
        return reportRepository.findByReporterId(user.getId(), sanitize(pageable)).map(ReportSummaryResponse::of);
    }

    @Transactional(readOnly = true)
    public Page<ReportSummaryResponse> listInstitutionReports(Long institutionId, Pageable pageable) {
        User user = currentUserService.requireCurrentUser();
        institutionRepository.findById(institutionId)
                .orElseThrow(() -> ApiException.notFound("Kurum bulunamadı."));
        accessService.assertCanManageInstitution(user, institutionId);
        return reportRepository.findByInstitutionId(institutionId, sanitize(pageable)).map(ReportSummaryResponse::of);
    }

    @Transactional(readOnly = true)
    public Page<ReportSummaryResponse> listPending(Pageable pageable) {
        User user = currentUserService.requireCurrentUser();
        List<Long> managedIds = List.of();
        if (!CurrentUserService.isSuperAdmin(user)) {
            managedIds = accessService.managedInstitutionIds(user.getId());
            if (managedIds.isEmpty()) {
                throw ApiException.forbidden("İnceleme kuyruğuna erişim yetkiniz yok.");
            }
        }
        final List<Long> scope = managedIds;
        Specification<ItemReport> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("status"), ReportStatus.PENDING_REVIEW));
            if (!CurrentUserService.isSuperAdmin(user)) {
                predicates.add(root.get("institution").get("id").in(scope));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        return reportRepository.findAll(spec, sanitize(pageable)).map(ReportSummaryResponse::of);
    }

    @Transactional(readOnly = true)
    public MyReportDetailResponse getAdminDetail(Long id) {
        User user = currentUserService.requireCurrentUser();
        ItemReport report = findReport(id);
        accessService.assertCanManageReport(user, report);
        return privateDetailOf(report);
    }

    // --- Moderasyon ---

    @Transactional
    public MyReportDetailResponse approve(Long id, String note) {
        User user = currentUserService.requireCurrentUser();
        ItemReport report = lockReport(id);
        accessService.assertCanManageReport(user, report);
        boolean flagged = report.getStatus() == ReportStatus.PUBLISHED && flagService.hasOpen(id);
        if (report.getStatus() != ReportStatus.PENDING_REVIEW && !flagged) {
            throw ApiException.conflict("Yalnızca inceleme bekleyen veya bildirilen ilanlar onaylanabilir.");
        }
        flagService.decide(id, false);
        report.setModerationNote(trimToNull(note));
        if (flagged) {
            return privateDetailOf(report);
        }
        report.setStatus(ReportStatus.PUBLISHED);
        // Bildirimle gizlenen ilan geri açılınca listenin başına taşınmaz.
        if (report.getPublishedAt() == null) {
            report.setPublishedAt(Instant.now());
        }
        matchDispatcher.reportPublished(report.getId());
        notifyReviewed(report, user, true);
        return privateDetailOf(report);
    }

    @Transactional
    public MyReportDetailResponse reject(Long id, String note) {
        User user = currentUserService.requireCurrentUser();
        ItemReport report = lockReport(id);
        accessService.assertCanManageReport(user, report);
        if (report.getStatus() != ReportStatus.PENDING_REVIEW
                && !(report.getStatus() == ReportStatus.PUBLISHED && flagService.hasOpen(id))) {
            throw ApiException.conflict("Yalnızca inceleme bekleyen veya bildirilen ilanlar reddedilebilir.");
        }
        assertNoApprovedClaim(report);
        flagService.decide(id, true);
        report.setStatus(ReportStatus.REJECTED);
        report.setPublishedAt(null);
        report.setModerationNote(trimToNull(note));
        matchDispatcher.reportWithdrawn(report.getId());
        notifyReviewed(report, user, false);
        return privateDetailOf(report);
    }

    // --- Yardımcılar ---

    /** Kendi ilanını inceleyen yöneticiye bildirim gönderilmez. */
    private void notifyReviewed(ItemReport report, User reviewer, boolean approved) {
        if (!isOwner(report, reviewer)) {
            notificationService.notifyReportReviewed(report, approved);
        }
    }

    private ItemReport findReport(Long id) {
        return reportRepository.findById(id).orElseThrow(() -> ApiException.notFound("İlan bulunamadı."));
    }

    /** İlan satırını kilitleyip yükler; talep onayı ve teslim aynı satırı kilitlediği için serileşir. */
    private ItemReport lockReport(Long id) {
        reportRepository.findForClaimUpdateById(id);
        return findReport(id);
    }

    /** Onaylı talebi olan ilan değişirse teslim tamamlanamaz; önce teslim yapılmalı veya onay geri alınmalıdır. */
    private void assertNoApprovedClaim(ItemReport report) {
        if (claimRepository.existsByItemReportIdAndStatus(report.getId(), ClaimStatus.APPROVED)) {
            throw ApiException.conflict("Bu ilan için onaylanmış bir sahiplik talebi var. "
                    + "Önce teslim tamamlanmalı veya onay geri alınmalıdır.");
        }
    }

    private ReportDetailResponse detailOf(ItemReport report) {
        List<PhotoResponse> photos = photoRepository.findByItemReportIdOrderByDisplayOrderAsc(report.getId())
                .stream().map(PhotoResponse::of).toList();
        return ReportDetailResponse.of(report, photos);
    }

    private MyReportDetailResponse privateDetailOf(ItemReport report) {
        List<ReportPhoto> photos = photoRepository.findByItemReportIdOrderByDisplayOrderAsc(report.getId());
        return MyReportDetailResponse.of(report, photos);
    }

    /** Konum, marka, renk ve model de herkese açıktır; başlık ve açıklama gibi kişisel veri için taranır. */
    private Optional<String> violationOf(ItemReport report) {
        return moderationService.firstViolation(report.getTitle(), report.getDescription())
                .or(() -> ReportModerationService.containsPersonalData(report.getLocation(), report.getBrand(),
                        report.getColor(), report.getModel())
                        ? Optional.of("Konum, marka, renk veya model alanında kişisel bilgi bulunuyor.")
                        : Optional.empty());
    }

    private static boolean isOwner(ItemReport report, User user) {
        return report.getReporter() != null && report.getReporter().getId().equals(user.getId());
    }

    private static boolean isReadOnly(ReportStatus status) {
        return status == ReportStatus.CLOSED || status == ReportStatus.ARCHIVED;
    }

    private static Instant validateIncidentAt(Instant incidentAt) {
        if (incidentAt.isAfter(Instant.now().plus(FUTURE_TOLERANCE))) {
            throw ApiException.badRequest("Olay tarihi gelecekte olamaz.");
        }
        return incidentAt;
    }

    private Category resolveSubCategory(Long subCategoryId, Category category) {
        if (subCategoryId == null) {
            return null;
        }
        Category subCategory = categoryService.requireUsableCategory(subCategoryId);
        if (subCategory.getParentCategory() == null
                || !subCategory.getParentCategory().getId().equals(category.getId())) {
            throw ApiException.badRequest("Alt kategori seçilen üst kategoriye ait değil.");
        }
        return subCategory;
    }

    private Institution resolveInstitution(Long institutionId) {
        if (institutionId == null) {
            return null;
        }
        Institution institution = institutionRepository.findById(institutionId)
                .orElseThrow(() -> ApiException.notFound("Kurum bulunamadı."));
        if (institution.getStatus() != Institution.InstitutionStatus.ACTIVE) {
            throw ApiException.badRequest("Pasif bir kurum seçilemez.");
        }
        return institution;
    }

    private static void applyContent(ItemReport report, String title, String description, String location,
                                     String brand, String color, String model, String distinguishingFeatures) {
        report.setTitle(title.trim());
        report.setDescription(description.trim());
        report.setLocation(location.trim());
        report.setBrand(trimToNull(brand));
        report.setColor(trimToNull(color));
        report.setModel(trimToNull(model));
        report.setDistinguishingFeatures(trimToNull(distinguishingFeatures));
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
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

    private static Specification<ItemReport> publicSpecification(ReportFilter filter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            // Herkese açık arama daima yalnızca yayınlanmış ilanları döner.
            predicates.add(cb.equal(root.get("status"), ReportStatus.PUBLISHED));
            if (filter.type() != null) {
                predicates.add(cb.equal(root.get("type"), filter.type()));
            }
            Join<ItemReport, Category> categoryJoin = null;
            if (filter.categoryId() != null) {
                categoryJoin = root.join("category", JoinType.LEFT);
                Join<Category, Category> parentJoin = categoryJoin.join("parentCategory", JoinType.LEFT);
                predicates.add(cb.or(
                        cb.equal(categoryJoin.get("id"), filter.categoryId()),
                        cb.equal(parentJoin.get("id"), filter.categoryId())));
            }
            if (filter.subCategoryId() != null) {
                if (categoryJoin == null) {
                    categoryJoin = root.join("category", JoinType.LEFT);
                }
                Join<ItemReport, Category> subJoin = root.join("subCategory", JoinType.LEFT);
                predicates.add(cb.or(
                        cb.equal(subJoin.get("id"), filter.subCategoryId()),
                        cb.equal(categoryJoin.get("id"), filter.subCategoryId())));
            }
            if (filter.institutionId() != null) {
                predicates.add(cb.equal(root.get("institution").get("id"), filter.institutionId()));
            }
            if (hasText(filter.location())) {
                predicates.add(contains(cb, root.get("location"), SearchText.fold(filter.location().trim())));
            }
            if (hasText(filter.brand())) {
                predicates.add(contains(cb, root.get("brand"), SearchText.fold(filter.brand().trim())));
            }
            if (hasText(filter.color())) {
                predicates.add(contains(cb, root.get("color"), SearchText.fold(filter.color().trim())));
            }
            if (filter.incidentFrom() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("incidentAt"), filter.incidentFrom()));
            }
            if (filter.incidentTo() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("incidentAt"), filter.incidentTo()));
            }
            if (hasText(filter.q())) {
                // Her kelime ilanın herkese açık alanlarından en az birinde geçmelidir.
                // Ayırt edici özellikler gizlidir; arama sonucuyla sızmasın diye burada aranmaz.
                for (String word : SearchText.words(filter.q())) {
                    predicates.add(cb.or(
                            contains(cb, root.get("title"), word),
                            contains(cb, root.get("description"), word),
                            contains(cb, root.get("brand"), word),
                            contains(cb, root.get("model"), word),
                            contains(cb, root.get("color"), word),
                            contains(cb, root.get("location"), word)));
                }
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    /** Türkçe harf ve büyük/küçük harf farkı gözetmeden "içerir" koşulu; aranan metin sadeleştirilmiş gelmelidir. */
    private static Predicate contains(CriteriaBuilder cb, Expression<String> column, String foldedText) {
        Expression<String> foldedColumn = cb.lower(cb.function("translate", String.class, column,
                cb.literal(SearchText.FROM), cb.literal(SearchText.TO)));
        return cb.like(foldedColumn, "%" + escapeLike(foldedText) + "%", '\\');
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
