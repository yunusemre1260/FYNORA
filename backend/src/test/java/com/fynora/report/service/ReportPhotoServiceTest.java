package com.fynora.report.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.fynora.institution.entity.Institution;
import com.fynora.institution.entity.InstitutionMembership;
import com.fynora.institution.repository.InstitutionMembershipRepository;
import com.fynora.institution.service.InstitutionAccessService;
import com.fynora.report.dto.PhotoResponse;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.report.entity.ReportPhoto;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.report.repository.ReportPhotoRepository;
import com.fynora.security.CurrentUserService;
import com.fynora.storage.StorageProperties;
import com.fynora.storage.StorageService;
import com.fynora.user.entity.User;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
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
class ReportPhotoServiceTest {

    private static final byte[] JPEG_BYTES = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x04, 0x01, 0x02,
            (byte) 0xFF, (byte) 0xDA, 0x00, 0x02, 0x11, (byte) 0xFF, (byte) 0xD9};
    private static final byte[] PNG_BYTES = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
            0, 0, 0, 0, 0x49, 0x45, 0x4E, 0x44, (byte) 0xAE, 0x42, 0x60, (byte) 0x82};

    @Mock
    private ItemReportRepository reportRepository;
    @Mock
    private ReportPhotoRepository photoRepository;
    @Mock
    private StorageService storageService;
    @Mock
    private InstitutionMembershipRepository membershipRepository;
    @Mock
    private CurrentUserService currentUserService;

    private ReportPhotoService photoService;

    @BeforeEach
    void setUp() {
        StorageProperties properties = new StorageProperties(Path.of("target/test-uploads"), DataSize.ofBytes(1024), 2);
        photoService = new ReportPhotoService(reportRepository, photoRepository, storageService, properties,
                new InstitutionAccessService(membershipRepository), currentUserService,
                org.mockito.Mockito.mock(com.fynora.report.repository.ReportFlagRepository.class));
        lenient().when(storageService.store(any(), anyString())).thenReturn("2026/12/generated.jpg");
    }

    @Test
    void upload_validJpeg_byOwner_savesMetadataAndStoresFile() {
        ItemReport report = report(50L, user(7L, User.GlobalRole.USER), null, ReportStatus.PUBLISHED);
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(reportRepository.findById(50L)).thenReturn(Optional.of(report));
        when(photoRepository.countByItemReportId(50L)).thenReturn(0L);
        when(photoRepository.findTopByItemReportIdOrderByDisplayOrderDesc(50L)).thenReturn(Optional.empty());
        when(photoRepository.saveAndFlush(any(ReportPhoto.class))).thenAnswer(inv -> {
            ReportPhoto photo = inv.getArgument(0);
            ReflectionTestUtils.setField(photo, "id", 9L);
            return photo;
        });
        MockMultipartFile file = new MockMultipartFile("file", "../../evil.exe", "image/jpeg", JPEG_BYTES);

        PhotoResponse response = photoService.upload(50L, file, "  önden görünüm ");

        verify(storageService).store(JPEG_BYTES, "jpg");
        assertThat(response.id()).isEqualTo(9L);
        assertThat(response.contentType()).isEqualTo("image/jpeg");
        assertThat(response.caption()).isEqualTo("önden görünüm");
        assertThat(response.displayOrder()).isZero();
        assertThat(response.url()).isEqualTo("/api/reports/50/photos/9");
    }

    @Test
    void upload_invalidMimeType_isRejected() {
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(reportRepository.findById(50L))
                .thenReturn(Optional.of(report(50L, user(7L, User.GlobalRole.USER), null, ReportStatus.PUBLISHED)));
        MockMultipartFile file = new MockMultipartFile("file", "a.pdf", "application/pdf", JPEG_BYTES);

        assertThatThrownBy(() -> photoService.upload(50L, file, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
        verify(storageService, never()).store(any(), anyString());
    }

    @Test
    void upload_wrongExtensionDisguisedAsPngWithJpegContent_isRejected() {
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(reportRepository.findById(50L))
                .thenReturn(Optional.of(report(50L, user(7L, User.GlobalRole.USER), null, ReportStatus.PUBLISHED)));
        MockMultipartFile file = new MockMultipartFile("file", "photo.png", "image/png", JPEG_BYTES);

        assertThatThrownBy(() -> photoService.upload(50L, file, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void upload_nonImageContentClaimingJpeg_isRejected() {
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(reportRepository.findById(50L))
                .thenReturn(Optional.of(report(50L, user(7L, User.GlobalRole.USER), null, ReportStatus.PUBLISHED)));
        MockMultipartFile file = new MockMultipartFile("file", "shell.jpg", "image/jpeg",
                "not-an-image".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> photoService.upload(50L, file, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void upload_emptyFile_isRejected() {
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(reportRepository.findById(50L))
                .thenReturn(Optional.of(report(50L, user(7L, User.GlobalRole.USER), null, ReportStatus.PUBLISHED)));
        MockMultipartFile file = new MockMultipartFile("file", "empty.jpg", "image/jpeg", new byte[0]);

        assertThatThrownBy(() -> photoService.upload(50L, file, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void upload_fileExceedingSizeLimit_returnsPayloadTooLarge() {
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(reportRepository.findById(50L))
                .thenReturn(Optional.of(report(50L, user(7L, User.GlobalRole.USER), null, ReportStatus.PUBLISHED)));
        byte[] big = new byte[2048];
        MockMultipartFile file = new MockMultipartFile("file", "big.jpg", "image/jpeg", big);

        assertThatThrownBy(() -> photoService.upload(50L, file, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.PAYLOAD_TOO_LARGE);
    }

    @Test
    void upload_whenPhotoLimitReached_isRejected() {
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(reportRepository.findById(50L))
                .thenReturn(Optional.of(report(50L, user(7L, User.GlobalRole.USER), null, ReportStatus.PUBLISHED)));
        when(photoRepository.countByItemReportId(50L)).thenReturn(2L);
        MockMultipartFile file = new MockMultipartFile("file", "a.jpg", "image/jpeg", JPEG_BYTES);

        assertThatThrownBy(() -> photoService.upload(50L, file, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void upload_byAnotherUser_isForbidden() {
        ItemReport report = report(50L, user(7L, User.GlobalRole.USER),
                institution(3L), ReportStatus.PUBLISHED);
        when(currentUserService.requireCurrentUser()).thenReturn(user(8L, User.GlobalRole.USER));
        when(reportRepository.findById(50L)).thenReturn(Optional.of(report));
        when(membershipRepository.findByUserIdAndInstitutionId(8L, 3L)).thenReturn(Optional.empty());
        MockMultipartFile file = new MockMultipartFile("file", "a.jpg", "image/jpeg", JPEG_BYTES);

        assertThatThrownBy(() -> photoService.upload(50L, file, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    void upload_byInstitutionManagerOfOwnInstitution_succeeds() {
        Institution institution = institution(3L);
        ItemReport report = report(50L, user(7L, User.GlobalRole.USER), institution, ReportStatus.PUBLISHED);
        when(currentUserService.requireCurrentUser()).thenReturn(user(9L, User.GlobalRole.USER));
        when(reportRepository.findById(50L)).thenReturn(Optional.of(report));
        when(membershipRepository.findByUserIdAndInstitutionId(9L, 3L))
                .thenReturn(Optional.of(membership(InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER, institution)));
        when(photoRepository.countByItemReportId(50L)).thenReturn(0L);
        when(photoRepository.findTopByItemReportIdOrderByDisplayOrderDesc(50L)).thenReturn(Optional.empty());
        when(photoRepository.saveAndFlush(any(ReportPhoto.class))).thenAnswer(inv -> inv.getArgument(0));
        MockMultipartFile file = new MockMultipartFile("file", "a.png", "image/png", PNG_BYTES);

        PhotoResponse response = photoService.upload(50L, file, null);

        assertThat(response.contentType()).isEqualTo("image/png");
    }

    @Test
    void delete_byAnotherUser_isForbidden_andFileIsKept() {
        ItemReport report = report(50L, user(7L, User.GlobalRole.USER), null, ReportStatus.PUBLISHED);
        when(currentUserService.requireCurrentUser()).thenReturn(user(8L, User.GlobalRole.USER));
        when(reportRepository.findById(50L)).thenReturn(Optional.of(report));

        assertThatThrownBy(() -> photoService.delete(50L, 9L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
        verify(storageService, never()).delete(anyString());
        verify(photoRepository, never()).delete(any());
    }

    @Test
    void delete_photoBelongingToAnotherReport_returnsNotFound() {
        ItemReport report = report(50L, user(7L, User.GlobalRole.USER), null, ReportStatus.PUBLISHED);
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(reportRepository.findById(50L)).thenReturn(Optional.of(report));
        when(photoRepository.findByIdAndItemReportId(9L, 50L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> photoService.delete(50L, 9L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
        verify(storageService, never()).delete(anyString());
    }

    @Test
    void delete_byOwner_removesDatabaseRowThenStorageFile() {
        ItemReport report = report(50L, user(7L, User.GlobalRole.USER), null, ReportStatus.PUBLISHED);
        ReportPhoto photo = photo(9L, report, "2026/12/file.jpg");
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(reportRepository.findById(50L)).thenReturn(Optional.of(report));
        when(photoRepository.findByIdAndItemReportId(9L, 50L)).thenReturn(Optional.of(photo));

        photoService.delete(50L, 9L);

        verify(photoRepository).delete(photo);
        verify(photoRepository).flush();
        verify(storageService).delete("2026/12/file.jpg");
    }

    @Test
    void load_publishedReportPhoto_returnsContentWithoutAuthentication() {
        ItemReport report = report(50L, user(7L, User.GlobalRole.USER), null, ReportStatus.PUBLISHED);
        when(reportRepository.findById(50L)).thenReturn(Optional.of(report));
        when(photoRepository.findByIdAndItemReportId(9L, 50L))
                .thenReturn(Optional.of(photo(9L, report, "2026/12/file.jpg")));
        when(storageService.load("2026/12/file.jpg")).thenReturn(JPEG_BYTES);

        ReportPhotoService.PhotoContent content = photoService.load(50L, 9L);

        assertThat(content.bytes()).isEqualTo(JPEG_BYTES);
        assertThat(content.contentType()).isEqualTo("image/jpeg");
    }

    @Test
    void load_pendingReportPhoto_hiddenFromAnonymousViewer() {
        ItemReport report = report(50L, user(7L, User.GlobalRole.USER), null, ReportStatus.PENDING_REVIEW);
        when(reportRepository.findById(50L)).thenReturn(Optional.of(report));
        when(photoRepository.findByIdAndItemReportId(9L, 50L))
                .thenReturn(Optional.of(photo(9L, report, "2026/12/file.jpg")));
        when(currentUserService.currentUserOrNull()).thenReturn(Optional.empty());

        assertThatThrownBy(() -> photoService.load(50L, 9L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
        verify(storageService, never()).load(anyString());
    }

    @Test
    void load_pendingReportPhoto_visibleToOwner() {
        ItemReport report = report(50L, user(7L, User.GlobalRole.USER), null, ReportStatus.PENDING_REVIEW);
        when(reportRepository.findById(50L)).thenReturn(Optional.of(report));
        when(photoRepository.findByIdAndItemReportId(9L, 50L))
                .thenReturn(Optional.of(photo(9L, report, "2026/12/file.jpg")));
        when(currentUserService.currentUserOrNull()).thenReturn(Optional.of(user(7L, User.GlobalRole.USER)));
        when(storageService.load("2026/12/file.jpg")).thenReturn(JPEG_BYTES);

        assertThat(photoService.load(50L, 9L).bytes()).isEqualTo(JPEG_BYTES);
    }

    private static ItemReport report(Long id, User reporter, Institution institution, ReportStatus status) {
        ItemReport report = new ItemReport();
        ReflectionTestUtils.setField(report, "id", id);
        report.setReporter(reporter);
        report.setInstitution(institution);
        report.setStatus(status);
        report.setType(ReportType.LOST);
        return report;
    }

    private static ReportPhoto photo(Long id, ItemReport report, String key) {
        ReportPhoto photo = new ReportPhoto();
        ReflectionTestUtils.setField(photo, "id", id);
        photo.setItemReport(report);
        photo.setStorageKey(key);
        photo.setContentType("image/jpeg");
        photo.setDisplayOrder(0);
        return photo;
    }

    private static User user(Long id, User.GlobalRole role) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", id);
        user.setGlobalRole(role);
        user.setStatus(User.UserStatus.ACTIVE);
        return user;
    }

    private static Institution institution(Long id) {
        Institution institution = new Institution();
        ReflectionTestUtils.setField(institution, "id", id);
        institution.setStatus(Institution.InstitutionStatus.ACTIVE);
        return institution;
    }

    private static InstitutionMembership membership(InstitutionMembership.InstitutionRole role, Institution institution) {
        InstitutionMembership membership = new InstitutionMembership();
        membership.setRole(role);
        membership.setInstitution(institution);
        return membership;
    }
}
