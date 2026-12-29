package com.fynora.report.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fynora.report.dto.MyReportDetailResponse;
import com.fynora.report.dto.PhotoResponse;
import com.fynora.report.dto.ReportDetailResponse;
import com.fynora.report.dto.ReportSummaryResponse;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.report.service.ReportPhotoService;
import com.fynora.report.service.ReportPhotoService.PhotoContent;
import com.fynora.report.service.ReportService;
import com.fynora.security.SecurityConfig;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@WebMvcTest(controllers = {ReportController.class, AdminReportController.class,
        InstitutionReportController.class, ReportPhotoController.class})
@Import(SecurityConfig.class)
@TestPropertySource(properties = "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789")
class ReportControllerTest {

    private static final String VALID_BODY = """
            {"title":"Kayıp siyah cüzdan","description":"Kütüphanede masa üzerinde unutuldu, içinde kartlar vardı.",
             "categoryId":1,"type":"LOST","incidentAt":"2026-12-01T10:00:00Z","location":"Merkez Kütüphane"}
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private com.fynora.report.service.ReportFlagService flagService;
    @MockitoBean
    private com.fynora.report.service.ListingRules listingRules;
    @MockitoBean
    private ReportService reportService;

    @MockitoBean
    private ReportPhotoService photoService;

    // --- Herkese açık listeleme / detay ---

    @Test
    void listPublicReports_isAccessibleWithoutAuthentication() throws Exception {
        ReportSummaryResponse summary = new ReportSummaryResponse(5L, ReportType.LOST, "Kayıp cüzdan",
                1L, "Elektronik", null, null, null, null, "Derimod", "Siyah", "Kütüphane",
                Instant.now(), ReportStatus.PUBLISHED, Instant.now(), Instant.now(), null);
        when(reportService.listPublic(any(), any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(summary), PageRequest.of(0, 20), 1));

        mockMvc.perform(get("/api/reports")
                        .param("type", "LOST")
                        .param("categoryId", "1")
                        .param("q", "cüzdan"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content[0].title").value("Kayıp cüzdan"));
    }

    @Test
    void publicDetail_doesNotExposeSensitiveFields() throws Exception {
        ReportDetailResponse detail = new ReportDetailResponse(5L, ReportType.LOST, "Kayıp cüzdan",
                "Kütüphanede unutuldu.", 1L, "Elektronik", null, null, null, null,
                "Derimod", "Siyah", "Model X", "İç dikiş rengi kırmızı", "Kütüphane", Instant.now(),
                ReportStatus.PUBLISHED, Instant.now(), Instant.now(), Instant.now(), List.of());
        when(reportService.getPublicDetail(5L)).thenReturn(detail);

        mockMvc.perform(get("/api/reports/5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("Kayıp cüzdan"))
                .andExpect(jsonPath("$.data.privateDetails").doesNotExist())
                .andExpect(jsonPath("$.data.secretDetails").doesNotExist())
                .andExpect(jsonPath("$.data.moderationNote").doesNotExist())
                .andExpect(jsonPath("$.data.reporter").doesNotExist())
                .andExpect(jsonPath("$.data.reporterEmail").doesNotExist())
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data.email").doesNotExist());
    }

    // --- Kimlik doğrulama gerektiren uç noktalar ---

    @Test
    void createReport_withoutAuthentication_returns401WithWwwAuthenticate() throws Exception {
        mockMvc.perform(post("/api/reports").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Bearer"))
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @WithMockUser(roles = "USER")
    @Test
    void createReport_withValidBody_returns201_andIgnoresClientSuppliedPrivilegeFields() throws Exception {
        when(reportService.create(any())).thenReturn(new ReportDetailResponse(10L, ReportType.LOST,
                "Kayıp siyah cüzdan", "Kütüphanede masa üzerinde unutuldu, içinde kartlar vardı.",
                1L, "Elektronik", null, null, null, null, null, null, null, null, "Merkez Kütüphane",
                Instant.now(), ReportStatus.PUBLISHED, Instant.now(), Instant.now(), Instant.now(), List.of()));

        mockMvc.perform(post("/api/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Kayıp siyah cüzdan","description":"Kütüphanede masa üzerinde unutuldu, içinde kartlar vardı.",
                                 "categoryId":1,"type":"LOST","incidentAt":"2026-12-01T10:00:00Z","location":"Merkez Kütüphane",
                                 "reporterId":999,"userId":999,"status":"PUBLISHED","globalRole":"SUPER_ADMIN","role":"SUPER_ADMIN"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(10))
                .andExpect(jsonPath("$.data.status").value("PUBLISHED"));
    }

    @WithMockUser(roles = "USER")
    @Test
    void createReport_withMissingRequiredFields_returns400WithFieldErrors() throws Exception {
        mockMvc.perform(post("/api/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\",\"description\":\"\",\"categoryId\":null,\"type\":null,"
                                + "\"incidentAt\":null,\"location\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.title").exists())
                .andExpect(jsonPath("$.fieldErrors.description").exists())
                .andExpect(jsonPath("$.fieldErrors.categoryId").exists())
                .andExpect(jsonPath("$.fieldErrors.type").exists())
                .andExpect(jsonPath("$.fieldErrors.incidentAt").exists())
                .andExpect(jsonPath("$.fieldErrors.location").exists());
    }

    @WithMockUser(roles = "USER")
    @Test
    void createReport_withInvalidEnumType_returns400() throws Exception {
        mockMvc.perform(post("/api/reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Kayıp\",\"description\":\"açıklama\",\"categoryId\":1,"
                                + "\"type\":\"UNKNOWN\",\"incidentAt\":\"2026-12-01T10:00:00Z\",\"location\":\"x\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @WithMockUser(roles = "USER")
    @Test
    void updateReport_callsServiceWithPathId() throws Exception {
        when(reportService.update(eq(5L), any())).thenReturn(new ReportDetailResponse(5L, ReportType.FOUND, "Güncel",
                "Güncel açıklama", 1L, "Elektronik", null, null, null, null, null, null, null, null,
                "Kütüphane", Instant.now(), ReportStatus.PUBLISHED, Instant.now(), Instant.now(), Instant.now(), List.of()));

        mockMvc.perform(put("/api/reports/5")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Güncel","description":"Güncel açıklama","categoryId":1,"type":"FOUND",
                                 "incidentAt":"2026-12-01T10:00:00Z","location":"Kütüphane","reporterId":999}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("Güncel"));
    }

    @WithMockUser(roles = "USER")
    @Test
    void closeReport_returnsUpdatedStatus() throws Exception {
        when(reportService.close(5L)).thenReturn(new ReportDetailResponse(5L, ReportType.LOST, "Kayıp",
                "Açıklama", 1L, "Elektronik", null, null, null, null, null, null, null, null,
                "Kütüphane", Instant.now(), ReportStatus.CLOSED, Instant.now(), Instant.now(), Instant.now(), List.of()));

        mockMvc.perform(patch("/api/reports/5/close"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CLOSED"));
    }

    @Test
    void myReports_withoutAuthentication_returns401() throws Exception {
        mockMvc.perform(get("/api/reports/my"))
                .andExpect(status().isUnauthorized());
    }

    @WithMockUser(roles = "USER")
    @Test
    void myReportDetail_returnsPrivateDetailsForOwner() throws Exception {
        ReportDetailResponse details = new ReportDetailResponse(5L, ReportType.LOST, "Kayıp",
                "Açıklama", 1L, "Elektronik", null, null, null, null, null, null, null, null,
                "Kütüphane", Instant.now(), ReportStatus.PENDING_REVIEW, Instant.now(), Instant.now(), null, List.of());
        when(reportService.getMyReport(5L)).thenReturn(new MyReportDetailResponse(details,
                new MyReportDetailResponse.PrivateDetailResponse("Gizli çizik detayı", "İç etiket"),
                "Otomatik ön inceleme"));

        mockMvc.perform(get("/api/reports/my/5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.privateDetails.secretDetails").value("Gizli çizik detayı"));
    }

    // --- Yönetim / moderasyon ---

    @WithMockUser(roles = "USER")
    @Test
    void pendingReports_regularUser_returns403WithStandardBody() throws Exception {
        mockMvc.perform(get("/api/admin/reports/pending"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @WithMockUser(roles = "INSTITUTION_MANAGER")
    @Test
    void pendingReports_institutionManager_isAllowed() throws Exception {
        when(reportService.listPending(any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        mockMvc.perform(get("/api/admin/reports/pending"))
                .andExpect(status().isOk());
    }

    @WithMockUser(roles = "INSTITUTION_MANAGER")
    @Test
    void approveReport_institutionManager_isAllowed() throws Exception {
        ReportDetailResponse details = new ReportDetailResponse(5L, ReportType.LOST, "Kayıp",
                "Açıklama", 1L, "Elektronik", null, null, null, null, null, null, null, null,
                "Kütüphane", Instant.now(), ReportStatus.PUBLISHED, Instant.now(), Instant.now(), Instant.now(), List.of());
        when(reportService.approve(5L, "Uygun")).thenReturn(new MyReportDetailResponse(details, null, "Uygun"));

        mockMvc.perform(patch("/api/admin/reports/5/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"Uygun\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.details.status").value("PUBLISHED"));
    }

    @WithMockUser(roles = "INSTITUTION_MANAGER")
    @Test
    void rejectReport_withoutBody_isAllowed() throws Exception {
        ReportDetailResponse details = new ReportDetailResponse(5L, ReportType.LOST, "Kayıp",
                "Açıklama", 1L, "Elektronik", null, null, null, null, null, null, null, null,
                "Kütüphane", Instant.now(), ReportStatus.REJECTED, Instant.now(), Instant.now(), null, List.of());
        when(reportService.reject(5L, null)).thenReturn(new MyReportDetailResponse(details, null, null));

        mockMvc.perform(patch("/api/admin/reports/5/reject"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.details.status").value("REJECTED"));
    }

    @WithMockUser(roles = "USER")
    @Test
    void institutionReports_regularUser_returns403() throws Exception {
        mockMvc.perform(get("/api/institutions/3/reports"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @WithMockUser(roles = "SUPER_ADMIN")
    @Test
    void institutionReports_superAdmin_isAllowed() throws Exception {
        when(reportService.listInstitutionReports(eq(3L), any(org.springframework.data.domain.Pageable.class)))
                .thenReturn(new PageImpl<>(List.of()));

        mockMvc.perform(get("/api/institutions/3/reports"))
                .andExpect(status().isOk());
    }

    // --- Fotoğraflar ---

    @WithMockUser(roles = "USER")
    @Test
    void uploadPhoto_multipart_returns201() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "a.jpg", "image/jpeg",
                new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0});
        when(photoService.upload(eq(5L), any(), eq("önden"))).thenReturn(
                new PhotoResponse(9L, "image/jpeg", "önden", 0, "/api/reports/5/photos/9"));

        mockMvc.perform(multipart("/api/reports/5/photos").file(file).param("caption", "önden"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(9))
                .andExpect(jsonPath("$.data.url").value("/api/reports/5/photos/9"));
    }

    @WithMockUser(roles = "USER")
    @Test
    void uploadPhoto_whenMultipartLimitExceeded_returns413() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "a.jpg", "image/jpeg", new byte[]{1});
        when(photoService.upload(eq(5L), any(), any())).thenThrow(new MaxUploadSizeExceededException(5242880));

        mockMvc.perform(multipart("/api/reports/5/photos").file(file))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("PAYLOAD_TOO_LARGE"));
    }

    @Test
    void downloadPhoto_isPublic_andSetsSafeHeaders() throws Exception {
        byte[] bytes = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
        when(photoService.load(5L, 9L)).thenReturn(new PhotoContent(bytes, "image/jpeg"));

        mockMvc.perform(get("/api/reports/5/photos/9"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/jpeg"))
                .andExpect(content().bytes(bytes))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Disposition", "inline"));
    }

    @WithMockUser(roles = "USER")
    @Test
    void deletePhoto_returnsOk() throws Exception {
        mockMvc.perform(delete("/api/reports/5/photos/9"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
    }
}
