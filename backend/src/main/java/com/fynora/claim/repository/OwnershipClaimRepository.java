package com.fynora.claim.repository;

import com.fynora.claim.entity.OwnershipClaim;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Sahiplik talebi varlıkları için veri erişim arayüzü.
 * Liste/detay sorgularında ilişkiler EntityGraph ile tek seferde yüklenir (N+1 önlenir).
 */
public interface OwnershipClaimRepository
        extends JpaRepository<OwnershipClaim, Long>, JpaSpecificationExecutor<OwnershipClaim> {

    List<OwnershipClaim> findByClaimantId(Long claimantId);

    List<OwnershipClaim> findByItemReportId(Long itemReportId);

    List<OwnershipClaim> findByStatus(OwnershipClaim.ClaimStatus status);

    Optional<OwnershipClaim> findByClaimantIdAndItemReportId(Long claimantId, Long itemReportId);

    List<OwnershipClaim> findByItemReportIdAndStatus(Long itemReportId, OwnershipClaim.ClaimStatus status);

    boolean existsByItemReportIdAndStatus(Long itemReportId, OwnershipClaim.ClaimStatus status);

    /**
     * Talep üzerindeki durum geçişlerini (onay, ret, iptal, teslim) serileştiren satır kilidi.
     * Aynı talebe yönelik eşzamanlı işlemler sıraya girer.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from OwnershipClaim c where c.id = :id")
    Optional<OwnershipClaim> findForUpdateById(@Param("id") Long id);

    /**
     * Talebin ilan kimliğini entity'yi persistence context'e yüklemeden (scalar projection) döner.
     * Kilit sırası "önce ilan, sonra talep" korunurken kilit öncesi eski entity yüklenmesini önler;
     * böylece kilitli {@link #findForUpdateById} okuması güncel DB durumunu taze yükler.
     */
    @Query("select c.itemReport.id from OwnershipClaim c where c.id = :claimId")
    Optional<Long> findReportIdForClaim(@Param("claimId") Long claimId);

    @Override
    @EntityGraph(attributePaths = {
            "claimant", "itemReport", "itemReport.category", "itemReport.institution", "itemReport.reporter",
            "institution", "matchSuggestion", "decidedBy"})
    Optional<OwnershipClaim> findById(Long id);

    @EntityGraph(attributePaths = {
            "claimant", "itemReport", "itemReport.category", "itemReport.institution", "institution"})
    Page<OwnershipClaim> findByClaimantId(Long claimantId, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {
            "claimant", "itemReport", "itemReport.category", "itemReport.institution", "institution",
            "decidedBy"})
    Page<OwnershipClaim> findAll(Specification<OwnershipClaim> specification, Pageable pageable);
}
