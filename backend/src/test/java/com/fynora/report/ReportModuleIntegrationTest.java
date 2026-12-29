package com.fynora.report;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fynora.category.entity.Category;
import com.fynora.category.repository.CategoryRepository;
import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.fynora.institution.entity.Institution;
import com.fynora.institution.entity.InstitutionMembership;
import com.fynora.institution.repository.InstitutionMembershipRepository;
import com.fynora.institution.repository.InstitutionRepository;
import com.fynora.report.dto.PhotoResponse;
import com.fynora.report.dto.ReportCreateRequest;
import com.fynora.report.dto.ReportDetailResponse;
import com.fynora.report.dto.ReportFilter;
import com.fynora.report.dto.ReportSummaryResponse;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.report.service.ReportPhotoService;
import com.fynora.report.service.ReportService;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gerçek PostgreSQL üzerinde (transaction içinde, rollback ile) uçtan uca modül doğrulaması:
 * entity eşlemeleri, Specification tabanlı arama, yetkilendirme ve fotoğraf depolama.
 * DB_PASSWORD ve JWT_SECRET ortam değişkenleri gerektirir (contextLoads ile aynı koşul).
 */
@SpringBootTest
@Transactional
@TestPropertySource(properties = {
        "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789",
        "fynora.storage.base-path=target/test-storage"
})
class ReportModuleIntegrationTest {

    @Autowired
    private ReportService reportService;
    @Autowired
    private ReportPhotoService photoService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private InstitutionRepository institutionRepository;
    @Autowired
    private InstitutionMembershipRepository membershipRepository;
    @Autowired
    private ItemReportRepository reportRepository;

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void seedCategories_arePresentAndRootChildRelationshipIsIntact() {
        Category electronics = categoryRepository.findByNameIgnoreCase("Elektronik").orElseThrow();
        assertThat(electronics.isActive()).isTrue();
        assertThat(categoryRepository.findByParentCategoryId(electronics.getId()))
                .extracting(Category::getName)
                .contains("Telefon", "Bilgisayar", "Tablet", "Kulaklık", "Şarj cihazı");
    }

