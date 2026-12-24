package com.fynora.claim.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fynora.claim.dto.AdminClaimDetailResponse;
import com.fynora.claim.dto.AdminClaimSummaryResponse;
import com.fynora.claim.dto.ClaimEvidenceResponse;
import com.fynora.claim.dto.ClaimSummaryResponse;
import com.fynora.claim.dto.HandoverResponse;
import com.fynora.claim.dto.MyClaimDetailResponse;
import com.fynora.claim.dto.OwnerHandoverResponse;
import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.claim.service.ClaimEvidenceService;
import com.fynora.claim.service.ClaimEvidenceService.EvidenceContent;
import com.fynora.claim.service.ClaimService;
import com.fynora.handover.entity.Handover.HandoverStatus;
import com.fynora.handover.service.HandoverService;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.security.SecurityConfig;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {ClaimController.class, AdminClaimController.class})
@Import(SecurityConfig.class)
@TestPropertySource(properties = "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789")
class ClaimControllerTest {

    private static final String VALID_BODY = """
            {"itemReportId":10,"justification":"Cüzdan bana ait","verificationDetails":"İç dikiş kırmızı",
             "evidences":[{"description":"satın alma fişi"}]}
            """;

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ClaimService claimService;
    @MockitoBean
    private ClaimEvidenceService evidenceService;
    @MockitoBean
    private HandoverService handoverService;

