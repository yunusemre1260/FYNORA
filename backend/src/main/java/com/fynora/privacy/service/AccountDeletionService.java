package com.fynora.privacy.service;

import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.claim.repository.OwnershipClaimRepository;
import com.fynora.claim.service.ClaimService;
import com.fynora.common.exception.ApiException;
import com.fynora.handover.repository.HandoverRepository;
import com.fynora.institution.entity.InstitutionMembership;
import com.fynora.institution.repository.InstitutionMembershipRepository;
import com.fynora.institution.service.InstitutionAccessService;
import com.fynora.notification.repository.NotificationRepository;
import com.fynora.privacy.entity.DisposalRecord;
import com.fynora.privacy.entity.PrivacyRequest.RequestStatus;
import com.fynora.privacy.repository.DisposalRecordRepository;
import com.fynora.privacy.repository.PrivacyRequestRepository;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.report.repository.ReportFlagRepository;
import com.fynora.security.AuthRateLimiter;
import com.fynora.security.CurrentUserService;
import com.fynora.user.entity.User;
import com.fynora.user.repository.PasswordResetTokenRepository;
import com.fynora.user.repository.UserRepository;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kullanıcının kendi hesabını silmesi. Tek transaction'dır: bir adım başarısızsa hiçbir şey silinmez.
 *
 * <p>Tamamlanmış bir teslim varsa teslim alan kişinin adı {@code Handover.receivedByName} alanında kalır (Kanun
 * m. 5/2-e, bir hakkın korunması). Bu alan hiçbir API yanıtında dönmez ve teslim saklama süresi dolunca silinir.</p>
 */
@Service
public class AccountDeletionService {

    private final CurrentUserService currentUserService;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthRateLimiter rateLimiter;
    private final InstitutionAccessService institutionAccessService;
    private final InstitutionMembershipRepository membershipRepository;
    private final ItemReportRepository reportRepository;
    private final OwnershipClaimRepository claimRepository;
    private final ClaimService claimService;
    private final HandoverRepository handoverRepository;
    private final NotificationRepository notificationRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final PrivacyRequestRepository requestRepository;
    private final DisposalRecordRepository disposalRepository;
    private final PersonalDataEraser eraser;
    private final ReportFlagRepository flagRepository;

    public AccountDeletionService(CurrentUserService currentUserService, UserRepository userRepository,
                                  PasswordEncoder passwordEncoder, AuthRateLimiter rateLimiter,
                                  InstitutionAccessService institutionAccessService,
                                  InstitutionMembershipRepository membershipRepository,
                                  ItemReportRepository reportRepository, OwnershipClaimRepository claimRepository,
                                  ClaimService claimService, HandoverRepository handoverRepository,
                                  NotificationRepository notificationRepository,
                                  PasswordResetTokenRepository tokenRepository,
                                  PrivacyRequestRepository requestRepository,
                                  DisposalRecordRepository disposalRepository, PersonalDataEraser eraser,
                                  ReportFlagRepository flagRepository) {
        this.currentUserService = currentUserService;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.rateLimiter = rateLimiter;
        this.institutionAccessService = institutionAccessService;
        this.membershipRepository = membershipRepository;
        this.reportRepository = reportRepository;
        this.claimRepository = claimRepository;
        this.claimService = claimService;
        this.handoverRepository = handoverRepository;
        this.notificationRepository = notificationRepository;
        this.tokenRepository = tokenRepository;
        this.requestRepository = requestRepository;
        this.disposalRepository = disposalRepository;
        this.eraser = eraser;
        this.flagRepository = flagRepository;
    }

    @Transactional
    public void deleteOwnAccount(String password) {
        User user = currentUserService.requireCurrentUser();
        Long userId = user.getId();
        String source = "delete-" + userId;
        rateLimiter.checkLogin(user.getEmail(), source);
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw ApiException.badRequest("Şifre hatalı.");
        }
        rateLimiter.loginSucceeded(user.getEmail(), source);
        if (CurrentUserService.isSuperAdmin(user) || institutionAccessService.hasAnyManagerRole(userId)) {
            throw ApiException.conflict("Yönetici hesabı buradan silinemez; önce yöneticilik görevi devredilmelidir.");
        }

        // İlan satırları kilitlenir: bu sırada yeni bir sahiplik talebi araya giremez.
        List<ItemReport> reports = reportRepository.findByReporterId(userId).stream()
                .sorted(Comparator.comparing(ItemReport::getId))
                .map(report -> reportRepository.findForClaimUpdateById(report.getId()).orElseThrow())
                .toList();
        for (ItemReport report : reports) {
            if (claimRepository.existsByItemReportIdAndStatus(report.getId(), ClaimStatus.PENDING)
                    || claimRepository.existsByItemReportIdAndStatus(report.getId(), ClaimStatus.APPROVED)) {
                throw ApiException.conflict("\"" + report.getTitle() + "\" ilanınız için başka bir kişinin "
                        + "sonuçlanmamış sahiplik talebi var. Talep sonuçlanınca hesabınızı silebilirsiniz.");
            }
        }

        List<OwnershipClaim> claims = claimRepository.findByClaimantId(userId);
        for (OwnershipClaim claim : claims) {
            if (claim.getStatus() == ClaimStatus.PENDING || claim.getStatus() == ClaimStatus.APPROVED) {
                claimService.cancel(claim.getId());
            }
            handoverRepository.findByClaimId(claim.getId())
                    .ifPresent(handover -> handover.setReceivedByName(user.getFullName()));
            eraser.eraseClaim(claim);
        }
        reports.forEach(eraser::eraseReport);
        flagRepository.deleteAllInBatch(flagRepository.findByUserIdOrderByIdAsc(userId));

        notificationRepository.deleteAllInBatch(notificationRepository.findByRecipientId(userId));
        tokenRepository.deleteForUserAndExpired(userId, Instant.now());
        List<InstitutionMembership> memberships = membershipRepository.findByUserId(userId);
        membershipRepository.deleteAllInBatch(memberships);
        // Başvuru kaydı, yanıt verildiğinin kanıtı olarak saklama süresi dolana kadar kalır.
        requestRepository.findByUserIdAndStatus(userId, RequestStatus.OPEN).forEach(request ->
                request.close(RequestStatus.WITHDRAWN, "Başvuran hesabını sildi.", null, Instant.now()));

        user.anonymize(passwordEncoder.encode(UUID.randomUUID().toString()));
        userRepository.save(user);
        disposalRepository.save(new DisposalRecord("ACCOUNT", "USER_REQUEST",
                1 + reports.size() + claims.size(), userId));
    }
}
