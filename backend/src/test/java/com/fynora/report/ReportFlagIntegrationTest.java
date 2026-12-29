package com.fynora.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fynora.category.repository.CategoryRepository;
import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.institution.entity.Institution;
import com.fynora.institution.entity.InstitutionMembership;
import com.fynora.notification.entity.Notification;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.report.entity.ReportFlag;
import com.fynora.report.entity.ReportFlag.FlagReason;
import com.fynora.report.entity.ReportFlag.FlagStatus;
import com.fynora.security.JwtService;
import com.fynora.user.entity.User;
import jakarta.persistence.EntityManager;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/** Yalan ilanı ve yalan bildirimi zorlaştıran kurallar, gerçek veritabanıyla. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@TestPropertySource(properties = {
        "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789",
        "fynora.storage.base-path=target/test-storage",
        "fynora.listing.verified-email-required=true",
        "fynora.listing.daily-limit=3"
})
class ReportFlagIntegrationTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private EntityManager em;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private CategoryRepository categoryRepository;

    private Institution school;
    private User manager;
    private User owner;

    @BeforeEach
    void setUp() {
        school = institution();
        manager = user(true);
        member(manager, school);
        owner = user(true);
    }

    // --- İlan verme sınırları ---

    @Test
    void unverifiedUserCannotCreateOrFlag() throws Exception {
        User stranger = user(false);
        create(stranger).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value(containsString("doğrulayın")));
        call(get("/api/reports/my/allowance"), stranger, null)
                .andExpect(jsonPath("$.data.emailVerificationNeeded").value(true));
        flag(stranger, report(), FlagReason.FAKE).andExpect(status().isForbidden());
    }

    @Test
    void fourthReportInADayIsRefused_butOldOnesDoNotCount_andManagersAreExempt() throws Exception {
        for (int i = 0; i < 3; i++) {
            create(owner).andExpect(status().isCreated());
        }
        call(get("/api/reports/my/allowance"), owner, null).andExpect(jsonPath("$.data.nextAt").isNotEmpty())
                .andExpect(jsonPath("$.data.dailyLimit").value(3));
        create(owner).andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(containsString("3 ilan")));
        em.flush();
        em.createNativeQuery("update item_reports set created_at = now() - interval '25 hours' where id = "
                + "(select min(id) from item_reports where reporter_id = :id)")
                .setParameter("id", owner.getId()).executeUpdate();
        create(owner).andExpect(status().isCreated());
        create(owner).andExpect(status().isConflict());

        for (int i = 0; i < 4; i++) {
            create(manager).andExpect(status().isCreated());
        }
    }

    @Test
    void productionTurnsTheRulesOn() throws Exception {
        var yaml = new YamlPropertySourceLoader().load("prod", new ClassPathResource("application-prod.yaml")).get(0);
        assertThat(yaml.getProperty("fynora.listing.verified-email-required"))
                .hasToString("${FYNORA_LISTING_VERIFIED_EMAIL:true}");
        assertThat(yaml.getProperty("fynora.listing.daily-limit")).hasToString("${FYNORA_LISTING_DAILY_LIMIT:3}");
    }

    // --- Bildirme ---

    @Test
    void fakeFlagsNeverHideTheReport_theyOnlyReachTheManager() throws Exception {
        ItemReport report = report();
        flag(user(true), report, FlagReason.FAKE).andExpect(status().isOk());
        flag(user(true), report, FlagReason.FAKE).andExpect(status().isOk());
        assertThat(flaggedIds()).doesNotContain(report.getId());
        assertThat(notifications(manager, "FlaggedReport")).isEmpty();

        flag(user(true), report, FlagReason.FAKE).andExpect(status().isOk());

        assertThat(fresh(report).getStatus()).isEqualTo(ReportStatus.PUBLISHED);
        assertThat(flaggedIds()).contains(report.getId());
        assertThat(notifications(manager, "FlaggedReport")).hasSize(1);
        assertThat(notifications(owner, "ItemReport")).isEmpty();
        call(get("/api/admin/stats"), manager, null).andExpect(jsonPath("$.data.flaggedReports").value(1));
        // Başka kurumun yöneticisi ne listeyi ne bildirenleri görür.
        User other = user(true);
        member(other, institution());
        call(get("/api/admin/reports/flagged"), other, null).andExpect(jsonPath("$.data", hasSize(0)));
        call(get("/api/admin/reports/" + report.getId() + "/flags"), other, null).andExpect(status().isForbidden());
        call(get("/api/admin/reports/" + report.getId() + "/flags"), owner, null).andExpect(status().isForbidden());
        call(get("/api/admin/reports/" + report.getId() + "/flags"), manager, null)
                .andExpect(jsonPath("$.data", hasSize(3)));
    }

    @Test
    void personalDataFlagsHideUntilDecision_ownerEditCannotBypass_andClearedReportIsProtected() throws Exception {
        ItemReport report = report();
        flag(user(true), report, FlagReason.PERSONAL_DATA).andExpect(status().isOk());
        flag(user(true), report, FlagReason.FAKE).andExpect(status().isOk());
        flag(user(true), report, FlagReason.INAPPROPRIATE).andExpect(status().isOk());
        assertThat(fresh(report).getStatus()).as("gizleyen sebep henüz iki kişi").isEqualTo(ReportStatus.PUBLISHED);

        flag(user(true), report, FlagReason.PERSONAL_DATA).andExpect(status().isOk());
        assertThat(fresh(report).getStatus()).isEqualTo(ReportStatus.PENDING_REVIEW);
        assertThat(notifications(owner, "ItemReport")).hasSize(1);
        call(get("/api/reports/" + report.getId()), user(true), null).andExpect(status().isNotFound());

        call(put("/api/reports/" + report.getId()), owner, body()).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PENDING_REVIEW"));

        call(patch("/api/admin/reports/" + report.getId() + "/approve"), manager, "{}").andExpect(status().isOk());
        assertThat(fresh(report).getStatus()).isEqualTo(ReportStatus.PUBLISHED);
        assertThat(flags(report)).allMatch(f -> f.getStatus() == FlagStatus.DISMISSED);

        flag(user(true), report, FlagReason.PERSONAL_DATA).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("sorun bulunmadı")));
        // İçerik değişince eski karar yeni içeriği korumaz.
        call(put("/api/reports/" + report.getId()), owner, body()).andExpect(status().isOk());
        flag(user(true), report, FlagReason.PERSONAL_DATA).andExpect(status().isOk());
    }

    @Test
    void wronglyHiddenReportReturnsToItsOldPlaceInTheList() throws Exception {
        ItemReport report = report();
        Instant publishedAt = fresh(report).getPublishedAt();
        for (int i = 0; i < 3; i++) {
            flag(user(true), report, FlagReason.INAPPROPRIATE).andExpect(status().isOk());
        }
        assertThat(fresh(report).getStatus()).isEqualTo(ReportStatus.PENDING_REVIEW);
        call(patch("/api/admin/reports/" + report.getId() + "/approve"), manager, "{}").andExpect(status().isOk());
        assertThat(fresh(report).getStatus()).isEqualTo(ReportStatus.PUBLISHED);
        assertThat(fresh(report).getPublishedAt()).isEqualTo(publishedAt);
    }

    @Test
    void managerCanClearOrRemoveAPublishedFlaggedReport() throws Exception {
        ItemReport honest = report();
        ItemReport fake = report();
        for (ItemReport r : List.of(honest, fake)) {
            call(patch("/api/admin/reports/" + r.getId() + "/reject"), manager, "{}").andExpect(status().isConflict());
            for (int i = 0; i < 3; i++) {
                flag(user(true), r, FlagReason.FAKE).andExpect(status().isOk());
            }
        }
        call(patch("/api/admin/reports/" + honest.getId() + "/approve"), manager, "{}").andExpect(status().isOk());
        call(patch("/api/admin/reports/" + fake.getId() + "/reject"), manager, "{\"note\":\"Eşya yok\"}")
                .andExpect(status().isOk());

        assertThat(fresh(honest).getStatus()).isEqualTo(ReportStatus.PUBLISHED);
        assertThat(fresh(fake).getStatus()).isEqualTo(ReportStatus.REJECTED);
        assertThat(flags(fake)).allMatch(f -> f.getStatus() == FlagStatus.UPHELD && f.getDecidedAt() != null);
        assertThat(flaggedIds()).doesNotContain(honest.getId(), fake.getId());
    }

    @Test
    void flagsAreLimitedPerPerson_andUnreliablePeopleStopCounting() throws Exception {
        User troll = user(true);
        ItemReport first = report();
        flag(owner, first, FlagReason.FAKE).andExpect(status().isConflict());
        flag(troll, first, FlagReason.FAKE).andExpect(status().isOk());
        flag(troll, first, FlagReason.INAPPROPRIATE).andExpect(status().isConflict());
        for (int i = 0; i < 4; i++) {
            flag(troll, report(), FlagReason.FAKE).andExpect(status().isOk());
        }
        flag(troll, report(), FlagReason.FAKE).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(containsString("Günde en fazla 5")));

        em.flush();
        em.createNativeQuery("update report_flags set status = 'DISMISSED', created_at = now() - interval '2 days' "
                + "where user_id = :id").setParameter("id", troll.getId()).executeUpdate();
        em.clear();
        ItemReport target = report();
        flag(troll, target, FlagReason.PERSONAL_DATA).andExpect(status().isOk());
        flag(user(true), target, FlagReason.PERSONAL_DATA).andExpect(status().isOk());
        flag(user(true), target, FlagReason.PERSONAL_DATA).andExpect(status().isOk());
        assertThat(fresh(target).getStatus()).isEqualTo(ReportStatus.PUBLISHED);
        assertThat(flaggedIds()).doesNotContain(target.getId());
    }

    @Test
    void approvedClaimKeepsTheReportVisibleSoHandoverCanFinish() throws Exception {
        ItemReport report = report();
        OwnershipClaim claim = new OwnershipClaim();
        claim.setClaimant(user(true));
        claim.setItemReport(report);
        claim.setJustification("benim");
        claim.setStatus(OwnershipClaim.ClaimStatus.APPROVED);
        em.persist(claim);
        for (int i = 0; i < 3; i++) {
            flag(user(true), report, FlagReason.PERSONAL_DATA).andExpect(status().isOk());
        }
        assertThat(fresh(report).getStatus()).isEqualTo(ReportStatus.PUBLISHED);
        assertThat(flaggedIds()).contains(report.getId());
        call(patch("/api/admin/reports/" + report.getId() + "/reject"), manager, "{}").andExpect(status().isConflict());
    }

    @Test
    void flagsLeaveWithTheAccountAndTheReport_andAppearInTheOwnExport() throws Exception {
        User flagger = user(true);
        ItemReport kept = report();
        flag(flagger, kept, FlagReason.FAKE).andExpect(status().isOk());
        call(get("/api/users/me/privacy/export"), flagger, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.bildirdiginizIlanlar", hasSize(1)));
        call(get("/api/users/me/privacy/export"), owner, null)
                .andExpect(jsonPath("$.data.bildirdiginizIlanlar", hasSize(0)));
        call(post("/api/users/me/delete"), flagger, "{\"password\":\"Sifre12345\"}").andExpect(status().isOk());
        assertThat(flags(kept)).isEmpty();

        flag(user(true), kept, FlagReason.FAKE).andExpect(status().isOk());
        call(post("/api/users/me/delete"), owner, "{\"password\":\"Sifre12345\"}").andExpect(status().isOk());
        assertThat(flags(kept)).isEmpty();
    }

    // --- Yardımcılar ---

    private ResultActions flag(User user, ItemReport report, FlagReason reason) throws Exception {
        return call(post("/api/reports/" + report.getId() + "/flags"), user, "{\"reason\":\"" + reason + "\"}");
    }

    private ResultActions create(User user) throws Exception {
        return call(post("/api/reports"), user, body());
    }

    private String body() {
        Long category = categoryRepository.findByNameIgnoreCase("Elektronik").orElseThrow().getId();
        return "{\"title\":\"Mavi termos bulundu\",\"description\":\"Kütüphanede masanın üzerinde duruyordu.\","
                + "\"categoryId\":" + category + ",\"type\":\"FOUND\",\"location\":\"Kütüphane\",\"incidentAt\":\""
                + Instant.now().minus(Duration.ofHours(2)) + "\"}";
    }

    private ResultActions call(MockHttpServletRequestBuilder request, User user, String json) throws Exception {
        em.flush();
        em.clear();
        request.header("Authorization", "Bearer " + jwtService.generateAccessToken(user));
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(request);
    }

    private List<Long> flaggedIds() throws Exception {
        String json = call(get("/api/admin/reports/flagged"), manager, null).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<Number> ids = com.jayway.jsonpath.JsonPath.read(json, "$.data[*].report.id");
        return ids.stream().map(Number::longValue).toList();
    }

    private ItemReport fresh(ItemReport report) {
        em.flush();
        em.clear();
        return em.find(ItemReport.class, report.getId());
    }

    private List<ReportFlag> flags(ItemReport report) {
        em.flush();
        em.clear();
        return em.createQuery("select f from ReportFlag f where f.itemReport.id = :id", ReportFlag.class)
                .setParameter("id", report.getId()).getResultList();
    }

    private List<Notification> notifications(User user, String referenceType) {
        return em.createQuery("select n from Notification n where n.recipient.id = :id and n.referenceType = :type",
                Notification.class).setParameter("id", user.getId()).setParameter("type", referenceType)
                .getResultList();
    }

    private User user(boolean verified) {
        User user = new User();
        user.setEmail("bildir-" + UUID.randomUUID() + "@example.com");
        user.setFullName("Deneme Kişi");
        user.setPasswordHash(passwordEncoder.encode("Sifre12345"));
        user.setGlobalRole(User.GlobalRole.USER);
        user.setStatus(User.UserStatus.ACTIVE);
        em.persist(user);
        em.flush();
        if (verified) {
            em.createNativeQuery("update users set email_verified_at = now() where id = :id")
                    .setParameter("id", user.getId()).executeUpdate();
            em.refresh(user);
        }
        return user;
    }

    private Institution institution() {
        Institution institution = new Institution();
        institution.setName("Test Kurumu " + UUID.randomUUID());
        institution.setCode("t-" + UUID.randomUUID().toString().substring(0, 20));
        institution.setStatus(Institution.InstitutionStatus.ACTIVE);
        em.persist(institution);
        return institution;
    }

    private void member(User user, Institution institution) {
        InstitutionMembership membership = new InstitutionMembership();
        membership.setUser(user);
        membership.setInstitution(institution);
        membership.setRole(InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER);
        em.persist(membership);
        em.flush();
    }

    private ItemReport report() {
        ItemReport report = new ItemReport();
        report.setReporter(em.getReference(User.class, owner.getId()));
        report.setInstitution(em.getReference(Institution.class, school.getId()));
        report.setType(ReportType.FOUND);
        report.setCategory(categoryRepository.findByNameIgnoreCase("Elektronik").orElseThrow());
        report.setTitle("Mavi termos");
        report.setDescription("Kütüphanede unutulan mavi termos.");
        report.setLocation("Kütüphane");
        report.setIncidentAt(Instant.now().minus(Duration.ofDays(1)));
        report.setPublishedAt(Instant.now().minus(Duration.ofDays(2)).truncatedTo(java.time.temporal.ChronoUnit.MILLIS));
        report.setStatus(ReportStatus.PUBLISHED);
        em.persist(report);
        em.flush();
        return report;
    }
}
