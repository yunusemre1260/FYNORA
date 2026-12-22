package com.fynora.handover.repository;

import com.fynora.handover.entity.Handover;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Teslimat varlıkları için veri erişim arayüzü.
 */
public interface HandoverRepository extends JpaRepository<Handover, Long> {

    @EntityGraph(attributePaths = {"claim", "performedBy", "receivedBy"})
    Optional<Handover> findByClaimId(Long claimId);

    boolean existsByClaimId(Long claimId);
}
