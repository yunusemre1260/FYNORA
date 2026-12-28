package com.fynora.privacy.repository;

import com.fynora.privacy.entity.PrivacyRequest;
import com.fynora.privacy.entity.PrivacyRequest.RequestStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PrivacyRequestRepository extends JpaRepository<PrivacyRequest, Long> {

    List<PrivacyRequest> findByUserIdOrderByIdDesc(Long userId);

    List<PrivacyRequest> findByUserIdAndStatus(Long userId, RequestStatus status);

    long countByUserIdAndStatus(Long userId, RequestStatus status);

    /** Süresi en yakın olan başta. */
    @EntityGraph(attributePaths = "user")
    List<PrivacyRequest> findByStatusOrderByDueAtAsc(RequestStatus status);

    @EntityGraph(attributePaths = "user")
    List<PrivacyRequest> findTop100ByStatusNotOrderByAnsweredAtDesc(RequestStatus status);

    /** Aynı başvuruyu iki yöneticinin aynı anda yanıtlamasını engeller. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from PrivacyRequest r where r.id = :id")
    Optional<PrivacyRequest> findForUpdateById(@Param("id") Long id);
}
