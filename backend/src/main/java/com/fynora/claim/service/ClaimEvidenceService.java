package com.fynora.claim.service;

import com.fynora.claim.dto.ClaimEvidenceResponse;
import com.fynora.claim.entity.ClaimEvidence;
import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.claim.repository.ClaimEvidenceRepository;
import com.fynora.claim.repository.OwnershipClaimRepository;
import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.fynora.security.CurrentUserService;
import com.fynora.storage.ImageMetadataCleaner;
import com.fynora.storage.ImageTypeDetector;
import com.fynora.storage.ImageTypeDetector.ImageType;
import com.fynora.storage.StorageProperties;
import com.fynora.storage.StorageService;
import com.fynora.user.entity.User;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Set;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * Talebe eklenen dosya kanıtlarının yüklenmesi ve yetkili kişilerce indirilmesi.
 * Kanıtlar özel veridir; yalnızca talep sahibi ve ilgili kurumun yöneticisi/SUPER_ADMIN erişebilir.
 */
@Service
public class ClaimEvidenceService {

    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of("image/jpeg", "image/png", "image/webp");
    private static final int MAX_DESCRIPTION_LENGTH = 1000;

    private final OwnershipClaimRepository claimRepository;
    private final ClaimEvidenceRepository evidenceRepository;
    private final StorageService storageService;
    private final StorageProperties storageProperties;
    private final ClaimAccessService accessService;
    private final ClaimResponseMapper mapper;
    private final CurrentUserService currentUserService;

    public ClaimEvidenceService(OwnershipClaimRepository claimRepository,
                                ClaimEvidenceRepository evidenceRepository,
                                StorageService storageService,
                                StorageProperties storageProperties,
                                ClaimAccessService accessService,
                                ClaimResponseMapper mapper,
                                CurrentUserService currentUserService) {
        this.claimRepository = claimRepository;
        this.evidenceRepository = evidenceRepository;
        this.storageService = storageService;
        this.storageProperties = storageProperties;
        this.accessService = accessService;
        this.mapper = mapper;
        this.currentUserService = currentUserService;
    }

    @Transactional
    public ClaimEvidenceResponse addFileEvidence(Long claimId, MultipartFile file, String description) {
        User user = currentUserService.requireCurrentUser();
        OwnershipClaim claim = claimRepository.findForUpdateById(claimId)
                .orElseThrow(() -> ApiException.notFound("Sahiplik talebi bulunamadı."));
        if (claim.getClaimant() == null || !claim.getClaimant().getId().equals(user.getId())) {
            throw ApiException.forbidden("Bu talebe kanıt ekleme yetkiniz yok.");
        }
        if (claim.getStatus() != ClaimStatus.PENDING) {
            throw ApiException.conflict("Yalnızca bekleyen taleplere yeni kanıt eklenebilir.");
        }
        String validDescription = validateDescription(description);
        if (evidenceRepository.countByClaimId(claimId) >= ClaimService.MAX_EVIDENCES) {
            throw ApiException.badRequest("Bir talep için en fazla " + ClaimService.MAX_EVIDENCES
                    + " kanıt eklenebilir.");
        }
        byte[] content = validateAndRead(file);
        ImageType type = ImageTypeDetector.detect(content);
        if (type == null) {
            throw ApiException.badRequest("Dosya içeriği desteklenen bir görsel türü (JPEG, PNG, WEBP) değil.");
        }
        String declared = file.getContentType();
        if (declared == null || !type.contentType().equals(declared.toLowerCase())) {
            throw ApiException.badRequest("Dosya türü ile içerik uyuşmuyor.");
        }
        byte[] cleaned;
        try {
            cleaned = ImageMetadataCleaner.clean(content, type);
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("Görsel dosyası bozuk veya eksik; lütfen başka bir fotoğraf deneyin.");
        }
        String storageKey = storageService.store(cleaned, type.extension());
        ClaimEvidence evidence = new ClaimEvidence();
        evidence.setClaim(claim);
        evidence.setDescription(validDescription);
        evidence.setStorageKey(storageKey);
        evidence.setContentType(type.contentType());
        try {
            ClaimEvidence saved = evidenceRepository.saveAndFlush(evidence);
            return mapper.toEvidenceResponse(claimId, saved);
        } catch (RuntimeException e) {
            storageService.delete(storageKey);
            throw e;
        }
    }

    @Transactional(readOnly = true)
    public EvidenceContent loadEvidence(Long claimId, Long evidenceId) {
        User user = currentUserService.requireCurrentUser();
        OwnershipClaim claim = claimRepository.findById(claimId)
                .orElseThrow(() -> ApiException.notFound("Sahiplik talebi bulunamadı."));
        boolean owner = claim.getClaimant() != null && claim.getClaimant().getId().equals(user.getId());
        if (!owner && !accessService.canManageClaim(user, claim)) {
            throw ApiException.forbidden("Bu kanıta erişim yetkiniz yok.");
        }
        ClaimEvidence evidence = evidenceRepository.findByIdAndClaimId(evidenceId, claimId)
                .orElseThrow(() -> ApiException.notFound("Kanıt bulunamadı."));
        if (evidence.getStorageKey() == null || evidence.getStorageKey().isBlank()) {
            throw ApiException.badRequest("Bu kanıt bir dosya içermiyor.");
        }
        byte[] content = storageService.load(evidence.getStorageKey());
        return new EvidenceContent(content, evidence.getContentType());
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
            throw ApiException.badRequest("Yalnızca JPEG, PNG ve WEBP kanıt dosyaları yüklenebilir.");
        }
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException("Yüklenen dosya okunamadı.", e);
        }
    }

    private static String validateDescription(String description) {
        if (description == null || description.isBlank()) {
            throw ApiException.badRequest("Kanıt açıklaması boş bırakılamaz.");
        }
        String trimmed = description.trim();
        if (trimmed.length() > MAX_DESCRIPTION_LENGTH) {
            throw ApiException.badRequest("Kanıt açıklaması en fazla " + MAX_DESCRIPTION_LENGTH
                    + " karakter olabilir.");
        }
        return trimmed;
    }

    /** İndirilecek kanıt içeriği. */
    public record EvidenceContent(byte[] bytes, String contentType) {
    }
}
