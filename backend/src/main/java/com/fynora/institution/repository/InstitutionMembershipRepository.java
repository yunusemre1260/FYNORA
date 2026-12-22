package com.fynora.institution.repository;

import com.fynora.institution.entity.Institution;
import com.fynora.institution.entity.InstitutionMembership;
import com.fynora.user.entity.User;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Kurum üyeliği varlıkları için veri erişim arayüzü.
 */
public interface InstitutionMembershipRepository extends JpaRepository<InstitutionMembership, Long> {

    List<InstitutionMembership> findByUserId(Long userId);

    List<InstitutionMembership> findByInstitutionId(Long institutionId);

    Optional<InstitutionMembership> findByUserIdAndInstitutionId(Long userId, Long institutionId);

    List<InstitutionMembership> findByUserIdAndRole(Long userId, InstitutionMembership.InstitutionRole role);

    List<InstitutionMembership> findByInstitutionIdAndRole(Long institutionId, InstitutionMembership.InstitutionRole role);

    /**
     * Bildirim hedeflemesi için aktif kurum yöneticilerini tek sorguda (N+1 yok) döner:
     * yalnızca ACTIVE kurum ve ACTIVE kullanıcı; belirtilen kurumun belirtilen rolündeki üyeler.
     */
    @Query("""
            select u from InstitutionMembership m
            join m.user u
            join m.institution i
            where i.id = :institutionId
              and i.status = :institutionStatus
              and m.role = :role
              and u.status = :userStatus
            """)
    List<User> findActiveManagersByInstitutionId(
            @Param("institutionId") Long institutionId,
            @Param("role") InstitutionMembership.InstitutionRole role,
            @Param("institutionStatus") Institution.InstitutionStatus institutionStatus,
            @Param("userStatus") User.UserStatus userStatus);

    boolean existsByUserIdAndRole(Long userId, InstitutionMembership.InstitutionRole role);
}
