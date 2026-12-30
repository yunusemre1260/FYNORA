package com.fynora.report.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fynora.category.entity.Category;
import com.fynora.category.service.CategoryService;
import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.fynora.institution.entity.Institution;
import com.fynora.institution.entity.InstitutionMembership;
import com.fynora.institution.repository.InstitutionMembershipRepository;
import com.fynora.institution.repository.InstitutionRepository;
import com.fynora.institution.service.InstitutionAccessService;
import com.fynora.report.dto.MyReportDetailResponse;
import com.fynora.report.dto.ReportCreateRequest;
import com.fynora.report.dto.ReportDetailResponse;
import com.fynora.report.dto.ReportFilter;
import com.fynora.report.dto.ReportUpdateRequest;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.report.repository.ReportPhotoRepository;
import com.fynora.security.CurrentUserService;
import com.fynora.user.entity.User;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class ReportServiceTest {

    private static final String VALID_TITLE = "Kayıp siyah deri cüzdan";
    private static final String VALID_DESCRIPTION =
            "Kütüphane ikinci kattaki çalışma masasında unutuldu, içinde öğrenci kartı vardı.";

    @Mock
    private ItemReportRepository reportRepository;
    @Mock
    private ReportPhotoRepository photoRepository;
    @Mock
    private CategoryService categoryService;
    @Mock
    private InstitutionRepository institutionRepository;
    @Mock
    private InstitutionMembershipRepository membershipRepository;
    @Mock
    private CurrentUserService currentUserService;
    @Mock
    private com.fynora.matching.service.MatchDispatcher matchDispatcher;
    @Mock
    private com.fynora.claim.repository.OwnershipClaimRepository claimRepository;

    @Mock
    private com.fynora.notification.service.NotificationService notificationService;

    @Mock
    private ListingRules listingRules;
    @Mock
    private ReportFlagService flagService;

    private ReportService reportService;

    @BeforeEach
    void setUp() {
        InstitutionAccessService accessService = new InstitutionAccessService(membershipRepository);
        reportService = new ReportService(reportRepository, photoRepository, categoryService,
                institutionRepository, accessService, new ReportModerationService(), currentUserService,
                matchDispatcher, claimRepository, notificationService, listingRules, flagService,
                new DirectHandoverRules(true));
        lenient().when(photoRepository.findByItemReportIdOrderByDisplayOrderAsc(anyLong())).thenReturn(List.of());
    }

    // --- Oluşturma ---

    @Test
    void create_lostReport_withNormalContent_isPublishedImmediately() {
        User reporter = user(7L, User.GlobalRole.USER);
        when(currentUserService.requireCurrentUser()).thenReturn(reporter);
        when(categoryService.requireUsableCategory(1L)).thenReturn(category(1L, "Elektronik", null));
        when(reportRepository.save(any(ItemReport.class))).thenAnswer(inv -> withId(inv.getArgument(0), 100L));

        ReportDetailResponse response = reportService.create(createRequest(ReportType.LOST, 1L, null, null,
                Instant.now().minus(Duration.ofHours(2))));

        ItemReport saved = captureSaved();
        assertThat(saved.getReporter()).isSameAs(reporter);
        assertThat(saved.getStatus()).isEqualTo(ReportStatus.PUBLISHED);
        assertThat(saved.getPublishedAt()).isNotNull();
        assertThat(response.status()).isEqualTo(ReportStatus.PUBLISHED);
        assertThat(response.type()).isEqualTo(ReportType.LOST);
    }

    @Test
    void create_foundReport_withInstitutionAndSubCategory_isSaved() {
        User reporter = user(7L, User.GlobalRole.USER);
        Category electronics = category(1L, "Elektronik", null);
        Category phone = category(2L, "Telefon", electronics);
        Institution institution = institution(3L, Institution.InstitutionStatus.ACTIVE);
        when(currentUserService.requireCurrentUser()).thenReturn(reporter);
        when(categoryService.requireUsableCategory(1L)).thenReturn(electronics);
        when(categoryService.requireUsableCategory(2L)).thenReturn(phone);
        when(institutionRepository.findById(3L)).thenReturn(Optional.of(institution));
        when(reportRepository.save(any(ItemReport.class))).thenAnswer(inv -> withId(inv.getArgument(0), 101L));

        ReportDetailResponse response = reportService.create(createRequest(ReportType.FOUND, 1L, 2L, 3L,
                Instant.now().minus(Duration.ofMinutes(10))));

        assertThat(response.type()).isEqualTo(ReportType.FOUND);
        assertThat(response.subCategoryId()).isEqualTo(2L);
        assertThat(response.institutionId()).isEqualTo(3L);
    }

    @Test
    void create_withShortSuspiciousDescription_goesToPendingReview() {
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(categoryService.requireUsableCategory(1L)).thenReturn(category(1L, "Diğer", null));
        when(reportRepository.save(any(ItemReport.class))).thenAnswer(inv -> withId(inv.getArgument(0), 102L));
        ReportCreateRequest request = new ReportCreateRequest("Kayıp eşya", "kısa", 1L, null, ReportType.LOST,
                Instant.now().minus(Duration.ofHours(1)), "Kampüs", null, null, null, null, null);

        ReportDetailResponse response = reportService.create(request);

        ItemReport saved = captureSaved();
        assertThat(saved.getStatus()).isEqualTo(ReportStatus.PENDING_REVIEW);
        assertThat(saved.getPublishedAt()).isNull();
        assertThat(saved.getModerationNote()).contains("Otomatik ön inceleme");
        assertThat(response.status()).isEqualTo(ReportStatus.PENDING_REVIEW);
    }

    @Test
    void create_withFutureIncidentDate_isRejected() {
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        Instant future = Instant.now().plus(Duration.ofHours(3));

        assertThatThrownBy(() -> reportService.create(createRequest(ReportType.LOST, 1L, null, null, future)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
        verify(reportRepository, never()).save(any());
    }

    @Test
    void create_withIncidentDateWithinTolerance_isAccepted() {
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(categoryService.requireUsableCategory(1L)).thenReturn(category(1L, "Diğer", null));
        when(reportRepository.save(any(ItemReport.class))).thenAnswer(inv -> withId(inv.getArgument(0), 103L));

        ReportDetailResponse response = reportService.create(createRequest(ReportType.LOST, 1L, null, null,
                Instant.now().plus(Duration.ofMinutes(1))));

        assertThat(response.status()).isEqualTo(ReportStatus.PUBLISHED);
    }

    @Test
    void create_withSubCategoryOfDifferentParent_isRejected() {
        Category electronics = category(1L, "Elektronik", null);
        Category otherParent = category(9L, "Giyim", null);
        Category gloves = category(10L, "Eldiven", otherParent);
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(categoryService.requireUsableCategory(1L)).thenReturn(electronics);
        when(categoryService.requireUsableCategory(10L)).thenReturn(gloves);

        assertThatThrownBy(() -> reportService.create(createRequest(ReportType.FOUND, 1L, 10L, null,
                Instant.now().minus(Duration.ofHours(1)))))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
        verify(reportRepository, never()).save(any());
    }

    @Test
    void create_withPassiveCategory_propagatesValidationError() {
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(categoryService.requireUsableCategory(1L))
                .thenThrow(ApiException.badRequest("Pasif bir kategori yeni ilanlarda kullanılamaz."));

        assertThatThrownBy(() -> reportService.create(createRequest(ReportType.LOST, 1L, null, null,
                Instant.now().minus(Duration.ofHours(1)))))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void create_withInactiveInstitution_isRejected() {
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(categoryService.requireUsableCategory(1L)).thenReturn(category(1L, "Diğer", null));
        when(institutionRepository.findById(3L))
                .thenReturn(Optional.of(institution(3L, Institution.InstitutionStatus.INACTIVE)));

        assertThatThrownBy(() -> reportService.create(createRequest(ReportType.FOUND, 1L, null, 3L,
                Instant.now().minus(Duration.ofHours(1)))))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    // --- Güncelleme yetkisi ve durum geçişleri ---

    @Test
    void update_byAnotherRegularUser_isForbidden() {
        User other = user(8L, User.GlobalRole.USER);
        ItemReport report = report(50L, user(7L, User.GlobalRole.USER), institution(3L, Institution.InstitutionStatus.ACTIVE),
                ReportStatus.PUBLISHED);
        when(currentUserService.requireCurrentUser()).thenReturn(other);
        when(reportRepository.findById(50L)).thenReturn(Optional.of(report));

        assertThatThrownBy(() -> reportService.update(50L, updateRequest()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    void update_byManagerOfAnotherInstitution_isForbidden() {
        User manager = user(9L, User.GlobalRole.USER);
        ItemReport report = report(50L, user(7L, User.GlobalRole.USER), institution(3L, Institution.InstitutionStatus.ACTIVE),
                ReportStatus.PUBLISHED);
        when(currentUserService.requireCurrentUser()).thenReturn(manager);
        when(reportRepository.findById(50L)).thenReturn(Optional.of(report));
        when(membershipRepository.findByUserIdAndInstitutionId(9L, 3L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> reportService.update(50L, updateRequest()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    void update_byManagerOfOwnInstitution_succeeds() {
        Institution institution = institution(3L, Institution.InstitutionStatus.ACTIVE);
        User manager = user(9L, User.GlobalRole.USER);
        ItemReport report = report(50L, user(7L, User.GlobalRole.USER), institution, ReportStatus.PUBLISHED);
        Category category = category(1L, "Elektronik", null);
        when(currentUserService.requireCurrentUser()).thenReturn(manager);
        when(reportRepository.findById(50L)).thenReturn(Optional.of(report));
        when(membershipRepository.findByUserIdAndInstitutionId(9L, 3L))
                .thenReturn(Optional.of(membership(InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER, institution)));
        when(categoryService.requireUsableCategory(1L)).thenReturn(category);

        ReportDetailResponse response = reportService.update(50L, updateRequest());

        assertThat(response.title()).isEqualTo("Güncellenmiş ilan başlığı");
        assertThat(report.getInstitution()).isSameAs(institution);
        assertThat(report.getReporter().getId()).isEqualTo(7L);
    }

    @Test
    void update_byOwnerWithValidContent_keepsPublished() {
        ItemReport report = report(50L, user(7L, User.GlobalRole.USER), null, ReportStatus.PUBLISHED);
        report.setPublishedAt(Instant.now().minus(Duration.ofHours(1)));
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(reportRepository.findById(50L)).thenReturn(Optional.of(report));
        when(categoryService.requireUsableCategory(1L)).thenReturn(category(1L, "Elektronik", null));

        ReportDetailResponse response = reportService.update(50L, updateRequest());

        assertThat(response.status()).isEqualTo(ReportStatus.PUBLISHED);
        assertThat(response.description()).startsWith("Güncellenmiş açıklama");
    }

    @Test
    void update_onRejectedReport_returnsToReviewInsteadOfPublishing() {
        // İçerik kurallara uysa bile reddedilen ilan kendiliğinden yayına giremez.
        ItemReport report = report(50L, user(7L, User.GlobalRole.USER), null, ReportStatus.REJECTED);
        report.setModerationNote("Fotoğraf uygun değil");
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(reportRepository.findById(50L)).thenReturn(Optional.of(report));
        when(categoryService.requireUsableCategory(1L)).thenReturn(category(1L, "Elektronik", null));

        reportService.update(50L, updateRequest());

        assertThat(report.getStatus()).isEqualTo(ReportStatus.PENDING_REVIEW);
        assertThat(report.getPublishedAt()).isNull();
        assertThat(report.getModerationNote())
                .isEqualTo(ReportService.RESUBMITTED_NOTE + " Önceki not: Fotoğraf uygun değil");
        verify(matchDispatcher, never()).reportPublished(anyLong());
    }

    @Test
    void update_onClosedReport_isRejectedWithConflict() {
        ItemReport report = report(50L, user(7L, User.GlobalRole.USER), null, ReportStatus.CLOSED);
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(reportRepository.findById(50L)).thenReturn(Optional.of(report));

        assertThatThrownBy(() -> reportService.update(50L, updateRequest()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
        assertThat(report.getStatus()).isEqualTo(ReportStatus.CLOSED);
    }

    @Test
    void close_byAnotherUser_isForbidden() {
        ItemReport report = report(50L, user(7L, User.GlobalRole.USER), null, ReportStatus.PUBLISHED);
        when(currentUserService.requireCurrentUser()).thenReturn(user(8L, User.GlobalRole.USER));
        when(reportRepository.findById(50L)).thenReturn(Optional.of(report));

        assertThatThrownBy(() -> reportService.close(50L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
        assertThat(report.getStatus()).isEqualTo(ReportStatus.PUBLISHED);
    }

    @Test
    void close_byOwner_movesPublishedToClosed() {
        ItemReport report = report(50L, user(7L, User.GlobalRole.USER), null, ReportStatus.PUBLISHED);
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(reportRepository.findById(50L)).thenReturn(Optional.of(report));

        ReportDetailResponse response = reportService.close(50L);

        assertThat(response.status()).isEqualTo(ReportStatus.CLOSED);
    }

    @Test
    void closeArchiveAndUpdate_withApprovedClaim_returnConflictAndKeepReportPublished() {
        ItemReport report = report(50L, user(7L, User.GlobalRole.USER), null, ReportStatus.PUBLISHED);
        when(currentUserService.requireCurrentUser()).thenReturn(user(1L, User.GlobalRole.SUPER_ADMIN));
        when(reportRepository.findById(50L)).thenReturn(Optional.of(report));
        when(claimRepository.existsByItemReportIdAndStatus(50L,
                com.fynora.claim.entity.OwnershipClaim.ClaimStatus.APPROVED)).thenReturn(true);

        List<org.assertj.core.api.ThrowableAssert.ThrowingCallable> actions = List.of(
                () -> reportService.close(50L),
                () -> reportService.archive(50L),
                () -> reportService.update(50L, updateRequest()));
        for (org.assertj.core.api.ThrowableAssert.ThrowingCallable action : actions) {
            assertThatThrownBy(action)
                    .isInstanceOf(ApiException.class)
                    .extracting(ex -> ((ApiException) ex).getErrorCode())
                    .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
        }
        assertThat(report.getStatus()).isEqualTo(ReportStatus.PUBLISHED);
    }

    @Test
    void close_onAlreadyClosedReport_returnsConflict() {
        ItemReport report = report(50L, user(7L, User.GlobalRole.USER), null, ReportStatus.CLOSED);
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(reportRepository.findById(50L)).thenReturn(Optional.of(report));

        assertThatThrownBy(() -> reportService.close(50L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
    }

    // --- Moderasyon ---

    @Test
    void approve_byManagerOfOwnInstitution_publishesPendingReport() {
        Institution institution = institution(3L, Institution.InstitutionStatus.ACTIVE);
        ItemReport report = report(60L, user(7L, User.GlobalRole.USER), institution, ReportStatus.PENDING_REVIEW);
        when(currentUserService.requireCurrentUser()).thenReturn(user(9L, User.GlobalRole.USER));
        when(reportRepository.findById(60L)).thenReturn(Optional.of(report));
        when(membershipRepository.findByUserIdAndInstitutionId(9L, 3L))
                .thenReturn(Optional.of(membership(InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER, institution)));

        MyReportDetailResponse response = reportService.approve(60L, "Uygun bulundu");

        assertThat(response.details().status()).isEqualTo(ReportStatus.PUBLISHED);
        assertThat(response.moderationNote()).isEqualTo("Uygun bulundu");
        assertThat(response.details().publishedAt()).isNotNull();
    }

    @Test
    void approve_byManagerOfAnotherInstitution_isForbidden() {
        ItemReport report = report(60L, user(7L, User.GlobalRole.USER),
                institution(3L, Institution.InstitutionStatus.ACTIVE), ReportStatus.PENDING_REVIEW);
        when(currentUserService.requireCurrentUser()).thenReturn(user(9L, User.GlobalRole.USER));
        when(reportRepository.findById(60L)).thenReturn(Optional.of(report));
        when(membershipRepository.findByUserIdAndInstitutionId(9L, 3L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> reportService.approve(60L, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    void approve_bySuperAdmin_onAnyInstitution_succeeds() {
        ItemReport report = report(60L, user(7L, User.GlobalRole.USER),
                institution(3L, Institution.InstitutionStatus.ACTIVE), ReportStatus.PENDING_REVIEW);
        when(currentUserService.requireCurrentUser()).thenReturn(user(1L, User.GlobalRole.SUPER_ADMIN));
        when(reportRepository.findById(60L)).thenReturn(Optional.of(report));

        MyReportDetailResponse response = reportService.approve(60L, null);

        assertThat(response.details().status()).isEqualTo(ReportStatus.PUBLISHED);
    }

    @Test
    void reject_movesPendingToRejected_andCannotBeApprovedAgain() {
        ItemReport report = report(60L, user(7L, User.GlobalRole.USER),
                institution(3L, Institution.InstitutionStatus.ACTIVE), ReportStatus.PENDING_REVIEW);
        when(currentUserService.requireCurrentUser()).thenReturn(user(1L, User.GlobalRole.SUPER_ADMIN));
        when(reportRepository.findById(60L)).thenReturn(Optional.of(report));

        MyReportDetailResponse response = reportService.reject(60L, "Yetersiz açıklama");

        assertThat(response.details().status()).isEqualTo(ReportStatus.REJECTED);
        assertThatThrownBy(() -> reportService.approve(60L, null))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.BUSINESS_RULE_VIOLATION);
    }

    @Test
    void archive_fromPublished_movesToArchived() {
        ItemReport report = report(60L, user(7L, User.GlobalRole.USER), null, ReportStatus.PUBLISHED);
        when(currentUserService.requireCurrentUser()).thenReturn(user(1L, User.GlobalRole.SUPER_ADMIN));
        when(reportRepository.findById(60L)).thenReturn(Optional.of(report));

        MyReportDetailResponse response = reportService.archive(60L);

        assertThat(response.details().status()).isEqualTo(ReportStatus.ARCHIVED);
    }

    // --- Görüntüleme / listeleme ---

    @Test
    void getPublicDetail_pendingReport_hiddenFromAnonymousViewer() {
        ItemReport report = report(70L, user(7L, User.GlobalRole.USER), null, ReportStatus.PENDING_REVIEW);
        when(reportRepository.findById(70L)).thenReturn(Optional.of(report));
        when(currentUserService.currentUserOrNull()).thenReturn(Optional.empty());

        assertThatThrownBy(() -> reportService.getPublicDetail(70L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void getPublicDetail_pendingReport_visibleToOwner() {
        ItemReport report = report(70L, user(7L, User.GlobalRole.USER), null, ReportStatus.PENDING_REVIEW);
        when(reportRepository.findById(70L)).thenReturn(Optional.of(report));
        when(currentUserService.currentUserOrNull()).thenReturn(Optional.of(user(7L, User.GlobalRole.USER)));

        ReportDetailResponse response = reportService.getPublicDetail(70L);

        assertThat(response.status()).isEqualTo(ReportStatus.PENDING_REVIEW);
    }

    @Test
    void getMyReport_byAnotherUser_isForbidden() {
        ItemReport report = report(70L, user(7L, User.GlobalRole.USER), null, ReportStatus.PUBLISHED);
        when(currentUserService.requireCurrentUser()).thenReturn(user(8L, User.GlobalRole.USER));
        when(reportRepository.findById(70L)).thenReturn(Optional.of(report));

        assertThatThrownBy(() -> reportService.getMyReport(70L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listPublic_nonPublishedStatusFilter_returnsEmptyPageWithoutQuerying() {
        ReportFilter filter = new ReportFilter(null, null, null, null, null, null, null, null, null,
                ReportStatus.PENDING_REVIEW, null);

        Page<?> result = reportService.listPublic(filter, PageRequest.of(0, 20));

        assertThat(result.getTotalElements()).isZero();
        verify(reportRepository, never()).findAll(any(Specification.class), any(Pageable.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void listPublic_withFilters_queriesRepositoryAndMapsPage() {
        ItemReport report = report(80L, user(7L, User.GlobalRole.USER), null, ReportStatus.PUBLISHED);
        when(reportRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(report)));
        ReportFilter filter = new ReportFilter(ReportType.FOUND, 1L, 2L, null, "kütüphane", "nike", "siyah",
                Instant.now().minus(Duration.ofDays(1)), Instant.now(), null, "cüzdan");

        Page<?> result = reportService.listPublic(filter, PageRequest.of(0, 20));

        assertThat(result.getTotalElements()).isEqualTo(1);
    }

    @Test
    void listPublic_withUnsupportedSortField_isRejected() {
        Pageable pageable = PageRequest.of(0, 20, org.springframework.data.domain.Sort.by("passwordHash"));

        assertThatThrownBy(() -> reportService.listPublic(
                new ReportFilter(null, null, null, null, null, null, null, null, null, null, null), pageable))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void listPending_regularUser_withoutManagerRole_isForbidden() {
        when(currentUserService.requireCurrentUser()).thenReturn(user(8L, User.GlobalRole.USER));
        when(membershipRepository.findByUserIdAndRole(8L, InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER))
                .thenReturn(List.of());

        assertThatThrownBy(() -> reportService.listPending(PageRequest.of(0, 20)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    @SuppressWarnings("unchecked")
    void listPending_superAdmin_listsAllInstitutions() {
        when(currentUserService.requireCurrentUser()).thenReturn(user(1L, User.GlobalRole.SUPER_ADMIN));
        when(reportRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(Page.empty());

        Page<?> result = reportService.listPending(PageRequest.of(0, 20));

        assertThat(result.getTotalElements()).isZero();
        verify(membershipRepository, never()).findByUserIdAndRole(anyLong(), any());
    }

    @Test
    void listInstitutionReports_byManagerOfAnotherInstitution_isForbidden() {
        when(currentUserService.requireCurrentUser()).thenReturn(user(9L, User.GlobalRole.USER));
        when(institutionRepository.findById(3L))
                .thenReturn(Optional.of(institution(3L, Institution.InstitutionStatus.ACTIVE)));
        when(membershipRepository.findByUserIdAndInstitutionId(9L, 3L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> reportService.listInstitutionReports(3L, PageRequest.of(0, 20)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    @Test
    void listInstitutionReports_byOwnManager_succeeds() {
        Institution institution = institution(3L, Institution.InstitutionStatus.ACTIVE);
        when(currentUserService.requireCurrentUser()).thenReturn(user(9L, User.GlobalRole.USER));
        when(institutionRepository.findById(3L)).thenReturn(Optional.of(institution));
        when(membershipRepository.findByUserIdAndInstitutionId(9L, 3L))
                .thenReturn(Optional.of(membership(InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER, institution)));
        when(reportRepository.findByInstitutionId(anyLong(), any(Pageable.class))).thenReturn(Page.empty());

        Page<?> result = reportService.listInstitutionReports(3L, PageRequest.of(0, 20));

        assertThat(result.getTotalElements()).isZero();
    }

    @Test
    void getAdminDetail_byManagerOfAnotherInstitution_isForbidden() {
        ItemReport report = report(90L, user(7L, User.GlobalRole.USER),
                institution(3L, Institution.InstitutionStatus.ACTIVE), ReportStatus.PENDING_REVIEW);
        when(currentUserService.requireCurrentUser()).thenReturn(user(9L, User.GlobalRole.USER));
        when(reportRepository.findById(90L)).thenReturn(Optional.of(report));
        when(membershipRepository.findByUserIdAndInstitutionId(9L, 3L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> reportService.getAdminDetail(90L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    // --- Eşleştirme tetikleyicileri ---

    @Test
    void create_publishedReport_notifiesMatchDispatcherAsPublished() {
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(categoryService.requireUsableCategory(1L)).thenReturn(category(1L, "Elektronik", null));
        when(reportRepository.save(any(ItemReport.class))).thenAnswer(inv -> withId(inv.getArgument(0), 100L));

        reportService.create(createRequest(ReportType.LOST, 1L, null, null,
                Instant.now().minus(Duration.ofHours(1))));

        verify(matchDispatcher).reportPublished(100L);
        verify(matchDispatcher, never()).reportWithdrawn(anyLong());
    }

    @Test
    void create_suspiciousReport_doesNotTriggerMatching() {
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(categoryService.requireUsableCategory(1L)).thenReturn(category(1L, "Diğer", null));
        when(reportRepository.save(any(ItemReport.class))).thenAnswer(inv -> withId(inv.getArgument(0), 102L));
        ReportCreateRequest request = new ReportCreateRequest("Kayıp eşya", "kısa", 1L, null, ReportType.LOST,
                Instant.now().minus(Duration.ofHours(1)), "Kampüs", null, null, null, null, null);

        reportService.create(request);

        verify(matchDispatcher, never()).reportPublished(anyLong());
    }

    @Test
    void approve_notifiesMatchDispatcherAsPublished() {
        ItemReport report = report(60L, user(7L, User.GlobalRole.USER),
                institution(3L, Institution.InstitutionStatus.ACTIVE), ReportStatus.PENDING_REVIEW);
        when(currentUserService.requireCurrentUser()).thenReturn(user(1L, User.GlobalRole.SUPER_ADMIN));
        when(reportRepository.findById(60L)).thenReturn(Optional.of(report));

        reportService.approve(60L, null);

        verify(matchDispatcher).reportPublished(60L);
        verify(notificationService).notifyReportReviewed(report, true);
    }

    @Test
    void reject_notifiesMatchDispatcherAsWithdrawn() {
        ItemReport report = report(60L, user(7L, User.GlobalRole.USER),
                institution(3L, Institution.InstitutionStatus.ACTIVE), ReportStatus.PENDING_REVIEW);
        when(currentUserService.requireCurrentUser()).thenReturn(user(1L, User.GlobalRole.SUPER_ADMIN));
        when(reportRepository.findById(60L)).thenReturn(Optional.of(report));

        reportService.reject(60L, "uygun değil");

        verify(matchDispatcher).reportWithdrawn(60L);
        verify(notificationService).notifyReportReviewed(report, false);
    }

    @Test
    void approve_ownReport_doesNotNotifyTheReviewer() {
        ItemReport report = report(60L, user(1L, User.GlobalRole.SUPER_ADMIN), null, ReportStatus.PENDING_REVIEW);
        when(currentUserService.requireCurrentUser()).thenReturn(user(1L, User.GlobalRole.SUPER_ADMIN));
        when(reportRepository.findById(60L)).thenReturn(Optional.of(report));

        reportService.approve(60L, null);

        verify(notificationService, never()).notifyReportReviewed(any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void update_notifiesMatchDispatcherAsUpdated() {
        ItemReport report = report(50L, user(7L, User.GlobalRole.USER), null, ReportStatus.PUBLISHED);
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(reportRepository.findById(50L)).thenReturn(Optional.of(report));
        when(categoryService.requireUsableCategory(1L)).thenReturn(category(1L, "Elektronik", null));

        reportService.update(50L, updateRequest());

        verify(matchDispatcher).reportUpdated(50L);
    }

    @Test
    void close_notifiesMatchDispatcherAsWithdrawn() {
        ItemReport report = report(50L, user(7L, User.GlobalRole.USER), null, ReportStatus.PUBLISHED);
        when(currentUserService.requireCurrentUser()).thenReturn(user(7L, User.GlobalRole.USER));
        when(reportRepository.findById(50L)).thenReturn(Optional.of(report));

        reportService.close(50L);

        verify(matchDispatcher).reportWithdrawn(50L);
    }

    @Test
    void archive_notifiesMatchDispatcherAsWithdrawn() {
        ItemReport report = report(60L, user(7L, User.GlobalRole.USER), null, ReportStatus.PUBLISHED);
        when(currentUserService.requireCurrentUser()).thenReturn(user(1L, User.GlobalRole.SUPER_ADMIN));
        when(reportRepository.findById(60L)).thenReturn(Optional.of(report));

        reportService.archive(60L);

        verify(matchDispatcher).reportWithdrawn(60L);
    }

    // --- Yardımcılar ---

    private ReportCreateRequest createRequest(ReportType type, Long categoryId, Long subCategoryId,
                                              Long institutionId, Instant incidentAt) {
        return new ReportCreateRequest(VALID_TITLE, VALID_DESCRIPTION, categoryId, subCategoryId, type,
                incidentAt, "Merkez Kütüphane", "Derimod", "Siyah", null, null, institutionId);
    }

    private ReportUpdateRequest updateRequest() {
        return new ReportUpdateRequest("Güncellenmiş ilan başlığı",
                "Güncellenmiş açıklama: cüzdan kütüphane girişinde bulundu ve içinde kartlar var.",
                1L, null, ReportType.FOUND, Instant.now().minus(Duration.ofHours(1)), "Kütüphane girişi",
                null, null, null, null);
    }

    private ItemReport captureSaved() {
        org.mockito.ArgumentCaptor<ItemReport> captor = org.mockito.ArgumentCaptor.forClass(ItemReport.class);
        verify(reportRepository).save(captor.capture());
        return captor.getValue();
    }

    private static ItemReport withId(ItemReport report, Long id) {
        ReflectionTestUtils.setField(report, "id", id);
        return report;
    }

    private static ItemReport report(Long id, User reporter, Institution institution, ReportStatus status) {
        ItemReport report = new ItemReport();
        ReflectionTestUtils.setField(report, "id", id);
        report.setReporter(reporter);
        report.setInstitution(institution);
        report.setStatus(status);
        report.setType(ReportType.LOST);
        report.setTitle("Başlık");
        report.setDescription("Açıklama");
        return report;
    }

    private static User user(Long id, User.GlobalRole role) {
        User user = new User();
        ReflectionTestUtils.setField(user, "id", id);
        user.setEmail("user" + id + "@example.com");
        user.setFullName("Test User");
        user.setGlobalRole(role);
        user.setStatus(User.UserStatus.ACTIVE);
        return user;
    }

    private static Institution institution(Long id, Institution.InstitutionStatus status) {
        Institution institution = new Institution();
        ReflectionTestUtils.setField(institution, "id", id);
        institution.setName("Kurum " + id);
        institution.setCode("kurum" + id);
        institution.setStatus(status);
        return institution;
    }

    private static Category category(Long id, String name, Category parent) {
        Category category = new Category();
        ReflectionTestUtils.setField(category, "id", id);
        category.setName(name);
        category.setParentCategory(parent);
        category.setActive(true);
        return category;
    }

    private static InstitutionMembership membership(InstitutionMembership.InstitutionRole role,
                                                   Institution institution) {
        InstitutionMembership membership = new InstitutionMembership();
        membership.setRole(role);
        membership.setInstitution(institution);
        return membership;
    }
}
