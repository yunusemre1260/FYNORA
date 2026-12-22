package com.fynora.matching.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fynora.matching.dto.AdminMatchResponse;
import com.fynora.matching.dto.MatchDetailResponse;
import com.fynora.matching.dto.MatchSummaryResponse;
import com.fynora.matching.entity.MatchSuggestion.MatchStatus;
import com.fynora.matching.service.MatchQueryService;
import com.fynora.report.dto.ReportDetailResponse;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.security.SecurityConfig;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {ReportMatchController.class, AdminMatchController.class})
@Import(SecurityConfig.class)
@TestPropertySource(properties = "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789")
class MatchControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MatchQueryService matchQueryService;

    @Test
    void myReportMatches_withoutAuthentication_returns401() throws Exception {
        mockMvc.perform(get("/api/reports/my/5/matches"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @WithMockUser(roles = "USER")
    @Test
    void myReportMatches_returnsSafeSummaryWithoutSensitiveFields() throws Exception {
        when(matchQueryService.listForMyReport(5L)).thenReturn(List.of(
                new MatchSummaryResponse(100L, 5L, "Kayıp telefon", ReportType.LOST, 9L, "Buluntu telefon",
                        ReportType.FOUND, new BigDecimal("0.8500"), 85, "HIGH", MatchStatus.PENDING,
                        Instant.parse("2026-12-01T10:00:00Z"))));

        mockMvc.perform(get("/api/reports/my/5/matches"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(100))
                .andExpect(jsonPath("$.data[0].counterReportId").value(9))
                .andExpect(jsonPath("$.data[0].scorePercent").value(85))
                .andExpect(jsonPath("$.data[0].confidenceLabel").value("HIGH"))
                .andExpect(jsonPath("$.data[0].reporterEmail").doesNotExist())
                .andExpect(jsonPath("$.data[0].email").doesNotExist())
                .andExpect(jsonPath("$.data[0].passwordHash").doesNotExist())
                .andExpect(jsonPath("$.data[0].privateDetails").doesNotExist())
                .andExpect(jsonPath("$.data[0].moderationNote").doesNotExist());
    }

    @WithMockUser(roles = "USER")
    @Test
    void myMatchDetail_returnsCounterReportAndBreakdown() throws Exception {
        MatchSummaryResponse summary = new MatchSummaryResponse(100L, 5L, "Kayıp telefon", ReportType.LOST,
                9L, "Buluntu telefon", ReportType.FOUND, new BigDecimal("0.8500"), 85, "HIGH",
                MatchStatus.PENDING, Instant.parse("2026-12-01T10:00:00Z"));
        ReportDetailResponse counter = new ReportDetailResponse(9L, ReportType.FOUND, "Buluntu telefon",
                "Kütüphanede bulundu", 1L, "Elektronik", null, null, null, null, null, null, null, null,
                "Kütüphane", Instant.now(), ReportStatus.PUBLISHED, Instant.now(), Instant.now(), Instant.now(), List.of());
        when(matchQueryService.getMyMatchDetail(5L, 100L)).thenReturn(new MatchDetailResponse(summary, counter,
                List.of(new com.fynora.matching.dto.ScoreBreakdownItem("CATEGORY", 25, 100.0, true))));

        mockMvc.perform(get("/api/reports/my/5/matches/100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.counterReport.id").value(9))
                .andExpect(jsonPath("$.data.breakdown[0].criterion").value("CATEGORY"))
                .andExpect(jsonPath("$.data.counterReport.reporterEmail").doesNotExist())
                .andExpect(jsonPath("$.data.counterReport.privateDetails").doesNotExist());
    }

    @WithMockUser(roles = "USER")
    @Test
    void adminMatches_regularUser_returns403WithStandardBody() throws Exception {
        mockMvc.perform(get("/api/admin/matches"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @WithMockUser(roles = "INSTITUTION_MANAGER")
    @Test
    void adminMatches_institutionManager_isAllowedAndAcceptsFilters() throws Exception {
        when(matchQueryService.listForAdmin(eq(MatchStatus.PENDING), eq(3L), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(adminResponse())));

        mockMvc.perform(get("/api/admin/matches").param("status", "PENDING").param("institutionId", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].status").value("PENDING"))
                .andExpect(jsonPath("$.data.content[0].breakdown[0].criterion").value("CATEGORY"));
    }

    @WithMockUser(roles = "SUPER_ADMIN")
    @Test
    void adminMatchDetail_superAdmin_isAllowed() throws Exception {
        when(matchQueryService.getAdminDetail(100L)).thenReturn(adminResponse());

        mockMvc.perform(get("/api/admin/matches/100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(100))
                .andExpect(jsonPath("$.data.scorePercent").value(75));
    }

    @WithMockUser(roles = "INSTITUTION_MANAGER")
    @Test
    void dismissMatch_withNote_returnsUpdatedStatus() throws Exception {
        AdminMatchResponse rejected = new AdminMatchResponse(100L, MatchStatus.REJECTED, new BigDecimal("0.7500"),
                75, "CATEGORY=100.0/25;BRAND=NA/15",
                List.of(new com.fynora.matching.dto.ScoreBreakdownItem("CATEGORY", 25, 100.0, true)),
                adminResponse().lostReport(), adminResponse().foundReport(), 9L, Instant.now(), "yanlış eşleşme",
                Instant.now(), Instant.now());
        when(matchQueryService.dismiss(100L, "yanlış eşleşme")).thenReturn(rejected);

        mockMvc.perform(patch("/api/admin/matches/100/dismiss")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"yanlış eşleşme\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("REJECTED"))
                .andExpect(jsonPath("$.data.decisionNote").value("yanlış eşleşme"));
    }

    @WithMockUser(roles = "INSTITUTION_MANAGER")
    @Test
    void dismissMatch_noteTooLong_returns400() throws Exception {
        String longNote = "a".repeat(1001);

        mockMvc.perform(patch("/api/admin/matches/100/dismiss")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\":\"" + longNote + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.note").exists());
    }

    @WithMockUser(roles = "SUPER_ADMIN")
    @Test
    void adminMatches_invalidStatusFilter_returns400() throws Exception {
        mockMvc.perform(get("/api/admin/matches").param("status", "UNKNOWN"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    private static AdminMatchResponse adminResponse() {
        Instant now = Instant.parse("2026-12-01T10:00:00Z");
        return new AdminMatchResponse(100L, MatchStatus.PENDING, new BigDecimal("0.7500"), 75,
                "CATEGORY=100.0/25;BRAND=NA/15",
                List.of(new com.fynora.matching.dto.ScoreBreakdownItem("CATEGORY", 25, 100.0, true)),
                new AdminMatchResponse.MatchReportBrief(5L, "Kayıp telefon", ReportType.LOST, ReportStatus.PUBLISHED,
                        1L, "Elektronik", 3L, "Kurum", 7L, "Kütüphane", now),
                new AdminMatchResponse.MatchReportBrief(9L, "Buluntu telefon", ReportType.FOUND, ReportStatus.PUBLISHED,
                        1L, "Elektronik", 3L, "Kurum", 8L, "Kütüphane", now),
                null, null, null, now, now);
    }
}
