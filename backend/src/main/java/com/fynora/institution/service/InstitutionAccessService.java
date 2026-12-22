package com.fynora.institution.service;

import com.fynora.common.exception.ApiException;
import com.fynora.institution.entity.InstitutionMembership;
import com.fynora.institution.repository.InstitutionMembershipRepository;
import com.fynora.report.entity.ItemReport;
import com.fynora.security.CurrentUserService;
import com.fynora.user.entity.User;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kurum bazlı yetkilendirme kuralları (çok kurumlu mimarinin merkezi kontrolü).
 *
 * <ul>
 *   <li>{@code SUPER_ADMIN}: tüm kurumları ve tüm ilanları yönetebilir.</li>
 *   <li>{@code INSTITUTION_MANAGER}: yalnızca üyesi olduğu kurumun ilanlarını/işlemlerini yönetir.</li>
 *   <li>Diğer roller: yönetim işlemi yapamaz.</li>
 * </ul>
 * Bu kontroller her istekte veritabanı üyeliği üzerinden sunucu tarafında doğrulanır;
 * istemcinin gönderdiği kurum/kullanıcı kimliği asla tek başına yetki kaynağı değildir.
 */
@Service
public class InstitutionAccessService {

    private final InstitutionMembershipRepository membershipRepository;

    public InstitutionAccessService(InstitutionMembershipRepository membershipRepository) {
        this.membershipRepository = membershipRepository;
    }

    @Transactional(readOnly = true)
    public boolean isInstitutionManager(Long userId, Long institutionId) {
        if (userId == null || institutionId == null) {
            return false;
        }
        return membershipRepository.findByUserIdAndInstitutionId(userId, institutionId)
                .map(membership -> membership.getRole() == InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER)
                .orElse(false);
    }

    @Transactional(readOnly = true)
    public boolean canManageInstitution(User user, Long institutionId) {
        return CurrentUserService.isSuperAdmin(user) || isInstitutionManager(user.getId(), institutionId);
    }

    @Transactional(readOnly = true)
    public void assertCanManageInstitution(User user, Long institutionId) {
        if (!canManageInstitution(user, institutionId)) {
            throw ApiException.forbidden("Bu kurum üzerinde yönetim yetkiniz yok.");
        }
    }

    /** Kullanıcı bu ilanı yönetebilir mi? SUPER_ADMIN her ilanı, müdür yalnızca kendi kurumunun ilanını. */
    @Transactional(readOnly = true)
    public boolean canManageReport(User user, ItemReport report) {
        if (CurrentUserService.isSuperAdmin(user)) {
            return true;
        }
        if (report.getInstitution() == null) {
            return false;
        }
        return isInstitutionManager(user.getId(), report.getInstitution().getId());
    }

    @Transactional(readOnly = true)
    public void assertCanManageReport(User user, ItemReport report) {
        if (!canManageReport(user, report)) {
            throw ApiException.forbidden("Bu ilan üzerinde yönetim yetkiniz yok.");
        }
    }

    /** Kullanıcının yöneticisi olduğu kurumların kimlikleri. */
    @Transactional(readOnly = true)
    public List<Long> managedInstitutionIds(Long userId) {
        return membershipRepository.findByUserIdAndRole(userId, InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER)
                .stream()
                .map(membership -> membership.getInstitution().getId())
                .distinct()
                .toList();
    }

    /** Kullanıcının herhangi bir kurumda yönetici rolü var mı? */
    @Transactional(readOnly = true)
    public boolean hasAnyManagerRole(Long userId) {
        return membershipRepository.existsByUserIdAndRole(
                userId, InstitutionMembership.InstitutionRole.INSTITUTION_MANAGER);
    }
}
