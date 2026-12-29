package com.fynora.privacy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fynora.category.entity.Category;
import com.fynora.category.repository.CategoryRepository;
import com.fynora.claim.entity.ClaimEvidence;
import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.handover.entity.Handover;
import com.fynora.institution.entity.Institution;
import com.fynora.institution.entity.InstitutionMembership;
import com.fynora.matching.entity.MatchSuggestion;
import com.fynora.notification.entity.Notification;
import com.fynora.privacy.config.RetentionProperties;
import com.fynora.privacy.entity.AccessRecord;
import com.fynora.privacy.entity.DisposalRecord;
import com.fynora.privacy.repository.DisposalRecordRepository;
import com.fynora.privacy.service.PersonalDataEraser;
import com.fynora.privacy.service.RetentionJob;
import com.fynora.report.entity.ItemPrivateDetail;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.report.entity.ReportPhoto;
import com.fynora.security.JwtService;
import com.fynora.storage.StorageService;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;

/** KVKK haklarının ve erişim sınırlarının gerçek HTTP katmanı, yetkilendirme ve PostgreSQL ile doğrulanması. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@ExtendWith(OutputCaptureExtension.class)
@TestPropertySource(properties = {
        "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789",
        "fynora.storage.base-path=target/test-storage"
})
class PrivacyIntegrationTest {

    private static final String PASSWORD = "Sifre12345";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private EntityManager em;
    @Autowired
    private JwtService jwtService;
    @Autowired
    private PasswordEncoder passwordEncoder;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private StorageService storageService;
    @Autowired
    private PersonalDataEraser eraser;
    @Autowired
    private DisposalRecordRepository disposalRepository;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private JdbcTemplate jdbc;

    private User ali;
    private User veli;
    private User admin;

    @BeforeEach
    void setUp() {
        ali = user("Ali Kaya", User.GlobalRole.USER);
        veli = user("Veli Demir", User.GlobalRole.USER);
        admin = user("Süper Yönetici", User.GlobalRole.SUPER_ADMIN);
    }

    // --- Başvurular ---

    @Test
    void request_isVisibleOnlyToOwnerAndSuperAdmin() throws Exception {
        User manager = manager();
        call(post("/api/users/me/privacy/requests"), ali, """
                {"type":"INFORMATION","message":"Hangi verilerim var?"}""").andExpect(status().isCreated());

        call(get("/api/users/me/privacy"), ali, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requests[0].message").value("Hangi verilerim var?"))
                .andExpect(jsonPath("$.data.requests[0].status").value("OPEN"));
        call(get("/api/users/me/privacy"), veli, null).andExpect(jsonPath("$.data.requests").isEmpty());
        call(get("/api/admin/privacy-requests"), veli, null).andExpect(status().isForbidden());
        call(get("/api/admin/privacy-requests"), manager, null).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/privacy-requests")).andExpect(status().isUnauthorized());
        call(get("/api/admin/privacy-requests"), admin, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].email", hasItem(ali.getEmail())));
        assertThat(notifications(admin)).anyMatch(n -> n.getTitle().contains("KVKK"));
    }

    @Test
    void request_isAnsweredOnce_andOnlyBySuperAdmin() throws Exception {
        call(post("/api/users/me/privacy/requests"), ali, """
                {"type":"CORRECTION","message":"Adım yanlış"}""").andExpect(status().isCreated());
        Long id = em.createQuery("select max(r.id) from PrivacyRequest r", Long.class).getSingleResult();
        String answer = "{\"accepted\":false,\"answer\":\"Gerekçe: kimlik doğrulanamadı.\"}";

        call(post("/api/admin/privacy-requests/" + id + "/answer"), veli, answer).andExpect(status().isForbidden());
        call(post("/api/admin/privacy-requests/" + id + "/answer"), admin, "{\"accepted\":false,\"answer\":\" \"}")
                .andExpect(status().isBadRequest());
        call(post("/api/admin/privacy-requests/" + id + "/answer"), admin, answer).andExpect(status().isOk());
        call(post("/api/admin/privacy-requests/" + id + "/answer"), admin, answer).andExpect(status().isConflict());

        call(get("/api/users/me/privacy"), ali, null)
                .andExpect(jsonPath("$.data.requests[0].status").value("REJECTED"))
                .andExpect(jsonPath("$.data.requests[0].answer").value("Gerekçe: kimlik doğrulanamadı."));
        assertThat(notifications(ali)).anyMatch(n -> n.getTitle().contains("yanıtlandı")
                && !n.getContent().contains("Gerekçe"));
    }

    @Test
    void openRequests_areLimited() throws Exception {
        for (int i = 0; i < 5; i++) {
            call(post("/api/users/me/privacy/requests"), ali, "{\"type\":\"INFORMATION\",\"message\":\"x\"}")
                    .andExpect(status().isCreated());
        }
        call(post("/api/users/me/privacy/requests"), ali, "{\"type\":\"INFORMATION\",\"message\":\"x\"}")
                .andExpect(status().isConflict());
    }

    // --- Aydınlatma ---

    @Test
    void register_recordsNoticeVersion_butDoesNotRequireIt() throws Exception {
        String withNotice = "kvkk-" + UUID.randomUUID() + "@example.com";
        register(withNotice, ",\"privacyNoticeVersion\":\"2026-12-28\"").andExpect(status().isCreated());
        User saved = userRepository.findByEmail(withNotice).orElseThrow();
        call(get("/api/users/me/privacy"), saved, null)
                .andExpect(jsonPath("$.data.noticeVersion").value("2026-12-28"));

        register("kvkk-" + UUID.randomUUID() + "@example.com", "").andExpect(status().isCreated());
        register("kvkk-" + UUID.randomUUID() + "@example.com", ",\"privacyNoticeVersion\":\"<script>\"")
                .andExpect(status().isBadRequest());
    }

    @Test
    void newNoticeVersion_isAddedToHistory_sameVersionIsNot() throws Exception {
        for (String version : List.of("2026-12-28", "2026-12-28", "2027-01-15")) {
            call(post("/api/users/me/privacy/notice"), ali, "{\"version\":\"" + version + "\"}")
                    .andExpect(status().isOk());
        }
        assertThat(em.createQuery("select v.version from PrivacyNoticeView v where v.userId = :id order by v.id",
                String.class).setParameter("id", ali.getId()).getResultList())
                .containsExactly("2026-12-28", "2027-01-15");
    }

    // --- Veri dökümü ---

    @Test
    void export_containsOwnData_butNotOthersOrSecrets() throws Exception {
        ItemReport own = report(ali, ReportType.FOUND, ReportStatus.PUBLISHED);
        claim(veli, own, ClaimStatus.PENDING);

        call(get("/api/users/me/privacy/export"), ali, null).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.hesap.eposta").value(ali.getEmail()))
                .andExpect(jsonPath("$.data.ilanlar[0].ayirtEdiciOzellikler").value("gizli çizik"))
                .andExpect(content().string(not(containsString("Veli"))))
                .andExpect(content().string(not(containsString("bana ait çünkü"))))
                .andExpect(content().string(not(containsString(ali.getPasswordHash()))));
        call(get("/api/users/me/privacy/export"), veli, null)
                .andExpect(jsonPath("$.data.sahiplikTalepleri[0].aciklama").value("bana ait çünkü"))
                .andExpect(content().string(not(containsString("gizli çizik"))));
        mvc.perform(get("/api/users/me/privacy/export")).andExpect(status().isUnauthorized());
    }

    // --- Hesap silme ---

    @Test
    void delete_erasesAccountListingsClaimsAndNotifications() throws Exception {
        String email = ali.getEmail();
        ItemReport lost = report(ali, ReportType.LOST, ReportStatus.PUBLISHED);
        ItemReport found = report(veli, ReportType.FOUND, ReportStatus.PUBLISHED);
        MatchSuggestion match = match(lost, found);
        notification(veli, "MatchSuggestion", match.getId());
        notification(ali, "ItemReport", lost.getId());
        OwnershipClaim pending = claim(ali, found, ClaimStatus.PENDING);
        pending.setMatchSuggestion(match);
        em.flush();

        delete(ali, PASSWORD).andExpect(status().isOk());
        em.flush();
        em.clear();

        User gone = em.find(User.class, ali.getId());
        assertThat(gone.getEmail()).isEqualTo("silinmis-" + ali.getId() + "@fynora.invalid");
        assertThat(gone.getFullName()).isEqualTo("Silinmiş kullanıcı");
        assertThat(gone.getDeletedAt()).isNotNull();
        assertThat(em.find(ItemReport.class, lost.getId())).isNull();
        assertThat(em.find(MatchSuggestion.class, match.getId())).isNull();
        assertThat(em.find(OwnershipClaim.class, pending.getId())).isNull();
        assertThat(em.find(ItemReport.class, found.getId()).getTitle()).isEqualTo("Mavi termos");
        assertThat(notifications(ali)).isEmpty();
        assertThat(notifications(veli)).noneMatch(n -> "MatchSuggestion".equals(n.getReferenceType()));
        assertThat(em.createQuery("select d from DisposalRecord d where d.subjectUserId = :id", DisposalRecord.class)
                .setParameter("id", ali.getId()).getResultList()).hasSize(1);
        // Eski oturum ve eski şifre çalışmaz, e-posta yeniden kullanılabilir.
        call(get("/api/users/me"), ali, null).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isUnauthorized());
        assertThat(userRepository.existsByEmail(email)).isFalse();
    }

    @Test
    void delete_keepsHandoverProof_withoutClaimContent() throws Exception {
        ItemReport found = report(veli, ReportType.FOUND, ReportStatus.CLOSED);
        OwnershipClaim completed = claim(ali, found, ClaimStatus.COMPLETED);
        Handover handover = handover(completed);

        delete(ali, PASSWORD).andExpect(status().isOk());
        em.flush();
        em.clear();

        assertThat(em.find(Handover.class, handover.getId()).getReceivedByName()).isEqualTo("Ali Kaya");
        OwnershipClaim kept = em.find(OwnershipClaim.class, completed.getId());
        assertThat(kept.getJustification()).isEqualTo("Silindi");
        assertThat(kept.getVerificationDetails()).isNull();
        assertThat(em.createQuery("select count(e) from ClaimEvidence e where e.claim.id = :id", Long.class)
                .setParameter("id", completed.getId()).getSingleResult()).isZero();
        // Saklanan ad yönetici yanıtında bile görünmez.
        call(get("/api/admin/claims/" + completed.getId()), admin, null).andExpect(status().isOk())
                .andExpect(content().string(not(containsString("Ali Kaya"))));

        // Teslimle sonuçlanmış ilanın sahibi silinirse ilan satırı kalır, içeriği temizlenir.
        delete(em.find(User.class, veli.getId()), PASSWORD).andExpect(status().isOk());
        em.flush();
        em.clear();
        ItemReport emptied = em.find(ItemReport.class, found.getId());
        assertThat(emptied.getTitle()).isEqualTo("Silinmiş ilan");
        assertThat(emptied.getDescription()).isEqualTo("Silindi");
        assertThat(emptied.getDistinguishingFeatures()).isNull();
        assertThat(emptied.getPrivateDetail()).isNull();
        assertThat(emptied.getPhotos()).isEmpty();
    }

    @Test
    void delete_isRefused_forWrongPassword_openClaimOfOthers_andManagers() throws Exception {
        ItemReport found = report(ali, ReportType.FOUND, ReportStatus.PUBLISHED);
        claim(veli, found, ClaimStatus.PENDING);

        delete(ali, "yanlis-sifre").andExpect(status().isBadRequest());
        delete(ali, PASSWORD).andExpect(status().isConflict());
        delete(admin, PASSWORD).andExpect(status().isConflict());
        delete(manager(), PASSWORD).andExpect(status().isConflict());
        mvc.perform(post("/api/users/me/delete").contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"x\"}")).andExpect(status().isUnauthorized());

        assertThat(em.find(User.class, ali.getId()).getEmail()).startsWith("kvkk-");
        assertThat(em.find(ItemReport.class, found.getId()).getTitle()).isEqualTo("Mavi termos");
    }

    @Test
    void delete_removesPhotoFilesFromStorage_onlyAfterCommit() throws Exception {
        String key = storageService.store(new byte[]{1, 2, 3}, "jpg");
        ItemReport lost = report(ali, ReportType.LOST, ReportStatus.CLOSED);
        photo(lost, key);
        List<Long> users = List.of(ali.getId(), veli.getId(), admin.getId());
        try {
            delete(ali, PASSWORD).andExpect(status().isOk());
            assertThat(storageService.load(key)).hasSize(3);

            TestTransaction.flagForCommit();
            TestTransaction.end();

            assertThatThrownBy(() -> storageService.load(key)).hasMessageContaining("bulunamadı");
            assertThat(jdbc.queryForObject("select count(*) from discarded_files where storage_key = ?",
                    Integer.class, key)).isZero();
        } finally {
            if (TestTransaction.isActive()) {
                TestTransaction.end();
            }
            for (Long id : users) {
                jdbc.update("delete from disposal_records where subject_user_id = ?", id);
                jdbc.update("delete from users where id = ?", id);
            }
        }
    }

    // --- Herkese açık yanıtlar, kurum sınırı, erişim kaydı ---

    @Test
    void publicListing_hasNoOwnerOrPrivateInformation() throws Exception {
        ItemReport found = report(ali, ReportType.FOUND, ReportStatus.PUBLISHED);
        for (String url : List.of("/api/reports/" + found.getId(), "/api/reports?q=termos")) {
            mvc.perform(get(url)).andExpect(status().isOk())
                    .andExpect(content().string(not(containsString("Ali Kaya"))))
                    .andExpect(content().string(not(containsString(ali.getEmail()))))
                    .andExpect(content().string(not(containsString("gizli"))));
        }
    }

    @Test
    void managerOfAnotherInstitution_cannotReadClaim_andAccessIsRecorded() throws Exception {
        ItemReport found = report(veli, ReportType.FOUND, ReportStatus.PUBLISHED);
        found.setInstitution(institution());
        OwnershipClaim claim = claim(ali, found, ClaimStatus.PENDING);
        claim.setInstitution(found.getInstitution());
        em.flush();
        User stranger = manager();
        String path = "/api/admin/claims/" + claim.getId();

        call(get(path), stranger, null).andExpect(status().isForbidden());
        call(get(path), admin, null).andExpect(status().isOk());
        call(get("/api/claims/my/" + claim.getId()), veli, null).andExpect(status().isForbidden());

        assertThat(em.createQuery("select a from AccessRecord a where a.path = :path order by a.id",
                AccessRecord.class).setParameter("path", path).getResultList())
                .extracting(AccessRecord::getActorId, AccessRecord::getStatus)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(stranger.getId(), 403),
                        org.assertj.core.groups.Tuple.tuple(admin.getId(), 200));
    }

    // --- Loglar ---

    @Test
    void databaseError_doesNotLogEmail(CapturedOutput output) {
        User duplicate = newUser("Kopya", User.GlobalRole.USER);
        duplicate.setEmail(ali.getEmail());
        assertThatThrownBy(() -> userRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(output.getAll()).contains("uk_users_email").doesNotContain(ali.getEmail());
    }

    @Test
    void https_isEnforcedOnlyForHttpsVisitors() throws Exception {
        mvc.perform(get("/api/categories").header("X-Forwarded-Proto", "https"))
                .andExpect(header().string("Strict-Transport-Security", "max-age=31536000"));
        mvc.perform(get("/api/categories")).andExpect(header().doesNotExist("Strict-Transport-Security"));
    }

    // --- Saklama süreleri ---

    @Test
    void retention_withoutPeriods_deletesNothing() {
        ItemReport old = report(ali, ReportType.LOST, ReportStatus.CLOSED);
        age("item_reports", old.getId());
        job(new RetentionProperties(null, null, null, null, null, null, null)).run();
        assertThat(em.find(ItemReport.class, old.getId())).isNotNull();
    }

    @Test
    void retention_removesOnlyExpiredAndFinishedRecords() {
        ItemReport expired = report(ali, ReportType.LOST, ReportStatus.CLOSED);
        ItemReport recent = report(ali, ReportType.LOST, ReportStatus.CLOSED);
        ItemReport published = report(ali, ReportType.LOST, ReportStatus.PUBLISHED);
        ItemReport found = report(veli, ReportType.FOUND, ReportStatus.CLOSED);
        OwnershipClaim completed = claim(ali, found, ClaimStatus.COMPLETED);
        Handover handover = handover(completed);
        ItemReport foundClosed = report(veli, ReportType.FOUND, ReportStatus.CLOSED);
        OwnershipClaim rejected = claim(ali, foundClosed, ClaimStatus.REJECTED);
        ItemReport foundOpen = report(veli, ReportType.FOUND, ReportStatus.PUBLISHED);
        OwnershipClaim rejectedOnOpen = claim(ali, foundOpen, ClaimStatus.REJECTED);
        age("item_reports", expired.getId());
        age("item_reports", published.getId());
        age("ownership_claims", rejected.getId());
        age("ownership_claims", rejectedOnOpen.getId());
        jdbc.update("update handovers set handed_over_at = now() - interval '400 days' where id = ?", handover.getId());

        job(new RetentionProperties(365, 365, 365, 365, 365, 365, 3650)).run();
        em.flush();
        em.clear();

        assertThat(em.find(ItemReport.class, expired.getId())).isNull();
        assertThat(em.find(ItemReport.class, recent.getId())).isNotNull();
        assertThat(em.find(ItemReport.class, published.getId())).isNotNull();
        assertThat(em.find(OwnershipClaim.class, rejected.getId())).isNull();
        assertThat(em.find(OwnershipClaim.class, rejectedOnOpen.getId())).isNotNull();
        assertThat(em.find(OwnershipClaim.class, completed.getId()).getJustification()).isEqualTo("Silindi");
        assertThat(em.find(Handover.class, handover.getId()).getConfirmationCode()).isNull();
        assertThat(disposalRepository.findAll()).extracting(DisposalRecord::getReason).contains("RETENTION_EXPIRED");
    }

    @Test
    void retention_keepsDeliveredItemReport_asLongAsItsHandover() {
        ItemReport delivered = report(veli, ReportType.FOUND, ReportStatus.CLOSED);
        Handover handover = handover(claim(ali, delivered, ClaimStatus.COMPLETED));
        age("item_reports", delivered.getId());
        jdbc.update("update handovers set handed_over_at = now() - interval '400 days' where id = ?", handover.getId());
        em.clear();

        job(new RetentionProperties(365, null, 1826, null, null, null, null)).run();
        em.flush();
        em.clear();
        assertThat(em.find(ItemReport.class, delivered.getId()).getTitle()).isEqualTo("Mavi termos");

        job(new RetentionProperties(365, null, 365, null, null, null, null)).run();
        em.flush();
        em.clear();
        assertThat(em.find(ItemReport.class, delivered.getId()).getTitle()).isEqualTo("Silinmiş ilan");
    }

    @Test
    void retentionPeriods_rejectInvalidValues() {
        assertThatThrownBy(() -> new RetentionProperties(0, null, null, null, null, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RetentionProperties(null, null, null, null, null, null, 365))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("üç yıl");
    }

    // --- Yardımcılar ---

    private RetentionJob job(RetentionProperties periods) {
        em.flush();
        return new RetentionJob(periods, em, eraser, disposalRepository, transactionManager);
    }

    private void age(String table, Long id) {
        em.flush();
        jdbc.update("update " + table + " set updated_at = now() - interval '400 days' where id = ?", id);
        em.clear();
    }

    private ResultActions register(String email, String extra) throws Exception {
        return mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(
                "{\"fullName\":\"Yeni Kişi\",\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"" + extra + "}"));
    }

    private ResultActions delete(User user, String password) throws Exception {
        return call(post("/api/users/me/delete"), user, "{\"password\":\"" + password + "\"}");
    }

    private ResultActions call(MockHttpServletRequestBuilder request, User user, String json) throws Exception {
        em.flush();
        request.header("Authorization", "Bearer " + jwtService.generateAccessToken(user));
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(request);
    }

    private List<Notification> notifications(User user) {
        return em.createQuery("select n from Notification n where n.recipient.id = :id", Notification.class)
                .setParameter("id", user.getId()).getResultList();
    }

    private User newUser(String name, User.GlobalRole role) {
        User user = new User();
        user.setEmail("kvkk-" + UUID.randomUUID() + "@example.com");
        user.setFullName(name);
        user.setPasswordHash(passwordEncoder.encode(PASSWORD));
        user.setGlobalRole(role);
        user.setStatus(User.UserStatus.ACTIVE);
        return user;
    }

    private User user(String name, User.GlobalRole role) {
        return userRepository.saveAndFlush(newUser(name, role));
    }

    private Institution institution() {
        Institution institution = new Institution();
        institution.setName("Test Kurumu " + UUID.randomUUID());
        institution.setCode("t-" + UUID.randomUUID().toString().substring(0, 20));
        institution.setStatus(Institution.InstitutionStatus.ACTIVE);
        em.persist(institution);
        return institution;
    }

    private User manager() {
        User manager = user("Kurum Yöneticisi", User.GlobalRole.USER);
        InstitutionMembership membership = new InstitutionMembership();
        membership.setUser(manager);
        membership.setInstitution(institution());
        membership.setRole(InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER);
        em.persist(membership);
        return manager;
    }

    private ItemReport report(User owner, ReportType type, ReportStatus status) {
        Category category = categoryRepository.findAll().get(0);
        ItemReport report = new ItemReport();
        report.setReporter(owner);
        report.setType(type);
        report.setCategory(category);
        report.setTitle("Mavi termos");
        report.setDescription("Kütüphanede unutulan mavi termos.");
        report.setLocation("Kütüphane");
        report.setIncidentAt(Instant.now().minus(1, ChronoUnit.DAYS));
        report.setDistinguishingFeatures("gizli çizik");
        report.setStatus(status);
        ItemPrivateDetail detail = new ItemPrivateDetail();
        detail.setItemReport(report);
        detail.setSecretDetails("gizli not");
        report.setPrivateDetail(detail);
        em.persist(report);
        em.flush();
        return report;
    }

    private void photo(ItemReport report, String key) {
        ReportPhoto photo = new ReportPhoto();
        photo.setItemReport(report);
        photo.setStorageKey(key);
        photo.setContentType("image/jpeg");
        photo.setDisplayOrder(1);
        em.persist(photo);
        em.flush();
        em.refresh(report);
    }

    private MatchSuggestion match(ItemReport lost, ItemReport found) {
        MatchSuggestion match = new MatchSuggestion();
        match.setLostReport(lost);
        match.setFoundReport(found);
        match.setSimilarityScore(new BigDecimal("0.9000"));
        match.setStatus(MatchSuggestion.MatchStatus.PENDING);
        em.persist(match);
        return match;
    }

    private OwnershipClaim claim(User claimant, ItemReport report, ClaimStatus status) {
        OwnershipClaim claim = new OwnershipClaim();
        claim.setClaimant(claimant);
        claim.setItemReport(report);
        claim.setJustification("bana ait çünkü");
        claim.setVerificationDetails("dibinde etiket");
        claim.setStatus(status);
        em.persist(claim);
        ClaimEvidence evidence = new ClaimEvidence();
        evidence.setClaim(claim);
        evidence.setDescription("fatura");
        em.persist(evidence);
        em.flush();
        return claim;
    }

    private Handover handover(OwnershipClaim claim) {
        Handover handover = new Handover();
        handover.setClaim(claim);
        handover.setPerformedBy(admin);
        handover.setReceivedBy(claim.getClaimant());
        handover.setHandedOverAt(Instant.now());
        handover.setConfirmationCode("ABCD2345");
        handover.setStatus(Handover.HandoverStatus.COMPLETED);
        em.persist(handover);
        em.flush();
        return handover;
    }

    private void notification(User recipient, String referenceType, Long referenceId) {
        Notification notification = new Notification();
        notification.setRecipient(recipient);
        notification.setType(Notification.NotificationType.SYSTEM);
        notification.setTitle("Bilgi");
        notification.setContent("Bilgi");
        notification.setReferenceType(referenceType);
        notification.setReferenceId(referenceId);
        em.persist(notification);
    }
}
