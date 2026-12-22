package com.fynora.notification;

import static org.assertj.core.api.Assertions.assertThat;

import com.fynora.category.entity.Category;
import com.fynora.category.repository.CategoryRepository;
import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.claim.repository.OwnershipClaimRepository;
import com.fynora.institution.entity.Institution;
import com.fynora.institution.entity.Institution.InstitutionStatus;
import com.fynora.institution.entity.InstitutionMembership;
import com.fynora.institution.entity.InstitutionMembership.InstitutionRole;
import com.fynora.institution.repository.InstitutionMembershipRepository;
import com.fynora.institution.repository.InstitutionRepository;
import com.fynora.notification.entity.Notification;
import com.fynora.notification.entity.Notification.NotificationType;
import com.fynora.notification.repository.NotificationRepository;
import com.fynora.notification.service.NotificationService;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.user.entity.User;
import com.fynora.user.entity.User.UserStatus;
import com.fynora.user.repository.UserRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

/**
 * B2 gerçek PostgreSQL testleri: bildirim hedeflemesi yalnızca ACTIVE kullanıcı ve (kurumsal bildirimlerde)
 * ACTIVE kurum yöneticilerini kapsar; SUSPENDED kullanıcılar, INACTIVE kurum yöneticileri, STAFF/MEMBER
 * ve başka kurum yöneticileri hedeflenmez.
 */
@SpringBootTest
@Transactional
@TestPropertySource(properties = {
        "fynora.security.jwt.secret=test-jwt-secret-key-for-fynora-tests-0123456789",
        "fynora.storage.base-path=target/test-storage"
})
class NotificationRecipientIntegrationTest {

    @Autowired
    private NotificationService notificationService;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private OwnershipClaimRepository claimRepository;
    @Autowired
    private ItemReportRepository reportRepository;
    @Autowired
    private CategoryRepository categoryRepository;
    @Autowired
    private InstitutionRepository institutionRepository;
    @Autowired
    private InstitutionMembershipRepository membershipRepository;
    @Autowired
    private UserRepository userRepository;

    @Test
    void claimCreated_targetsOnlyActiveManagersOfActiveInstitution() {
        Institution activeInstitution = saveInstitution(InstitutionStatus.ACTIVE);
        Institution otherInstitution = saveInstitution(InstitutionStatus.ACTIVE);
        User activeManager = saveUser(UserStatus.ACTIVE);
        User suspendedManager = saveUser(UserStatus.SUSPENDED);
        User activeStaff = saveUser(UserStatus.ACTIVE);
        User activeMember = saveUser(UserStatus.ACTIVE);
        User otherInstitutionManager = saveUser(UserStatus.ACTIVE);
        addMembership(activeManager, activeInstitution, InstitutionRole.INSTITUTION_MANAGER);
        addMembership(suspendedManager, activeInstitution, InstitutionRole.INSTITUTION_MANAGER);
        addMembership(activeStaff, activeInstitution, InstitutionRole.STAFF);
        addMembership(activeMember, activeInstitution, InstitutionRole.MEMBER);
        addMembership(otherInstitutionManager, otherInstitution, InstitutionRole.INSTITUTION_MANAGER);
        User claimant = saveUser(UserStatus.ACTIVE);
        OwnershipClaim claim = saveClaim(claimant, activeInstitution);

        notificationService.notifyClaimCreated(claim);

        assertThat(typesFor(activeManager.getId())).containsExactly(NotificationType.CLAIM_CREATED);
        assertThat(typesFor(suspendedManager.getId())).isEmpty();
        assertThat(typesFor(activeStaff.getId())).isEmpty();
        assertThat(typesFor(activeMember.getId())).isEmpty();
        assertThat(typesFor(otherInstitutionManager.getId())).isEmpty();
    }

