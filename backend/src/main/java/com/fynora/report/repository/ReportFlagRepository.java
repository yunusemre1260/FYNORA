package com.fynora.report.repository;

import com.fynora.report.entity.ReportFlag;
import com.fynora.report.entity.ReportFlag.FlagStatus;
import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface ReportFlagRepository extends JpaRepository<ReportFlag, Long> {

    @EntityGraph(attributePaths = "user")
    List<ReportFlag> findByItemReportIdOrderByIdAsc(Long itemReportId);

    @EntityGraph(attributePaths = "itemReport")
    List<ReportFlag> findByUserIdOrderByIdAsc(Long userId);

    boolean existsByItemReportIdAndStatus(Long itemReportId, FlagStatus status);

    long countByUserIdAndCreatedAtAfter(Long userId, Instant since);

    long countByUserIdAndStatus(Long userId, FlagStatus status);

    /** Yeterli sayıda kişinin bildirdiği, hâlâ yayındaki ilanlar; en çok bildirilen önce. */
    @Query("""
            select f.itemReport.id as reportId, count(f) as flagCount from ReportFlag f
            where f.status = OPEN and f.counted = true and f.itemReport.status = PUBLISHED
            group by f.itemReport.id having count(f) >= :threshold
            order by count(f) desc, f.itemReport.id
            """)
    List<FlaggedRow> findFlaggedPublished(long threshold);

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("""
            update ReportFlag f set f.status = :result, f.decidedAt = :now
            where f.itemReport.id = :reportId and f.status = OPEN""")
    int decideOpen(Long reportId, FlagStatus result, Instant now);

    @Modifying(flushAutomatically = true, clearAutomatically = false)
    @Query("update ReportFlag f set f.stale = true where f.itemReport.id = :reportId and f.status <> OPEN")
    int markDecidedStale(Long reportId);

    interface FlaggedRow {
        Long getReportId();

        long getFlagCount();
    }
}
