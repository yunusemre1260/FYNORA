package com.fynora.report.service;

import com.fynora.common.exception.ApiException;
import com.fynora.institution.service.InstitutionAccessService;
import com.fynora.report.repository.ItemReportRepository;
import com.fynora.security.CurrentUserService;
import com.fynora.user.entity.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Duration;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Yalan ilanı zorlaştıran kurallar: doğrulanmış e-posta ve kişi başına günlük ilan sınırı. */
@Component
public class ListingRules {

    static final Duration WINDOW = Duration.ofHours(24);

    private final boolean verifiedEmailRequired;
    private final int dailyLimit;
    private final ItemReportRepository reportRepository;
    private final InstitutionAccessService accessService;
    private final CurrentUserService currentUserService;
    private final EntityManager entityManager;
    private final DirectHandoverRules directRules;

    /** @param dailyLimit 24 saatte verilebilecek ilan sayısı; 0 sınırsızdır. */
    public ListingRules(@Value("${fynora.listing.verified-email-required:false}") boolean verifiedEmailRequired,
                        @Value("${fynora.listing.daily-limit:0}") int dailyLimit,
                        ItemReportRepository reportRepository, InstitutionAccessService accessService,
                        CurrentUserService currentUserService, EntityManager entityManager,
                        DirectHandoverRules directRules) {
        this.verifiedEmailRequired = verifiedEmailRequired;
        this.dailyLimit = dailyLimit;
        this.reportRepository = reportRepository;
        this.accessService = accessService;
        this.currentUserService = currentUserService;
        this.entityManager = entityManager;
        this.directRules = directRules;
    }

    /**
     * Kullanıcının şu an ilan verip veremeyeceği; form doldurulmadan önce gösterilir.
     *
     * @param dailyLimit sınır yoksa {@code null}
     * @param nextAt     sınır dolduysa yeniden ilan verilebilecek an
     * @param directHandover kurumsuz buluntu ilanında teslim yolu seçilebilir mi
     */
    public record Allowance(boolean emailVerificationNeeded, Integer dailyLimit, Instant nextAt,
                            boolean directHandover) {
    }

    @Transactional(readOnly = true)
    public Allowance myAllowance() {
        return allowanceOf(currentUserService.requireCurrentUser());
    }

    public void assertVerified(User user) {
        if (needsVerification(user)) {
            throw ApiException.forbidden("Bunun için önce e-posta adresinizi doğrulayın. "
                    + "Doğrulama e-postasını panelinizden isteyebilirsiniz.");
        }
    }

    /** Aynı anda gönderilen ilanlar sınırı aşmasın diye kullanıcı satırı işlem sonuna kadar kilitlenir. */
    public void assertCanCreate(User user) {
        assertVerified(user);
        if (dailyLimit <= 0) {
            return;
        }
        entityManager.lock(user, LockModeType.PESSIMISTIC_WRITE);
        if (allowanceOf(user).nextAt() != null) {
            throw ApiException.conflict("Günde en fazla " + dailyLimit + " ilan verebilirsiniz. "
                    + "Lütfen daha sonra yeniden deneyin.");
        }
    }

    private boolean needsVerification(User user) {
        return verifiedEmailRequired && !user.isEmailVerified();
    }

    private Allowance allowanceOf(User user) {
        // Kurum görevlisi gün içinde teslim aldığı çok sayıda eşya için ilan açabilir.
        if (dailyLimit <= 0 || CurrentUserService.isSuperAdmin(user) || accessService.hasAnyManagerRole(user.getId())) {
            return new Allowance(needsVerification(user), null, null, directRules.isEnabled());
        }
        var recent = reportRepository.findCreationTimes(user.getId(), Instant.now().minus(WINDOW));
        Instant nextAt = recent.size() < dailyLimit ? null : recent.get(recent.size() - dailyLimit).plus(WINDOW);
        return new Allowance(needsVerification(user), dailyLimit, nextAt, directRules.isEnabled());
    }
}
