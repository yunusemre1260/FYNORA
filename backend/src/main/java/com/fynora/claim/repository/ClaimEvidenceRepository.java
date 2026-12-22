package com.fynora.claim.repository;

import com.fynora.claim.entity.ClaimEvidence;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Talep kanıtı varlıkları için veri erişim arayüzü.
 */
public interface ClaimEvidenceRepository extends JpaRepository<ClaimEvidence, Long> {

    List<ClaimEvidence> findByClaimId(Long claimId);

    List<ClaimEvidence> findByClaimIdOrderByIdAsc(Long claimId);

    long countByClaimId(Long claimId);

    Optional<ClaimEvidence> findByIdAndClaimId(Long id, Long claimId);

    @Override
    @EntityGraph(attributePaths = {"claim"})
    Optional<ClaimEvidence> findById(Long id);
}
