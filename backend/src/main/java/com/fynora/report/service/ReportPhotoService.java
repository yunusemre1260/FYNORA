package com.fynora.report.service;

import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.fynora.institution.service.InstitutionAccessService;
import com.fynora.report.dto.PhotoResponse;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ReportPhoto;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.report.repository.ReportFlagRepository;
import com.fynora.report.repository.ReportPhotoRepository;
import com.fynora.security.CurrentUserService;
import com.fynora.storage.ImageMetadataCleaner;
import com.fynora.storage.ImageTypeDetector;
import com.fynora.storage.ImageTypeDetector.ImageType;
import com.fynora.storage.PhotoPreview;
import com.fynora.storage.StorageProperties;
import com.fynora.storage.StorageService;
import com.fynora.user.entity.User;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Optional;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * İlan fotoğraflarının yüklenmesi, servis edilmesi ve silinmesi.
 *
 * <ul>
 *   <li>Yükleme/silme yalnızca ilan sahibi veya ilanı yönetme yetkisi olan kişilerce yapılabilir.</li>
 *   <li>Dosya türü hem bildirilen MIME hem de içerik imzası (magic bytes) ile doğrulanır.</li>
 *   <li>Dosya adı istemciden alınmaz; depolama anahtarı rastgele üretilir.</li>
 * </ul>
 */
@Service
public class ReportPhotoService {

    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of("image/jpeg", "image/png", "image/webp");
    private static final int MAX_CAPTION_LENGTH = 255;

    private final ItemReportRepository reportRepository;
    private final ReportPhotoRepository photoRepository;
    private final StorageService storageService;
    private final StorageProperties storageProperties;
    private final InstitutionAccessService accessService;
    private final CurrentUserService currentUserService;
    private final ReportFlagRepository flagRepository;

    public ReportPhotoService(ItemReportRepository reportRepository,
                              ReportPhotoRepository photoRepository,
                              StorageService storageService,
                              StorageProperties storageProperties,
                              InstitutionAccessService accessService,
                              CurrentUserService currentUserService, ReportFlagRepository flagRepository) {
        this.reportRepository = reportRepository;
        this.photoRepository = photoRepository;
        this.storageService = storageService;
        this.storageProperties = storageProperties;
        this.accessService = accessService;
        this.currentUserService = currentUserService;
        this.flagRepository = flagRepository;
    }

    @Transactional
    public PhotoResponse upload(Long reportId, MultipartFile file, String caption) {
        User user = currentUserService.requireCurrentUser();
        ItemReport report = findReport(reportId);
        boolean owner = isOwner(report, user);
        if (!owner && !accessService.canManageReport(user, report)) {
            throw ApiException.forbidden("Bu ilana fotoğraf ekleme yetkiniz yok.");
        }
        if (isReadOnly(report.getStatus())) {
            throw ApiException.conflict("Bu durumdaki ilana fotoğraf eklenemez.");
        }
        byte[] content = validateAndRead(file);
        ImageType type = detectType(content);
        validateDeclaredContentType(file.getContentType(), type);

        if (photoRepository.countByItemReportId(reportId) >= storageProperties.maxPhotosPerReport()) {
            throw ApiException.badRequest("Bir ilan için en fazla " + storageProperties.maxPhotosPerReport()
                    + " fotoğraf yüklenebilir.");
        }
        int nextOrder = photoRepository.findTopByItemReportIdOrderByDisplayOrderDesc(reportId)
                .map(existing -> existing.getDisplayOrder() + 1)
                .orElse(0);

        String storageKey = storageService.store(withoutMetadata(content, type), type.extension());
        ReportPhoto photo = new ReportPhoto();
        photo.setItemReport(report);
        photo.setStorageKey(storageKey);
        photo.setContentType(type.contentType());
        photo.setDisplayOrder(nextOrder);
        photo.setCaption(validateCaption(caption));
        photo.setPreview(PhotoPreview.of(content));
        try {
            // Hemen flush: veritabanı hatasında depolamaya yazılan dosya geri alınır.
            ReportPhoto saved = photoRepository.saveAndFlush(photo);
            flagRepository.markDecidedStale(reportId);
            return PhotoResponse.of(saved);
        } catch (RuntimeException e) {
            storageService.delete(storageKey);
            throw e;
        }
    }

