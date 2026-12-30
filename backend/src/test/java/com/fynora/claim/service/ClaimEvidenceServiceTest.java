package com.fynora.claim.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fynora.claim.dto.ClaimEvidenceResponse;
import com.fynora.claim.entity.ClaimEvidence;
import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.claim.repository.ClaimEvidenceRepository;
import com.fynora.claim.repository.OwnershipClaimRepository;
import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.fynora.handover.repository.HandoverRepository;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.security.CurrentUserService;
import com.fynora.storage.StorageProperties;
import com.fynora.storage.StorageService;
import com.fynora.user.entity.User;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.util.unit.DataSize;

@ExtendWith(MockitoExtension.class)
class ClaimEvidenceServiceTest {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x04, 0x01, 0x02,
            (byte) 0xFF, (byte) 0xDA, 0x00, 0x02, 0x11, (byte) 0xFF, (byte) 0xD9};

    @Mock
    private OwnershipClaimRepository claimRepository;
    @Mock
    private ClaimEvidenceRepository evidenceRepository;
    @Mock
    private HandoverRepository handoverRepository;
    @Mock
    private StorageService storageService;
    @Mock
    private ClaimAccessService accessService;
    @Mock
    private CurrentUserService currentUserService;

    private ClaimEvidenceService service;

    @BeforeEach
    void setUp() {
        ClaimResponseMapper mapper = new ClaimResponseMapper(evidenceRepository, handoverRepository,
                org.mockito.Mockito.mock(com.fynora.claim.repository.DirectHandoverRepository.class));
        service = new ClaimEvidenceService(claimRepository, evidenceRepository, storageService,
                new StorageProperties(Path.of("target/test-uploads"), DataSize.ofBytes(1024), 5),
                accessService, mapper, currentUserService);
        lenient().when(storageService.store(any(), anyString())).thenReturn("2026/12/evidence.jpg");
    }

    @Test
    void addFileEvidence_validJpegByOwner_storesFileAndSavesEvidence() {
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L), ClaimStatus.PENDING);
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(7L));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(claim));
        when(evidenceRepository.countByClaimId(50L)).thenReturn(0L);
        when(evidenceRepository.saveAndFlush(any(ClaimEvidence.class))).thenAnswer(inv -> {
            ClaimEvidence evidence = inv.getArgument(0);
            ReflectionTestUtils.setField(evidence, "id", 9L);
            return evidence;
        });
        MockMultipartFile file = new MockMultipartFile("file", "satici.jpg", "image/jpeg", JPEG);

        ClaimEvidenceResponse response = service.addFileEvidence(50L, file, "  satış fişi  ");

        verify(storageService).store(JPEG, "jpg");
        assertThat(response.id()).isEqualTo(9L);
        assertThat(response.description()).isEqualTo("satış fişi");
        assertThat(response.file()).isTrue();
        assertThat(response.downloadUrl()).isEqualTo("/api/claims/50/evidences/9");
    }

    @Test
    void addFileEvidence_byNonOwner_isForbidden() {
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(8L));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(sampleClaim(50L, sampleUser(7L), ClaimStatus.PENDING)));
        MockMultipartFile file = new MockMultipartFile("file", "a.jpg", "image/jpeg", JPEG);

        assertThatThrownBy(() -> service.addFileEvidence(50L, file, "kanıt"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
        verify(storageService, never()).store(any(), anyString());
    }

    @Test
    void addFileEvidence_afterDecision_returnsConflict() {
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(7L));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(sampleClaim(50L, sampleUser(7L), ClaimStatus.APPROVED)));
        MockMultipartFile file = new MockMultipartFile("file", "a.jpg", "image/jpeg", JPEG);

        assertThatThrownBy(() -> service.addFileEvidence(50L, file, "kanıt"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
    }

    @Test
    void addFileEvidence_blankDescription_isRejected() {
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(7L));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(sampleClaim(50L, sampleUser(7L), ClaimStatus.PENDING)));
        MockMultipartFile file = new MockMultipartFile("file", "a.jpg", "image/jpeg", JPEG);

        assertThatThrownBy(() -> service.addFileEvidence(50L, file, "   "))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void addFileEvidence_invalidMimeOrDisguisedContent_isRejected() {
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(7L));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(sampleClaim(50L, sampleUser(7L), ClaimStatus.PENDING)));
        when(evidenceRepository.countByClaimId(50L)).thenReturn(0L);

        MockMultipartFile pdf = new MockMultipartFile("file", "a.pdf", "application/pdf", JPEG);
        assertThatThrownBy(() -> service.addFileEvidence(50L, pdf, "kanıt"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);

        MockMultipartFile disguised = new MockMultipartFile("file", "a.png", "image/png", JPEG);
        assertThatThrownBy(() -> service.addFileEvidence(50L, disguised, "kanıt"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);

        MockMultipartFile empty = new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[0]);
        assertThatThrownBy(() -> service.addFileEvidence(50L, empty, "kanıt"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void addFileEvidence_oversizedFile_returnsPayloadTooLarge() {
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(7L));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(sampleClaim(50L, sampleUser(7L), ClaimStatus.PENDING)));
        when(evidenceRepository.countByClaimId(50L)).thenReturn(0L);
        MockMultipartFile big = new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[2048]);

        assertThatThrownBy(() -> service.addFileEvidence(50L, big, "kanıt"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.PAYLOAD_TOO_LARGE);
    }

    @Test
    void addFileEvidence_whenLimitReached_isRejected() {
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(7L));
        when(claimRepository.findForUpdateById(50L)).thenReturn(Optional.of(sampleClaim(50L, sampleUser(7L), ClaimStatus.PENDING)));
        when(evidenceRepository.countByClaimId(50L)).thenReturn(
                5L);
        MockMultipartFile file = new MockMultipartFile("file", "a.jpg", "image/jpeg", JPEG);

        assertThatThrownBy(() -> service.addFileEvidence(50L, file, "kanıt"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void loadEvidence_ownerAndManagerCanDownload_othersAreForbidden() {
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L), ClaimStatus.PENDING);
        ClaimEvidence fileEvidence = sampleEvidence(9L, "2026/12/evidence.jpg");

        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(7L));
        when(claimRepository.findById(50L)).thenReturn(Optional.of(claim));
        when(evidenceRepository.findByIdAndClaimId(9L, 50L)).thenReturn(Optional.of(fileEvidence));
        when(storageService.load("2026/12/evidence.jpg")).thenReturn(JPEG);

        ClaimEvidenceService.EvidenceContent ownerContent = service.loadEvidence(50L, 9L);
        assertThat(ownerContent.bytes()).isEqualTo(JPEG);

        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(9L));
        when(accessService.canManageClaim(any(), any())).thenReturn(true);
        assertThat(service.loadEvidence(50L, 9L).contentType()).isEqualTo("image/jpeg");

        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(10L));
        when(accessService.canManageClaim(any(), any())).thenReturn(false);
        assertThatThrownBy(() -> service.loadEvidence(50L, 9L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    void loadEvidence_textOnlyEvidence_returnsValidationError() {
        OwnershipClaim claim = sampleClaim(50L, sampleUser(7L), ClaimStatus.PENDING);
        when(currentUserService.requireCurrentUser()).thenReturn(sampleUser(7L));
        when(claimRepository.findById(50L)).thenReturn(Optional.of(claim));
        when(evidenceRepository.findByIdAndClaimId(9L, 50L)).thenReturn(Optional.of(sampleEvidence(9L, null)));

        assertThatThrownBy(() -> service.loadEvidence(50L, 9L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    private static ClaimEvidence sampleEvidence(Long id, String storageKey) {
        ClaimEvidence evidence = new ClaimEvidence();
        ReflectionTestUtils.setField(evidence, "id", id);
        evidence.setDescription("kanıt");
        evidence.setStorageKey(storageKey);
        evidence.setContentType("image/jpeg");
        return evidence;
    }

    private static OwnershipClaim sampleClaim(Long id, User claimant, ClaimStatus status) {
        OwnershipClaim claim = new OwnershipClaim();
        ReflectionTestUtils.setField(claim, "id", id);
        claim.setClaimant(claimant);
        ItemReport report = new ItemReport();
        ReflectionTestUtils.setField(report, "id", 10L);
        report.setTitle("İlan");
        report.setType(ReportType.FOUND);
        report.setStatus(ReportStatus.PUBLISHED);
        claim.setItemReport(report);
        claim.setStatus(status);
        claim.setJustification("açıklama");
        claim.setVerificationDetails("doğrulama");
        return claim;
    }

    private static User sampleUser(Long id) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", id);
        user.setFullName("Kullanıcı " + id);
        user.setEmail("user" + id + "@example.com");
        user.setGlobalRole(User.GlobalRole.USER);
        return user;
    }
}
