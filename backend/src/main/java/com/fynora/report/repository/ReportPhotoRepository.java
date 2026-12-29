package com.fynora.report.repository;

import com.fynora.report.entity.ReportPhoto;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/**
 * Bildirim fotoğrafı varlıkları için veri erişim arayüzü.
 */
public interface ReportPhotoRepository extends JpaRepository<ReportPhoto, Long> {

    List<ReportPhoto> findByItemReportId(Long itemReportId);

    List<ReportPhoto> findByItemReportIdOrderByDisplayOrderAsc(Long itemReportId);

    Optional<ReportPhoto> findByIdAndItemReportId(Long id, Long itemReportId);

    long countByItemReportId(Long itemReportId);

    Optional<ReportPhoto> findTopByItemReportIdOrderByDisplayOrderDesc(Long itemReportId);

    /** Verilen ilanların önizlemeleri; her ilanın ilk fotoğrafı önce gelir. */
    @Query("""
            select p.itemReport.id as reportId, p.preview as preview from ReportPhoto p
            where p.itemReport.id in :reportIds and p.preview is not null
            order by p.itemReport.id, p.displayOrder
            """)
    List<PreviewRow> findPreviews(Collection<Long> reportIds);

    interface PreviewRow {
        Long getReportId();

        String getPreview();
    }
}
