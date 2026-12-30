package com.fynora.report.service;

import com.fynora.claim.entity.OwnershipClaim.ClaimStatus;
import com.fynora.common.exception.ApiException;
import com.fynora.institution.service.InstitutionAccessService;
import com.fynora.report.dto.AdminStatsResponse;
import com.fynora.report.dto.AdminStatsResponse.CategoryCount;
import com.fynora.report.dto.AdminStatsResponse.WaitingItem;
import com.fynora.report.entity.ItemReport.ReportStatus;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.security.CurrentUserService;
import com.fynora.user.entity.User;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Yönetim paneli istatistikleri. SUPER_ADMIN tüm kayıtları, kurum yöneticisi yalnızca kendi
 * kurumlarının kayıtlarını görür.
 */
@Service
public class AdminStatsService {

    static final int LIST_SIZE = 5;
    private static final String SCOPE = " and (:allInstitutions = true or x.institution.id in :institutionIds)";

    /** Tarafların kendi yürüttüğü teslimler yöneticinin iş listesine girmez. */
    private static final String MANAGED_ONLY = " and x.itemReport.handoverMode is null";

    private final EntityManager entityManager;
    private final CurrentUserService currentUserService;
    private final InstitutionAccessService accessService;

    public AdminStatsService(EntityManager entityManager, CurrentUserService currentUserService,
                             InstitutionAccessService accessService) {
        this.entityManager = entityManager;
        this.currentUserService = currentUserService;
        this.accessService = accessService;
    }

    @Transactional(readOnly = true)
    public AdminStatsResponse stats() {
        User user = currentUserService.requireCurrentUser();
        boolean all = CurrentUserService.isSuperAdmin(user);
        List<Long> ids = all ? List.of(-1L) : accessService.managedInstitutionIds(user.getId());
        if (ids.isEmpty()) {
            throw ApiException.forbidden("İstatistikler için kurum yöneticisi yetkiniz yok.");
        }
        long publishedFound = countReports(ReportType.FOUND, all, ids);
        long returned = countClaims(ClaimStatus.COMPLETED, all, ids, "");
        long handled = publishedFound + returned;
        return new AdminStatsResponse(
                countReports(ReportType.LOST, all, ids),
                publishedFound,
                entityManager.createQuery(
                                "select count(x) from ItemReport x where x.status = :status" + SCOPE, Long.class)
                        .setParameter("status", ReportStatus.PENDING_REVIEW)
                        .setParameter("allInstitutions", all)
                        .setParameter("institutionIds", ids)
                        .getSingleResult(),
                countClaims(ClaimStatus.PENDING, all, ids, MANAGED_ONLY),
                countClaims(ClaimStatus.APPROVED, all, ids, MANAGED_ONLY),
                returned,
                handled == 0 ? null : (int) Math.round(100.0 * returned / handled),
                topLostCategories(all, ids),
                longestWaiting(all, ids),
                entityManager.createQuery("select count(x) from ItemReport x where x.status = :status"
                                + " and (select count(f) from ReportFlag f where f.itemReport = x and f.status = OPEN"
                                + " and f.counted = true) >= :threshold" + SCOPE, Long.class)
                        .setParameter("status", ReportStatus.PUBLISHED)
                        .setParameter("threshold", (long) ReportFlagService.THRESHOLD)
                        .setParameter("allInstitutions", all)
                        .setParameter("institutionIds", ids)
                        .getSingleResult());
    }

    private long countReports(ReportType type, boolean all, List<Long> ids) {
        return entityManager.createQuery(
                        "select count(x) from ItemReport x where x.status = :status and x.type = :type" + SCOPE,
                        Long.class)
                .setParameter("status", ReportStatus.PUBLISHED)
                .setParameter("type", type)
                .setParameter("allInstitutions", all)
                .setParameter("institutionIds", ids)
                .getSingleResult();
    }

    private long countClaims(ClaimStatus status, boolean all, List<Long> ids, String filter) {
        return entityManager.createQuery(
                        "select count(x) from OwnershipClaim x where x.status = :status" + filter + SCOPE, Long.class)
                .setParameter("status", status)
                .setParameter("allInstitutions", all)
                .setParameter("institutionIds", ids)
                .getSingleResult();
    }

    private List<CategoryCount> topLostCategories(boolean all, List<Long> ids) {
        return entityManager.createQuery(
                        "select c.name, count(x) from ItemReport x join x.category c where x.type = :type"
                                + SCOPE + " group by c.name order by count(x) desc, c.name", Object[].class)
                .setParameter("type", ReportType.LOST)
                .setParameter("allInstitutions", all)
                .setParameter("institutionIds", ids)
                .setMaxResults(LIST_SIZE)
                .getResultList().stream()
                .map(row -> new CategoryCount((String) row[0], (Long) row[1]))
                .toList();
    }

    private List<WaitingItem> longestWaiting(boolean all, List<Long> ids) {
        return entityManager.createQuery(
                        "select x.id, x.title, x.location, x.publishedAt from ItemReport x"
                                + " where x.status = :status and x.type = :type and x.publishedAt is not null"
                                + SCOPE + " order by x.publishedAt, x.id", Object[].class)
                .setParameter("status", ReportStatus.PUBLISHED)
                .setParameter("type", ReportType.FOUND)
                .setParameter("allInstitutions", all)
                .setParameter("institutionIds", ids)
                .setMaxResults(LIST_SIZE)
                .getResultList().stream()
                .map(row -> new WaitingItem((Long) row[0], (String) row[1], (String) row[2], (Instant) row[3]))
                .toList();
    }
}
