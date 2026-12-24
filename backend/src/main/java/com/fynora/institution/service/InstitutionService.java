package com.fynora.institution.service;

import com.fynora.common.exception.ApiException;
import com.fynora.institution.dto.AdminInstitutionResponse;
import com.fynora.institution.dto.InstitutionManagerResponse;
import com.fynora.institution.dto.InstitutionOptionResponse;
import com.fynora.institution.dto.InstitutionRequest;
import com.fynora.institution.entity.Institution;
import com.fynora.institution.entity.Institution.InstitutionStatus;
import com.fynora.institution.entity.InstitutionMembership;
import com.fynora.institution.entity.InstitutionMembership.InstitutionRole;
import com.fynora.institution.repository.InstitutionMembershipRepository;
import com.fynora.institution.repository.InstitutionRepository;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import java.util.List;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kurum ve kurum yöneticisi yönetimi.
 *
 * <ul>
 *   <li>Yazma işlemleri yalnızca SUPER_ADMIN'e açıktır ({@code SecurityConfig}: {@code /api/admin/institutions/**}).</li>
 *   <li>Kurumlar silinmez, pasifleştirilir; pasif kuruma yeni ilan açılamaz.</li>
 *   <li>Yöneticilik kaldırıldığında üyelik silinmez, {@code MEMBER} rolüne düşürülür.</li>
 * </ul>
 */
@Service
public class InstitutionService {

    private final InstitutionRepository institutionRepository;
    private final InstitutionMembershipRepository membershipRepository;
    private final UserRepository userRepository;

    public InstitutionService(InstitutionRepository institutionRepository,
                              InstitutionMembershipRepository membershipRepository,
                              UserRepository userRepository) {
        this.institutionRepository = institutionRepository;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
    }

    /** İlan formu için aktif kurumlar. */
    @Transactional(readOnly = true)
    public List<InstitutionOptionResponse> listActive() {
        return institutionRepository.findByStatusOrderByNameAsc(InstitutionStatus.ACTIVE).stream()
                .map(InstitutionOptionResponse::of)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AdminInstitutionResponse> listAllForAdmin() {
        return institutionRepository.findAllByOrderByNameAsc().stream().map(this::toAdminResponse).toList();
    }

    @Transactional
    public AdminInstitutionResponse create(InstitutionRequest request) {
        String code = normalizeCode(request.code());
        if (institutionRepository.existsByCode(code)) {
            throw duplicateCode();
        }
        Institution institution = new Institution();
        institution.setStatus(InstitutionStatus.ACTIVE);
        apply(institution, request, code);
        return toAdminResponse(save(institution));
    }

    @Transactional
    public AdminInstitutionResponse update(Long id, InstitutionRequest request) {
        Institution institution = findInstitution(id);
        String code = normalizeCode(request.code());
        if (!code.equals(institution.getCode()) && institutionRepository.existsByCode(code)) {
            throw duplicateCode();
        }
        apply(institution, request, code);
        return toAdminResponse(save(institution));
    }

    @Transactional
    public AdminInstitutionResponse changeStatus(Long id, boolean active) {
        Institution institution = findInstitution(id);
        institution.setStatus(active ? InstitutionStatus.ACTIVE : InstitutionStatus.INACTIVE);
        return toAdminResponse(institution);
    }

    @Transactional
    public AdminInstitutionResponse assignManager(Long institutionId, String email) {
        Institution institution = findInstitution(institutionId);
        User user = userRepository.findByEmail(email.trim().toLowerCase(Locale.ROOT))
                .orElseThrow(() -> ApiException.notFound(
                        "Bu e-postayla kayıtlı kullanıcı yok. Kişi önce FYNORA'ya kayıt olmalı."));
        if (user.getStatus() != User.UserStatus.ACTIVE) {
            throw ApiException.conflict("Askıya alınmış bir hesap yönetici yapılamaz.");
        }
        if (user.getGlobalRole() == User.GlobalRole.SUPER_ADMIN) {
            throw ApiException.conflict("Süper yönetici zaten tüm kurumları yönetebilir.");
        }
        InstitutionMembership membership = membershipRepository
                .findByUserIdAndInstitutionId(user.getId(), institutionId)
                .orElseGet(() -> {
                    InstitutionMembership created = new InstitutionMembership();
                    created.setUser(user);
                    created.setInstitution(institution);
                    return created;
                });
        if (membership.getRole() == InstitutionRole.INSTITUTION_MANAGER) {
            throw ApiException.conflict("Bu kullanıcı zaten kurum yöneticisi.");
        }
        membership.setRole(InstitutionRole.INSTITUTION_MANAGER);
        membershipRepository.saveAndFlush(membership);
        return toAdminResponse(institution);
    }

    @Transactional
    public AdminInstitutionResponse removeManager(Long institutionId, Long userId) {
        Institution institution = findInstitution(institutionId);
        InstitutionMembership membership = membershipRepository.findByUserIdAndInstitutionId(userId, institutionId)
                .filter(existing -> existing.getRole() == InstitutionRole.INSTITUTION_MANAGER)
                .orElseThrow(() -> ApiException.notFound("Bu kullanıcı kurumun yöneticisi değil."));
        membership.setRole(InstitutionRole.MEMBER);
        membershipRepository.saveAndFlush(membership);
        return toAdminResponse(institution);
    }

    private Institution findInstitution(Long id) {
        return institutionRepository.findById(id).orElseThrow(() -> ApiException.notFound("Kurum bulunamadı."));
    }

    private Institution save(Institution institution) {
        try {
            return institutionRepository.saveAndFlush(institution);
        } catch (DataIntegrityViolationException e) {
            // Aynı anda aynı kodla iki kayıt denemesine karşı veritabanı kısıtı yedek garantidir.
            throw duplicateCode();
        }
    }

    private AdminInstitutionResponse toAdminResponse(Institution institution) {
        List<InstitutionManagerResponse> managers = membershipRepository
                .findByInstitutionIdAndRole(institution.getId(), InstitutionRole.INSTITUTION_MANAGER).stream()
                .map(membership -> InstitutionManagerResponse.of(membership.getUser()))
                .toList();
        return AdminInstitutionResponse.of(institution, managers);
    }

    private static void apply(Institution institution, InstitutionRequest request, String code) {
        institution.setName(request.name().trim());
        institution.setCode(code);
        String contactEmail = request.contactEmail();
        institution.setContactEmail(contactEmail == null || contactEmail.isBlank() ? null : contactEmail.trim());
        String address = request.address();
        institution.setAddress(address == null || address.isBlank() ? null : address.trim());
    }

    private static String normalizeCode(String code) {
        return code.trim().toLowerCase(Locale.ROOT);
    }

    private static ApiException duplicateCode() {
        return ApiException.duplicate("Bu kurum kodu zaten kullanılıyor.");
    }
}
