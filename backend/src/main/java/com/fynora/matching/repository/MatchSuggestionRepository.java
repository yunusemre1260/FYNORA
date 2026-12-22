package com.fynora.matching.repository;

import com.fynora.matching.entity.MatchSuggestion;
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
 * Eşleşme önerisi varlıkları için veri erişim arayüzü.
 * Listeleme sorgularında her iki ilan ve ilişkileri EntityGraph ile tek seferde yüklenir (N+1 önlenir).
 */
public interface MatchSuggestionRepository
        extends JpaRepository<MatchSuggestion, Long>, JpaSpecificationExecutor<MatchSuggestion> {

    List<MatchSuggestion> findByLostReportId(Long lostReportId);

    List<MatchSuggestion> findByFoundReportId(Long foundReportId);

    /** Teslim tamamlandığında ilgili eşleşmeleri bulmak için rapor sahipleri dahil yükler. */
    @EntityGraph(attributePaths = {"lostReport", "lostReport.reporter", "foundReport"})
    List<MatchSuggestion> findWithReportersByFoundReportId(Long foundReportId);

    List<MatchSuggestion> findByStatus(MatchSuggestion.MatchStatus status);

    List<MatchSuggestion> findByLostReportIdAndStatus(Long lostReportId, MatchSuggestion.MatchStatus status);

    List<MatchSuggestion> findByFoundReportIdAndStatus(Long foundReportId, MatchSuggestion.MatchStatus status);

    Optional<MatchSuggestion> findByLostReportIdAndFoundReportId(Long lostReportId, Long foundReportId);

    @EntityGraph(attributePaths = {
            "lostReport", "lostReport.category", "lostReport.subCategory", "lostReport.institution",
            "foundReport", "foundReport.category", "foundReport.subCategory", "foundReport.institution"})
    List<MatchSuggestion> findByLostReportIdOrFoundReportIdOrderBySimilarityScoreDesc(
            Long lostReportId, Long foundReportId);

    @Override
    @EntityGraph(attributePaths = {
            "lostReport", "lostReport.category", "lostReport.subCategory", "lostReport.institution",
            "lostReport.reporter", "foundReport", "foundReport.category", "foundReport.subCategory",
            "foundReport.institution", "foundReport.reporter", "decidedBy"})
    Optional<MatchSuggestion> findById(Long id);

    /**
     * Yönetici kararı için öneriyi satır kilidiyle (PESSIMISTIC_WRITE) yükler;
     * aynı öneri üzerindeki eşzamanlı dismiss çağrıları sıraya girer ve otomatik
     * eşleştirme güncellemesi satır kilidi bırakılana kadar bekler.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from MatchSuggestion s where s.id = :id")
    Optional<MatchSuggestion> findForUpdateById(@Param("id") Long id);

    @Override
    @EntityGraph(attributePaths = {
            "lostReport", "lostReport.category", "lostReport.institution",
            "foundReport", "foundReport.category", "foundReport.institution"})
    Page<MatchSuggestion> findAll(Specification<MatchSuggestion> specification, Pageable pageable);
}