    /** Fotoğraf içeriğini döner. Yayında olmayan ilanın fotoğrafı yalnızca sahibi/yetkililere açıktır. */
    @Transactional(readOnly = true)
    public PhotoContent load(Long reportId, Long photoId) {
        ItemReport report = findReport(reportId);
        ReportPhoto photo = photoRepository.findByIdAndItemReportId(photoId, reportId)
                .orElseThrow(() -> ApiException.notFound("Fotoğraf bulunamadı."));
        if (report.getStatus() != ReportStatus.PUBLISHED) {
            Optional<User> viewer = currentUserService.currentUserOrNull();
            boolean allowed = viewer.isPresent()
                    && (isOwner(report, viewer.get()) || accessService.canManageReport(viewer.get(), report));
            if (!allowed) {
                throw ApiException.notFound("Fotoğraf bulunamadı.");
            }
        }
        byte[] content = storageService.load(photo.getStorageKey());
        return new PhotoContent(content, photo.getContentType());
    }

    @Transactional
    public void delete(Long reportId, Long photoId) {
        User user = currentUserService.requireCurrentUser();
        ItemReport report = findReport(reportId);
        boolean owner = isOwner(report, user);
        if (!owner && !accessService.canManageReport(user, report)) {
            throw ApiException.forbidden("Bu fotoğrafı silme yetkiniz yok.");
        }
        if (isReadOnly(report.getStatus())) {
            throw ApiException.conflict("Bu durumdaki ilanın fotoğrafları silinemez.");
        }
        ReportPhoto photo = photoRepository.findByIdAndItemReportId(photoId, reportId)
                .orElseThrow(() -> ApiException.notFound("Fotoğraf bulunamadı."));
        String storageKey = photo.getStorageKey();
        // Önce veritabanı kaydı silinip flush edilir; başarısız olursa dosyaya dokunulmaz.
        photoRepository.delete(photo);
        photoRepository.flush();
        storageService.delete(storageKey);
    }

    private ItemReport findReport(Long reportId) {
        return reportRepository.findById(reportId).orElseThrow(() -> ApiException.notFound("İlan bulunamadı."));
    }

    private byte[] validateAndRead(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getSize() == 0) {
            throw ApiException.badRequest("Dosya boş olamaz.");
        }
        if (file.getSize() > storageProperties.maxFileSize().toBytes()) {
            throw new ApiException(ErrorCode.PAYLOAD_TOO_LARGE,
                    "Dosya boyutu en fazla " + storageProperties.maxFileSize() + " olabilir.");
        }
        String declared = file.getContentType();
        if (declared == null || !ALLOWED_CONTENT_TYPES.contains(declared.toLowerCase())) {
            throw ApiException.badRequest("Yalnızca JPEG, PNG ve WEBP fotoğraflar yüklenebilir.");
        }
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Yüklenen dosya okunamadı.", e);
        }
    }

    /** Konum gibi gizli bilgiler herkese açık fotoğrafta yayınlanmasın diye saklamadan önce silinir. */
    private static byte[] withoutMetadata(byte[] content, ImageType type) {
        try {
            return ImageMetadataCleaner.clean(content, type);
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("Görsel dosyası bozuk veya eksik; lütfen başka bir fotoğraf deneyin.");
        }
    }

    private static ImageType detectType(byte[] content) {
        ImageType detected = ImageTypeDetector.detect(content);
        if (detected == null) {
            throw ApiException.badRequest("Dosya içeriği desteklenen bir görsel türü (JPEG, PNG, WEBP) değil.");
        }
        return detected;
    }

    private static void validateDeclaredContentType(String declared, ImageType detected) {
        if (declared == null || !detected.contentType().equals(declared.toLowerCase())) {
            throw ApiException.badRequest("Dosya türü ile içerik uyuşmuyor.");
        }
    }

    private static String validateCaption(String caption) {
        if (caption == null) {
            return null;
        }
        String trimmed = caption.trim();
        if (trimmed.length() > MAX_CAPTION_LENGTH) {
            throw ApiException.badRequest("Fotoğraf açıklaması en fazla 255 karakter olabilir.");
        }
        if (ReportModerationService.containsPersonalData(trimmed)) {
            throw ApiException.badRequest("Fotoğraf açıklamasına telefon, e-posta, kimlik veya hesap numarası yazmayın.");
        }
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static boolean isOwner(ItemReport report, User user) {
        return report.getReporter() != null && report.getReporter().getId().equals(user.getId());
    }

    private static boolean isReadOnly(ReportStatus status) {
        return status == ReportStatus.CLOSED || status == ReportStatus.ARCHIVED;
    }

    /** Servis edilecek fotoğraf içeriği. */
    public record PhotoContent(byte[] bytes, String contentType) {
    }
}
