package com.fynora.claim.repository;

import com.fynora.claim.entity.DirectHandover;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DirectHandoverRepository extends JpaRepository<DirectHandover, Long> {

    Optional<DirectHandover> findByClaimId(Long claimId);

    List<DirectHandover> findByClaimItemReportReporterIdOrderByIdAsc(Long reporterId);
}