    @Test
    void publicListCarriesOnlyTheBlurredPreviewOfTheFirstPhoto() throws Exception {
        User owner = saveUser("user");
        authenticate(owner);
        Category electronics = categoryRepository.findByNameIgnoreCase("Elektronik").orElseThrow();
        String marker = "SQLE" + UUID.randomUUID().toString().substring(0, 8);
        ReportDetailResponse withPhotos = createPublished("Bulunan kulaklık " + marker, electronics);
        ReportDetailResponse withoutPhoto = createPublished("Bulunan tablet " + marker, electronics);
        photoService.upload(withPhotos.id(), png(java.awt.Color.RED), null);
        photoService.upload(withPhotos.id(), png(java.awt.Color.BLUE), null);
        SecurityContextHolder.clearContext();

        var list = reportService.listPublic(
                new ReportFilter(null, null, null, null, null, null, null, null, null, null, marker),
                PageRequest.of(0, 20)).getContent();

        assertThat(list).hasSize(2);
        String preview = list.stream().filter(r -> r.id().equals(withPhotos.id())).findFirst().orElseThrow()
                .previewImage();
        assertThat(preview).startsWith("data:image/jpeg;base64,");
        var image = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(
                java.util.Base64.getDecoder().decode(preview.substring(preview.indexOf(',') + 1))));
        assertThat(Math.max(image.getWidth(), image.getHeight())).isEqualTo(20);
        assertThat(new java.awt.Color(image.getRGB(5, 5)).getRed()).isGreaterThan(200);
        assertThat(list.stream().filter(r -> r.id().equals(withoutPhoto.id())).findFirst().orElseThrow()
                .previewImage()).isNull();
    }

    private ReportDetailResponse createPublished(String title, Category category) {
        ReportDetailResponse report = reportService.create(new ReportCreateRequest(title,
                "Kütüphane girişinde danışma bankosunun yanında bulundu.", category.getId(), null, ReportType.FOUND,
                Instant.now().minus(Duration.ofHours(3)), "Merkez Kütüphane", null, null, null, null, null));
        assertThat(report.status()).isEqualTo(ReportStatus.PUBLISHED);
        return report;
    }

    private static org.springframework.mock.web.MockMultipartFile png(java.awt.Color color) throws Exception {
        var image = new java.awt.image.BufferedImage(400, 300, java.awt.image.BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < 300; y++) {
            for (int x = 0; x < 400; x++) {
                image.setRGB(x, y, color.getRGB());
            }
        }
        var out = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "png", out);
        return new org.springframework.mock.web.MockMultipartFile("file", "a.png", "image/png", out.toByteArray());
    }

    @Test
    void createSearchFilterAndAuthorizeReportsEndToEnd() throws Exception {
        User owner = saveUser("user");
        authenticate(owner);

        Category electronics = categoryRepository.findByNameIgnoreCase("Elektronik").orElseThrow();
        Category phone = categoryRepository.findByNameIgnoreCase("Telefon").orElseThrow();
        String uniqueMarker = "SQLE" + UUID.randomUUID().toString().substring(0, 8);

        ReportCreateRequest publishedRequest = new ReportCreateRequest(
                "Kayıp tesla anahtarı " + uniqueMarker,
                "Kütüphane girişinde danışma bankosunun yanında bulundu, siyah renkli kılıfı var.",
                electronics.getId(), phone.getId(), ReportType.LOST,
                Instant.now().minus(Duration.ofHours(3)), "Merkez Kütüphane", "Tesla", "Siyah", null, null, null);
        ReportDetailResponse published = reportService.create(publishedRequest);

        // Kurum zorunlu değildir; normal içerik doğrudan yayınlanır.
        assertThat(published.id()).isNotNull();
        assertThat(published.status()).isEqualTo(ReportStatus.PUBLISHED);
        assertThat(published.institutionId()).isNull();
        assertThat(reportRepository.findById(published.id()).orElseThrow().getInstitution()).isNull();

        // Şüpheli kısa açıklama incelemeye düşer ve herkese açık aramada görünmez.
        ReportDetailResponse pending = reportService.create(new ReportCreateRequest(
                "Kayıp eşya " + uniqueMarker, "kısa", electronics.getId(), null, ReportType.LOST,
                Instant.now().minus(Duration.ofHours(1)), "Kampüs", null, null, null, null, null));
        assertThat(pending.status()).isEqualTo(ReportStatus.PENDING_REVIEW);

        Page<ReportSummaryResponse> searchByMarker = reportService.listPublic(
                new ReportFilter(null, null, null, null, null, null, null, null, null, null, uniqueMarker),
                PageRequest.of(0, 20));
        assertThat(searchByMarker.getContent()).extracting(ReportSummaryResponse::id)
                .contains(published.id())
                .doesNotContain(pending.id());

        Page<ReportSummaryResponse> byCategoryAndTypeAndBrand = reportService.listPublic(
                new ReportFilter(ReportType.LOST, electronics.getId(), null, null, null, "tesla", null,
                        Instant.now().minus(Duration.ofDays(1)), Instant.now(), null, null),
                PageRequest.of(0, 20));
        assertThat(byCategoryAndTypeAndBrand.getContent()).extracting(ReportSummaryResponse::id)
                .contains(published.id());

        Page<ReportSummaryResponse> bySubCategoryAndLocation = reportService.listPublic(
                new ReportFilter(null, null, phone.getId(), null, "kütüphane", null, "siyah",
                        null, null, null, null),
                PageRequest.of(0, 20, Sort.by("incidentAt").descending()));
        assertThat(bySubCategoryAndLocation.getContent()).extracting(ReportSummaryResponse::id)
                .contains(published.id());

        // Türkçe harf, büyük/küçük harf ve kelime sırası aramayı etkilemez; farklı alanlardaki kelimeler birleşir.
        for (String query : List.of("ANAHTARI kayip", "KÜTÜPHANE tesla", "kutuphane siyah anahtari")) {
            assertThat(reportService.listPublic(
                    new ReportFilter(null, null, null, null, null, null, null, null, null, null,
                            query + " " + uniqueMarker), PageRequest.of(0, 20)).getContent())
                    .as(query).extracting(ReportSummaryResponse::id).containsExactly(published.id());
        }

        // Filtreyle çelişen sorgu boş dönmeli.
        Page<ReportSummaryResponse> byWrongType = reportService.listPublic(
                new ReportFilter(ReportType.FOUND, null, null, null, null, null, null, null, null, null, uniqueMarker),
                PageRequest.of(0, 20));
        assertThat(byWrongType.getContent()).isEmpty();

        // Sahibi olmayan normal kullanıcı güncelleyemez / kapatamaz.
        User stranger = saveUser("stranger");
        authenticate(stranger);
        assertThatThrownBy(() -> reportService.close(published.id()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);

        // Fotoğraf yükleme, servis etme ve silme (yerel depolama, geçici test dizini).
        authenticate(owner);
        MockMultipartFile jpeg = new MockMultipartFile("file", "foto.jpg", "image/jpeg",
                new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x04, 0x01, 0x02,
            (byte) 0xFF, (byte) 0xDA, 0x00, 0x02, 0x11, (byte) 0xFF, (byte) 0xD9});
        PhotoResponse photo = photoService.upload(published.id(), jpeg, "ön görünüm");
        assertThat(photo.id()).isNotNull();
        assertThat(photoService.load(published.id(), photo.id()).bytes())
                .isEqualTo(jpeg.getBytes());
        photoService.delete(published.id(), photo.id());
        assertThatThrownBy(() -> photoService.load(published.id(), photo.id()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);

        reportService.close(published.id());
        assertThat(reportRepository.findById(published.id()).orElseThrow().getStatus())
                .isEqualTo(ReportStatus.CLOSED);

        // Kurum kapsamı: kendi kurumunun müdürü yönetebilir, başka kurumun müdürü yönetemez.
        Institution institutionA = saveInstitution("A");
        Institution institutionB = saveInstitution("B");
        User managerA = saveUser("managerA");
        addMembership(managerA, institutionA, InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER);
        User managerB = saveUser("managerB");
        addMembership(managerB, institutionB, InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER);

        authenticate(owner);
        ReportDetailResponse institutional = reportService.create(new ReportCreateRequest(
                "Buluntu çanta " + uniqueMarker,
                "Fakülte binası girişinde bulundu, içinde defter ve kalemler vardı.",
                electronics.getId(), null, ReportType.FOUND,
                Instant.now().minus(Duration.ofMinutes(30)), "Mühendislik Fakültesi", null, "Mavi", null, null,
                institutionA.getId()));

        authenticate(managerA);
        assertThat(reportService.listInstitutionReports(institutionA.getId(), PageRequest.of(0, 20))
                .getContent()).extracting(ReportSummaryResponse::id).contains(institutional.id());

        authenticate(managerB);
        assertThatThrownBy(() -> reportService.listInstitutionReports(institutionA.getId(), PageRequest.of(0, 20)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
        assertThatThrownBy(() -> reportService.getAdminDetail(institutional.id()))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.FORBIDDEN);
    }

    private void authenticate(User user) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                String.valueOf(user.getId()), null, List.of(new SimpleGrantedAuthority("ROLE_USER"))));
    }

    private User saveUser(String prefix) {
        User user = new User();
        user.setEmail(prefix + "-" + UUID.randomUUID() + "@example.com");
        user.setFullName("Test " + prefix);
        user.setPasswordHash("$2a$10$integrationtesthashvalue000000000000000000000000000");
        user.setGlobalRole(User.GlobalRole.USER);
        user.setStatus(User.UserStatus.ACTIVE);
        return userRepository.save(user);
    }

    private Institution saveInstitution(String suffix) {
        Institution institution = new Institution();
        institution.setName("Kurum " + suffix + " " + UUID.randomUUID());
        institution.setCode("k-" + suffix.toLowerCase() + "-" + UUID.randomUUID().toString().substring(0, 8));
        institution.setStatus(Institution.InstitutionStatus.ACTIVE);
        return institutionRepository.save(institution);
    }

    private void addMembership(User user, Institution institution, InstitutionMembership.InstitutionRole role) {
        InstitutionMembership membership = new InstitutionMembership();
        membership.setUser(user);
        membership.setInstitution(institution);
        membership.setRole(role);
        membershipRepository.save(membership);
    }
}