    @Test
    void createClaim_withoutAuthentication_returns401() throws Exception {
        mockMvc.perform(post("/api/claims").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @WithMockUser(roles = "USER")
    @Test
    void createClaim_validBody_returns201WithSafeOwnerPayload() throws Exception {
        when(claimService.create(any())).thenReturn(myDetail(ClaimStatus.PENDING, null));

        mockMvc.perform(post("/api/claims").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(50))
                .andExpect(jsonPath("$.data.status").value("PENDING"))
                .andExpect(jsonPath("$.data.verificationDetails").value("İç dikiş kırmızı"))
                .andExpect(jsonPath("$.data.evidences[0].description").value("satın alma fişi"))
                .andExpect(jsonPath("$.data.claimantEmail").doesNotExist())
                .andExpect(jsonPath("$.data.email").doesNotExist())
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data.handover.confirmationCode").doesNotExist());
    }

    @WithMockUser(roles = "USER")
    @Test
    void createClaim_missingRequiredFields_returns400WithFieldErrors() throws Exception {
        mockMvc.perform(post("/api/claims")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"itemReportId\":null,\"justification\":\"\",\"verificationDetails\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.fieldErrors.itemReportId").exists())
                .andExpect(jsonPath("$.fieldErrors.justification").exists())
                .andExpect(jsonPath("$.fieldErrors.verificationDetails").exists());
    }

    @WithMockUser(roles = "USER")
    @Test
    void createClaim_blankEvidenceDescription_returns400() throws Exception {
        mockMvc.perform(post("/api/claims")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"itemReportId":10,"justification":"a","verificationDetails":"b",
                                 "evidences":[{"description":"  "}]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors['evidences[0].description']").exists());
    }

    @Test
    void myClaims_withoutAuthentication_returns401() throws Exception {
        mockMvc.perform(get("/api/claims/my")).andExpect(status().isUnauthorized());
    }

    @WithMockUser(roles = "USER")
    @Test
    void myClaims_returnsOwnClaimsPage() throws Exception {
        when(claimService.listMy(any(Pageable.class))).thenReturn(new PageImpl<>(List.of(
                new ClaimSummaryResponse(50L, ClaimStatus.PENDING, 10L, "Buluntu cüzdan",
                        ReportStatus.PUBLISHED, 3L, "Kurum A", Instant.now(), Instant.now(), null))));

        mockMvc.perform(get("/api/claims/my"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].id").value(50))
                .andExpect(jsonPath("$.data.content[0].status").value("PENDING"));
    }

    @WithMockUser(roles = "USER")
    @Test
    void myClaimDetail_returnsVerificationDetailsForOwner() throws Exception {
        when(claimService.getMyClaim(50L)).thenReturn(myDetail(ClaimStatus.APPROVED, null));

        mockMvc.perform(get("/api/claims/my/50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.verificationDetails").value("İç dikiş kırmızı"))
                .andExpect(jsonPath("$.data.decisionNote").value("uygun"));
    }

    @WithMockUser(roles = "USER")
    @Test
    void cancelClaim_returnsCancelledStatus() throws Exception {
        when(claimService.cancel(50L)).thenReturn(myDetail(ClaimStatus.CANCELLED, null));

        mockMvc.perform(patch("/api/claims/50/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));
    }

    @WithMockUser(roles = "USER")
    @Test
    void myClaimDetail_withHandover_doesNotExposeAdminOnlyHandoverFields() throws Exception {
        when(claimService.getMyClaim(50L)).thenReturn(myDetail(ClaimStatus.COMPLETED,
                new OwnerHandoverResponse(300L, HandoverStatus.COMPLETED, Instant.now())));

        mockMvc.perform(get("/api/claims/my/50"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.handover.id").value(300))
                .andExpect(jsonPath("$.data.handover.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.handover.handedOverAt").exists())
                .andExpect(jsonPath("$.data.handover.notes").doesNotExist())
                .andExpect(jsonPath("$.data.handover.performedBy").doesNotExist())
                .andExpect(jsonPath("$.data.handover.receivedBy").doesNotExist())
                .andExpect(jsonPath("$.data.handover.confirmationCode").doesNotExist());
    }

    @WithMockUser(roles = "USER")
    @Test
    void addEvidence_multipart_returns201() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "fatura.jpg", "image/jpeg",
                new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF});
        when(evidenceService.addFileEvidence(eq(50L), any(), eq("fatura")))
                .thenReturn(new ClaimEvidenceResponse(9L, "fatura", "image/jpeg", true,
                        "/api/claims/50/evidences/9"));

        mockMvc.perform(multipart("/api/claims/50/evidences").file(file).param("description", "fatura"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(9))
                .andExpect(jsonPath("$.data.downloadUrl").value("/api/claims/50/evidences/9"));
    }

    @Test
    void downloadEvidence_withoutAuthentication_returns401() throws Exception {
        mockMvc.perform(get("/api/claims/50/evidences/9")).andExpect(status().isUnauthorized());
    }

    @WithMockUser(roles = "USER")
    @Test
    void downloadEvidence_authorized_returnsBytesWithSafeHeaders() throws Exception {
        byte[] bytes = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};
        when(evidenceService.loadEvidence(50L, 9L)).thenReturn(new EvidenceContent(bytes, "image/jpeg"));

        mockMvc.perform(get("/api/claims/50/evidences/9"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/jpeg"))
                .andExpect(content().bytes(bytes))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Content-Disposition", "inline"));
    }

    @WithMockUser(roles = "USER")
    @Test
    void adminClaims_regularUser_returns403WithStandardBody() throws Exception {
        mockMvc.perform(get("/api/admin/claims"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @WithMockUser(roles = "INSTITUTION_MANAGER")
    @Test
    void adminClaims_institutionManager_isAllowedWithFilters() throws Exception {
        when(claimService.listForAdmin(eq(ClaimStatus.PENDING), eq(3L), eq(10L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(new AdminClaimSummaryResponse(50L, ClaimStatus.PENDING,
                        7L, "Ali Veli", 10L, "Buluntu cüzdan", ReportType.FOUND, ReportStatus.PUBLISHED,
                        3L, "Kurum A", null, null, Instant.now(), Instant.now()))));

        mockMvc.perform(get("/api/admin/claims")
                        .param("status", "PENDING").param("institutionId", "3").param("reportId", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].id").value(50))
                .andExpect(jsonPath("$.data.content[0].claimantFullName").value("Ali Veli"))
                .andExpect(jsonPath("$.data.content[0].claimantEmail").doesNotExist())
                .andExpect(jsonPath("$.data.content[0].email").doesNotExist());
    }

    @WithMockUser(roles = "SUPER_ADMIN")
    @Test
    void approveClaim_returnsApprovedDetail() throws Exception {
        when(claimService.approve(50L, "uygun")).thenReturn(adminDetail(ClaimStatus.APPROVED));

        mockMvc.perform(patch("/api/admin/claims/50/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"uygun\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"))
                .andExpect(jsonPath("$.data.verificationDetails").value("İç dikiş kırmızı"))
                .andExpect(jsonPath("$.data.claimantEmail").doesNotExist())
                .andExpect(jsonPath("$.data.claimantFullName").value("Ali Veli"));
    }

    @WithMockUser(roles = "INSTITUTION_MANAGER")
    @Test
    void rejectClaim_withoutBody_isAllowed() throws Exception {
        when(claimService.reject(50L, null)).thenReturn(adminDetail(ClaimStatus.REJECTED));

        mockMvc.perform(patch("/api/admin/claims/50/reject"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"));
    }

    @WithMockUser(roles = "INSTITUTION_MANAGER")
    @Test
    void revokeClaim_withoutBody_isAllowed() throws Exception {
        when(claimService.revokeApproval(50L, null)).thenReturn(adminDetail(ClaimStatus.REJECTED));

        mockMvc.perform(patch("/api/admin/claims/50/revoke"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"));
    }

    @WithMockUser(roles = "INSTITUTION_MANAGER")
    @Test
    void approveClaim_noteTooLong_returns400() throws Exception {
        mockMvc.perform(patch("/api/admin/claims/50/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"" + "a".repeat(1001) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.note").exists());
    }

    @WithMockUser(roles = "INSTITUTION_MANAGER")
    @Test
    void completeHandover_returnsCompletedDetailWithConfirmationCode() throws Exception {
        when(handoverService.completeHandover(50L, "teslim edildi")).thenReturn(adminDetail(ClaimStatus.COMPLETED));

        mockMvc.perform(post("/api/admin/claims/50/handover")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"notes\":\"teslim edildi\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.handover.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.handover.confirmationCode").value("ABCD2345"));
    }

    @WithMockUser(roles = "SUPER_ADMIN")
    @Test
    void adminClaims_invalidStatusFilter_returns400() throws Exception {
        mockMvc.perform(get("/api/admin/claims").param("status", "UNKNOWN"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    private static MyClaimDetailResponse myDetail(ClaimStatus status, OwnerHandoverResponse handover) {
        return new MyClaimDetailResponse(50L, status, 10L, "Buluntu cüzdan", ReportType.FOUND,
                ReportStatus.PUBLISHED, 3L, "Kurum A", null, null, "Cüzdan bana ait", "İç dikiş kırmızı",
                List.of(new ClaimEvidenceResponse(1L, "satın alma fişi", null, false, null)),
                Instant.now(), "uygun", handover, Instant.now(), Instant.now());
    }

    private static AdminClaimDetailResponse adminDetail(ClaimStatus status) {
        HandoverResponse handover = status == ClaimStatus.COMPLETED
                ? new HandoverResponse(300L, HandoverStatus.COMPLETED, Instant.now(), "teslim edildi",
                        9L, 7L, "ABCD2345")
                : null;
        return new AdminClaimDetailResponse(50L, status, 7L, "Ali Veli", 10L, "Buluntu cüzdan",
                ReportType.FOUND, status == ClaimStatus.COMPLETED ? ReportStatus.CLOSED : ReportStatus.PUBLISHED,
                8L, 3L, "Kurum A", null, null, "Cüzdan bana ait", "İç dikiş kırmızı",
                List.of(new ClaimEvidenceResponse(1L, "satın alma fişi", null, false, null)),
                status == ClaimStatus.PENDING ? null : 9L, Instant.now(), "uygun", handover,
                Instant.now(), Instant.now());
    }
}
