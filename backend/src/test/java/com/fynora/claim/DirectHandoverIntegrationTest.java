package com.fynora.claim;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fynora.category.entity.Category;
import com.fynora.category.repository.CategoryRepository;
import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.handover.entity.Handover;
import com.fynora.notification.entity.Notification;
import com.fynora.privacy.service.PersonalDataEraser;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.security.JwtService;
import com.fynora.user.entity.User;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

/** Kurum olmadan teslim: gizli soru, bulan kişinin kararı, buluşma ve kod; gerçek veritabanıyla. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@TestPropertySource(properties = {
        "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789",
        "fynora.storage.base-path=target/test-storage",
        "fynora.listing.verified-email-required=true"
})
class DirectHandoverIntegrationTest {

    private static final String PLACE = "Kantin";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private EntityManager em;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private PersonalDataEraser eraser;

    private User finder;
    private User owner;
    private User other;

    @BeforeEach
    void setUp() {
        finder = user(User.GlobalRole.USER);
        owner = user(User.GlobalRole.USER);
        other = user(User.GlobalRole.USER);
    }

    // --- İlan ---

    @Test
    void securityDeskPlaceIsNeverPublic_butTheQuestionIs() throws Exception {
        long report = desk();
        call(get("/api/reports/" + report), other, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.handoverMode").value("SECURITY_DESK"))
                .andExpect(jsonPath("$.data.ownerQuestion").value("İçinde ne vardı?"))
                .andExpect(content().string(not(containsString("A Blok"))));
        call(get("/api/reports/my/" + report), finder, null)
                .andExpect(jsonPath("$.data.dropOffPlace").value("A Blok güvenlik masası"));
        call(get("/api/reports/my/allowance"), finder, null).andExpect(jsonPath("$.data.directHandover").value(true));
    }

    @Test
    void valuablesAndCardsCannotBeHandedOverPrivately() throws Exception {
        create("Çanta ve Cüzdan", "IN_PERSON", null, "İçinde ne vardı?", false).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("değerli eşya")));
        for (String category : List.of("Belgeler ve Kartlar", "Takı ve Aksesuar")) {
            create(category, "IN_PERSON", null, "Rengi ne?", true).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.message").value(containsString("elden verilemez")));
            create(category, "SECURITY_DESK", "Ana kapı", "Rengi ne?", null).andExpect(status().isCreated());
        }
    }

    @Test
    void editingCannotBypassTheCategoryRule_norChangeTheQuestionUnderPendingAnswers() throws Exception {
        long report = inPerson();
        call(put("/api/reports/" + report), finder, body("Belgeler ve Kartlar", "IN_PERSON", null, "Rengi ne?", true))
                .andExpect(status().isBadRequest());
        claim(owner, report);
        call(put("/api/reports/" + report), finder,
                body("Çanta ve Cüzdan", "IN_PERSON", null, "İçinde ne vardı?", true)).andExpect(status().isOk());
        call(put("/api/reports/" + report), finder,
                body("Çanta ve Cüzdan", "IN_PERSON", null, "Başka soru?", true)).andExpect(status().isConflict());
    }

    @Test
    void planNeedsAQuestionWithoutContactDetails() throws Exception {
        create("Çanta ve Cüzdan", "IN_PERSON", null, " ", true).andExpect(status().isBadRequest());
        create("Çanta ve Cüzdan", "SECURITY_DESK", null, "Ne vardı?", null).andExpect(status().isBadRequest());
        create("Çanta ve Cüzdan", "IN_PERSON", null, "0532 123 45 67 ara", true).andExpect(status().isBadRequest());
    }

    // --- Cevap ve karar ---

    @Test
    void finderSeesAnswersWithoutNames_othersSeeNothing() throws Exception {
        long report = inPerson();
        claim(owner, report);
        call(get("/api/reports/my/" + report + "/claims"), finder, null).andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].answer").value("Mavi defter"))
                .andExpect(content().string(not(containsString(owner.getFullName()))))
                .andExpect(content().string(not(containsString(owner.getEmail()))));
        call(get("/api/reports/my/" + report + "/claims"), other, null).andExpect(status().isForbidden());
        call(get("/api/reports/my/" + report + "/claims"), owner, null).andExpect(status().isForbidden());
        assertThat(notifications(finder, "FoundReport")).hasSize(1);
    }

    @Test
    void answersWithContactDetailsAndUnverifiedAccountsAreRefused() throws Exception {
        long report = inPerson();
        call(post("/api/claims"), owner, claimBody(report, "ara beni 0532 123 45 67")).andExpect(status().isBadRequest());
        em.createNativeQuery("update users set email_verified_at = null where id = :id")
                .setParameter("id", owner.getId()).executeUpdate();
        call(post("/api/claims"), owner, claimBody(report, "Mavi defter")).andExpect(status().isForbidden());
    }

    @Test
    void onlyTheFinderDecides_andStrangersCannotTellTheClaimExists() throws Exception {
        long claim = claim(owner, inPerson());
        call(patch("/api/claims/" + claim + "/finder/accept"), owner, null).andExpect(status().isForbidden());
        call(patch("/api/claims/" + claim + "/finder/accept"), other, null).andExpect(status().isNotFound());
        call(patch("/api/claims/" + claim + "/finder/accept"), finder, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("APPROVED"));
    }

    @Test
    void oldFlowClaimsAreNotOpenedToTheFinder() throws Exception {
        long report = id(create("Çanta ve Cüzdan", null, null, null, null).andExpect(status().isCreated()));
        long claim = claim(owner, report);
        call(get("/api/reports/my/" + report + "/claims"), finder, null).andExpect(jsonPath("$.data", hasSize(0)));
        call(patch("/api/claims/" + claim + "/finder/accept"), finder, null).andExpect(status().isNotFound());
        assertThat(notifications(finder, "FoundReport")).isEmpty();
    }

    // --- Buluşma ve teslim ---

    @Test
    void wholeInPersonFlow() throws Exception {
        long report = inPerson();
        long claim = claim(owner, report);
        long second = claim(other, report);
        call(put("/api/claims/" + claim + "/meeting"), finder, meeting(noon(1))).andExpect(status().isConflict());
        call(patch("/api/claims/" + claim + "/finder/accept"), finder, null).andExpect(status().isOk());
        assertThat(claimStatus(second)).isEqualTo(ClaimStatus.REJECTED);

        call(put("/api/claims/" + claim + "/meeting"), finder, meeting(noon(1))).andExpect(status().isOk());
        call(patch("/api/claims/" + claim + "/meeting/accept"), finder, meeting(noon(1)))
                .andExpect(status().isConflict());
        call(put("/api/claims/" + claim + "/meeting"), owner, meeting(noon(2))).andExpect(status().isOk());
        call(patch("/api/claims/" + claim + "/meeting/accept"), finder, meeting(noon(1)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value(containsString("değişti")));
        call(post("/api/claims/" + claim + "/received"), owner, null).andExpect(status().isConflict());
        call(patch("/api/claims/" + claim + "/meeting/accept"), finder, meeting(noon(2))).andExpect(status().isOk());

        String code = JsonPath.read(body(call(get("/api/claims/my/" + claim), owner, null)),
                "$.data.direct.meeting.code");
        assertThat(code).matches("\\d{4}");
        String finderView = body(call(get("/api/reports/my/" + report + "/claims"), finder, null));
        assertThat((Object) JsonPath.read(finderView, "$.data[0].meeting.code")).isNull();

        String wrong = code.equals("0000") ? "1111" : "0000";
        call(post("/api/claims/" + claim + "/finder/complete"), finder, codeBody(wrong)).andExpect(status().isBadRequest());
        call(post("/api/claims/" + claim + "/finder/complete"), owner, codeBody(code)).andExpect(status().isForbidden());
        call(post("/api/claims/" + claim + "/finder/complete"), finder, codeBody(code)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"))
                .andExpect(jsonPath("$.data.answer").isEmpty());
        em.flush();
        em.clear();
        assertThat(em.find(ItemReport.class, report).getStatus()).isEqualTo(ReportStatus.CLOSED);
        Handover handover = em.createQuery("select h from Handover h where h.claim.id = :id", Handover.class)
                .setParameter("id", claim).getSingleResult();
        assertThat(handover.getReceivedBy().getId()).isEqualTo(owner.getId());
        assertThat(handover.getPerformedBy().getId()).isEqualTo(finder.getId());
    }

    @Test
    void codeGuessingIsLimited() throws Exception {
        long claim = accepted(inPerson());
        call(put("/api/claims/" + claim + "/meeting"), finder, meeting(noon(1)));
        call(patch("/api/claims/" + claim + "/meeting/accept"), owner, meeting(noon(1))).andExpect(status().isOk());
        String code = JsonPath.read(body(call(get("/api/claims/my/" + claim), owner, null)),
                "$.data.direct.meeting.code");
        String wrong = code.equals("0000") ? "1111" : "0000";
        for (int i = 0; i < 5; i++) {
            call(post("/api/claims/" + claim + "/finder/complete"), finder, codeBody(wrong))
                    .andExpect(status().isBadRequest());
        }
        call(post("/api/claims/" + claim + "/finder/complete"), finder, codeBody(code))
                .andExpect(status().isTooManyRequests());
        // Kod kilitlense de eşya sahibi teslim aldığını bildirebilir.
        call(post("/api/claims/" + claim + "/received"), owner, null).andExpect(status().isOk());
    }

    @Test
    void meetingMustBeDaytimeSoonAndOnTheList() throws Exception {
        long claim = accepted(inPerson());
        String url = "/api/claims/" + claim + "/meeting";
        call(put(url), finder, meeting(noon(-1))).andExpect(status().isBadRequest());
        call(put(url), finder, meeting(noon(20))).andExpect(status().isBadRequest());
        call(put(url), finder, meeting(ZonedDateTime.ofInstant(noon(1), ZoneId.of("Europe/Istanbul")).withHour(23)
                .toInstant())).andExpect(status().isBadRequest());
        call(put(url), finder, "{\"place\":\"Bizim ev\",\"meetingAt\":\"" + noon(1) + "\"}")
                .andExpect(status().isBadRequest());
        call(put(url), other, meeting(noon(1))).andExpect(status().isNotFound());
    }

    @Test
    void deskPlaceIsShownOnlyAfterAcceptance_andOwnerConfirms() throws Exception {
        long report = desk();
        long claim = claim(owner, report);
        call(get("/api/claims/my/" + claim), owner, null)
                .andExpect(content().string(not(containsString("A Blok"))));
        call(patch("/api/claims/" + claim + "/finder/accept"), finder, null).andExpect(status().isOk());
        call(get("/api/claims/my/" + claim), owner, null)
                .andExpect(jsonPath("$.data.direct.dropOffPlace").value("A Blok güvenlik masası"));
        call(put("/api/claims/" + claim + "/meeting"), finder, meeting(noon(1))).andExpect(status().isConflict());
        call(post("/api/claims/" + claim + "/received"), finder, null).andExpect(status().isForbidden());
        call(post("/api/claims/" + claim + "/received"), owner, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));
    }

    @Test
    void revokingOrCancellingClearsTheMeetingAndReopensOtherAnswers() throws Exception {
        long report = inPerson();
        long claim = claim(owner, report);
        long second = claim(other, report);
        call(patch("/api/claims/" + claim + "/finder/accept"), finder, null);
        call(put("/api/claims/" + claim + "/meeting"), finder, meeting(noon(1)));
        call(patch("/api/claims/" + claim + "/finder/revoke"), finder, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.meeting").isEmpty());
        assertThat(claimStatus(second)).isEqualTo(ClaimStatus.PENDING);
        em.flush();
        assertThat(em.createQuery("select d.place from DirectHandover d where d.claim.id = :id", String.class)
                .setParameter("id", claim).getSingleResult()).isNull();
        call(patch("/api/claims/" + second + "/finder/accept"), finder, null).andExpect(status().isOk());
        call(patch("/api/claims/" + second + "/cancel"), other, null).andExpect(status().isOk());
        assertThat(em.find(ItemReport.class, report).getStatus()).isEqualTo(ReportStatus.PUBLISHED);
    }

    @Test
    void finderCanDropTheItemOffAfterAFailedMeeting() throws Exception {
        long report = inPerson();
        long claim = accepted(report);
        call(put("/api/claims/" + claim + "/meeting"), finder, meeting(noon(1)));
        call(patch("/api/claims/" + claim + "/meeting/accept"), owner, meeting(noon(1))).andExpect(status().isOk());
        String url = "/api/reports/my/" + report + "/drop-off";
        String place = "{\"place\":\"A Blok güvenlik masası\"}";
        call(patch(url), owner, place).andExpect(status().isForbidden());
        call(patch(url), finder, "{\"place\":\" \"}").andExpect(status().isBadRequest());
        call(patch(url), finder, "{\"place\":\"0532 123 45 67\"}").andExpect(status().isBadRequest());
        call(patch(url), finder, place).andExpect(status().isOk());
        call(patch(url), finder, place).andExpect(status().isConflict());
        call(get("/api/claims/my/" + claim), owner, null)
                .andExpect(jsonPath("$.data.direct.mode").value("SECURITY_DESK"))
                .andExpect(jsonPath("$.data.direct.dropOffPlace").value("A Blok güvenlik masası"))
                .andExpect(jsonPath("$.data.direct.meeting").isEmpty());
        call(get("/api/reports/" + report), other, null).andExpect(content().string(not(containsString("A Blok"))));
        assertThat(notifications(owner, "OwnershipClaim")).singleElement()
                .satisfies(n -> assertThat(n.getContent()).contains("görevliye").doesNotContain("A Blok"));
        call(post("/api/claims/" + claim + "/received"), owner, null).andExpect(status().isOk());
        assertThat(em.find(ItemReport.class, report).getStatus()).isEqualTo(ReportStatus.CLOSED);
    }

    @Test
    void droppingOffWithoutAnyAnswerKeepsTheListingOpen() throws Exception {
        long report = inPerson();
        call(patch("/api/reports/my/" + report + "/drop-off"), finder, "{\"place\":\"Ana kapı güvenliği\"}")
                .andExpect(status().isOk());
        long claim = claim(owner, report);
        call(patch("/api/claims/" + claim + "/finder/accept"), finder, null).andExpect(status().isOk());
        call(get("/api/claims/my/" + claim), owner, null)
                .andExpect(jsonPath("$.data.direct.dropOffPlace").value("Ana kapı güvenliği"));
    }

    // --- Sorun, istatistik, kişisel veri ---

    @Test
    void problemReachesTheAdminWhoCanStillDecide() throws Exception {
        User admin = user(User.GlobalRole.SUPER_ADMIN);
        long claim = claim(owner, inPerson());
        assertThat(notifications(admin, "OwnershipClaim")).isEmpty();
        long before = pendingStat(admin);
        call(post("/api/claims/" + claim + "/problem"), owner, "{\"note\":\"Cevap vermiyor\"}")
                .andExpect(status().isOk());
        call(post("/api/claims/" + claim + "/problem"), other, "{\"note\":\"x\"}").andExpect(status().isNotFound());
        assertThat(notifications(admin, "DirectProblem")).hasSize(1);
        call(get("/api/admin/claims/" + claim), admin, null)
                .andExpect(jsonPath("$.data.direct.claimantProblem").value("Cevap vermiyor"));
        call(patch("/api/admin/claims/" + claim + "/approve"), admin, "{}").andExpect(status().isOk());
        assertThat(pendingStat(admin)).isEqualTo(before);
    }

    @Test
    void exportAndErasureCoverTheMeeting() throws Exception {
        long report = inPerson();
        long claim = accepted(report);
        call(put("/api/claims/" + claim + "/meeting"), finder, meeting(noon(1)));
        assertThat(body(call(get("/api/users/me/privacy/export"), owner, null))).contains(PLACE);
        assertThat(body(call(get("/api/users/me/privacy/export"), finder, null))).contains("bulduklarinizinTeslimi", PLACE)
                .doesNotContain("Mavi defter", owner.getFullName());
        em.flush();
        em.clear();
        eraser.eraseClaim(em.find(OwnershipClaim.class, claim));
        assertThat(em.createQuery("select count(d) from DirectHandover d where d.claim.id = :id", Long.class)
                .setParameter("id", claim).getSingleResult()).isZero();
    }

    // --- Yardımcılar ---

    private long inPerson() throws Exception {
        return id(create("Çanta ve Cüzdan", "IN_PERSON", null, "İçinde ne vardı?", true)
                .andExpect(status().isCreated()));
    }

    private long desk() throws Exception {
        return id(create("Çanta ve Cüzdan", "SECURITY_DESK", "A Blok güvenlik masası", "İçinde ne vardı?", null)
                .andExpect(status().isCreated()));
    }

    private long accepted(long report) throws Exception {
        long claim = claim(owner, report);
        call(patch("/api/claims/" + claim + "/finder/accept"), finder, null).andExpect(status().isOk());
        return claim;
    }

    private ResultActions create(String category, String mode, String place, String question, Boolean noValuables)
            throws Exception {
        return call(post("/api/reports"), finder, body(category, mode, place, question, noValuables));
    }

    private String body(String category, String mode, String place, String question, Boolean noValuables) {
        Category found = categoryRepository.findAll().stream().filter(c -> c.getName().equals(category)).findFirst()
                .orElseThrow();
        return """
                {"title":"Siyah sırt çantası","description":"Kantinde masanın altında buldum, sahibini arıyorum.",
                "categoryId":%d,"type":"FOUND","incidentAt":"%s","location":"Kantin","handoverMode":%s,
                "dropOffPlace":%s,"ownerQuestion":%s,"noValuables":%s}
                """.formatted(found.getId(), Instant.now().minusSeconds(3600), quote(mode), quote(place),
                quote(question), noValuables);
    }

    private static String quote(String value) {
        return value == null ? "null" : "\"" + value + "\"";
    }

    private long claim(User user, long report) throws Exception {
        return id(call(post("/api/claims"), user, claimBody(report, "Mavi defter")).andExpect(status().isCreated()));
    }

    private static String claimBody(long report, String answer) {
        return "{\"itemReportId\":" + report + ",\"justification\":\"Dün kantinde unuttum\",\"verificationDetails\":\""
                + answer + "\"}";
    }

    private static String meeting(Instant at) {
        return "{\"place\":\"" + PLACE + "\",\"meetingAt\":\"" + at + "\"}";
    }

    private static String codeBody(String code) {
        return "{\"code\":\"" + code + "\"}";
    }

    private static Instant noon(int days) {
        return ZonedDateTime.now(ZoneId.of("Europe/Istanbul")).plusDays(days).withHour(12).withMinute(0).withSecond(0)
                .withNano(0).toInstant();
    }

    private ClaimStatus claimStatus(long claim) {
        em.flush();
        em.clear();
        return em.find(OwnershipClaim.class, claim).getStatus();
    }

    private long pendingStat(User admin) throws Exception {
        return ((Number) JsonPath.read(body(call(get("/api/admin/stats"), admin, null)), "$.data.pendingClaims"))
                .longValue();
    }

    private List<Notification> notifications(User user, String reference) {
        em.flush();
        return em.createQuery("select n from Notification n where n.recipient.id = :id and n.referenceType = :ref",
                Notification.class).setParameter("id", user.getId()).setParameter("ref", reference).getResultList();
    }

    private static String body(ResultActions actions) throws Exception {
        return actions.andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }

    private static long id(ResultActions actions) throws Exception {
        return ((Number) JsonPath.read(actions.andReturn().getResponse().getContentAsString(), "$.data.id"))
                .longValue();
    }

    private ResultActions call(MockHttpServletRequestBuilder request, User user, String json) throws Exception {
        em.flush();
        em.clear();
        request.header("Authorization", "Bearer " + jwtService.generateAccessToken(user));
        return mvc.perform(json == null ? request : request.contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private User user(User.GlobalRole role) {
        User user = new User();
        user.setEmail("elden-" + UUID.randomUUID() + "@example.com");
        user.setFullName("Deneme " + UUID.randomUUID());
        user.setPasswordHash("kullanilmiyor");
        user.setGlobalRole(role);
        user.setStatus(User.UserStatus.ACTIVE);
        em.persist(user);
        em.flush();
        em.createNativeQuery("update users set email_verified_at = now() where id = :id")
                .setParameter("id", user.getId()).executeUpdate();
        em.refresh(user);
        return user;
    }
}