    @Test
    void claimCreated_forInactiveInstitution_targetsNoManager() {
        Institution inactiveInstitution = saveInstitution(InstitutionStatus.INACTIVE);
        User activeManager = saveUser(UserStatus.ACTIVE);
        addMembership(activeManager, inactiveInstitution, InstitutionRole.INSTITUTION_MANAGER);
        User claimant = saveUser(UserStatus.ACTIVE);
        OwnershipClaim claim = saveClaim(claimant, inactiveInstitution);

        notificationService.notifyClaimCreated(claim);

        assertThat(typesFor(activeManager.getId())).isEmpty();
    }

    @Test
    void claimCreated_forGeneralClaim_targetsOnlyActiveSuperAdmins() {
        User activeSuperAdmin = saveUser(UserStatus.ACTIVE, User.GlobalRole.SUPER_ADMIN);
        User suspendedSuperAdmin = saveUser(UserStatus.SUSPENDED, User.GlobalRole.SUPER_ADMIN);
        Institution institution = saveInstitution(InstitutionStatus.ACTIVE);
        User activeManager = saveUser(UserStatus.ACTIVE);
        addMembership(activeManager, institution, InstitutionRole.INSTITUTION_MANAGER);
        User claimant = saveUser(UserStatus.ACTIVE);
        OwnershipClaim generalClaim = saveClaim(claimant, null);

        notificationService.notifyClaimCreated(generalClaim);

        assertThat(typesFor(activeSuperAdmin.getId())).containsExactly(NotificationType.CLAIM_CREATED);
        assertThat(typesFor(suspendedSuperAdmin.getId())).isEmpty();
        assertThat(typesFor(activeManager.getId())).isEmpty();
    }

    // --- Yardımcılar ---

    private List<NotificationType> typesFor(Long userId) {
        return notificationRepository.findByRecipientId(userId).stream().map(Notification::getType).toList();
    }

    private OwnershipClaim saveClaim(User claimant, Institution institution) {
        Category category = categoryRepository.findByNameIgnoreCase("Elektronik").orElseThrow();
        ItemReport report = new ItemReport();
        report.setReporter(saveUser(UserStatus.ACTIVE));
        report.setCategory(category);
        report.setInstitution(institution);
        report.setType(ReportType.FOUND);
        report.setStatus(ReportStatus.PUBLISHED);
        report.setTitle("Hedefleme test ilanı");
        report.setDescription("Kütüphanede bulundu, siyah kılıflı.");
        report.setLocation("Merkez Kütüphane");
        report.setIncidentAt(Instant.parse("2026-12-01T10:00:00Z"));
        report = reportRepository.saveAndFlush(report);

        OwnershipClaim claim = new OwnershipClaim();
        claim.setClaimant(claimant);
        claim.setItemReport(report);
        claim.setInstitution(institution);
        claim.setJustification("açıklama");
        claim.setVerificationDetails("doğrulama");
        claim.setStatus(ClaimStatus.PENDING);
        return claimRepository.saveAndFlush(claim);
    }

    private User saveUser(UserStatus status) {
        return saveUser(status, User.GlobalRole.USER);
    }

    private User saveUser(UserStatus status, User.GlobalRole role) {
        User user = new User();
        user.setEmail("recipient-" + UUID.randomUUID() + "@example.com");
        user.setFullName("Alıcı " + status + " " + role);
        user.setPasswordHash("$2a$10$integrationtesthashvalue000000000000000000000000000");
        user.setGlobalRole(role);
        user.setStatus(status);
        return userRepository.save(user);
    }

    private Institution saveInstitution(InstitutionStatus status) {
        Institution institution = new Institution();
        institution.setName("Alıcı Kurum " + UUID.randomUUID());
        institution.setCode("rc-" + UUID.randomUUID().toString().substring(0, 8));
        institution.setStatus(status);
        return institutionRepository.save(institution);
    }

    private void addMembership(User user, Institution institution, InstitutionRole role) {
        InstitutionMembership membership = new InstitutionMembership();
        membership.setUser(user);
        membership.setInstitution(institution);
        membership.setRole(role);
        membershipRepository.save(membership);
    }
}
