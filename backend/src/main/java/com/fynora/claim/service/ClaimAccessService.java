package com.fynora.claim.service;

import com.fynora.claim.entity.OwnershipClaim;
import com.fynora.common.exception.ApiException;
import com.fynora.institution.service.InstitutionAccessService;
import com.fynora.security.CurrentUserService;
import com.fynora.user.entity.User;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kurum bazlı talep yetkilendirme kuralları:
 * <ul>
 *   <li>{@code SUPER_ADMIN}: tüm talepleri yönetir.</li>
 *   <li>{@code INSTITUTION_MANAGER}: yalnızca kendi kurumuna bağlı talepleri yönetir.</li>
 *   <li>Kurumu boş (genel ilanlara ait) talepler yalnızca {@code SUPER_ADMIN} tarafından yönetilir.</li>
 * </ul>
 */
@Service
public class ClaimAccessService {

    private final InstitutionAccessService accessService;

    public ClaimAccessService(InstitutionAccessService accessService) {
        this.accessService = accessService;
    }

    @Transactional(readOnly = true)
    public boolean canManageClaim(User user, OwnershipClaim claim) {
        if (CurrentUserService.isSuperAdmin(user)) {
            return true;
        }
        if (claim.getInstitution() == null) {
            return false;
        }
        return accessService.isInstitutionManager(user.getId(), claim.getInstitution().getId());
    }

    @Transactional(readOnly = true)
    public void assertCanManageClaim(User user, OwnershipClaim claim) {
        if (!canManageClaim(user, claim)) {
            throw ApiException.forbidden("Bu talep üzerinde yönetim yetkiniz yok.");
        }
    }

    /** Çıkar çatışması kuralı: yönetici kendi sahiplik talebini onaylayamaz veya teslim edemez. */
    public static void assertNotOwnClaim(User user, OwnershipClaim claim) {
        if (claim.getClaimant() != null && claim.getClaimant().getId().equals(user.getId())) {
            throw ApiException.forbidden("Kendi talebiniz için karar veremezsiniz; "
                    + "işlemi başka bir yetkili yapmalıdır.");
        }
    }

    /**
     * Yönetim listesi kapsamı: SUPER_ADMIN için isteğe bağlı kurum filtresi (null = tümü),
     * INSTITUTION_MANAGER için daima yönettiği kurumlar; kapsam dışı kurum parametresi 403.
     */
    @Transactional(readOnly = true)
    public List<Long> resolveScope(User user, Long institutionId) {
        if (CurrentUserService.isSuperAdmin(user)) {
            return institutionId != null ? List.of(institutionId) : null;
        }
        List<Long> managed = accessService.managedInstitutionIds(user.getId());
        if (managed.isEmpty()) {
            throw ApiException.forbidden("Talep yönetimi için kurum yöneticisi yetkiniz yok.");
        }
        if (institutionId != null && !managed.contains(institutionId)) {
            throw ApiException.forbidden("Bu kurum kapsamı dışındadır.");
        }
        return institutionId != null ? List.of(institutionId) : managed;
    }
}
