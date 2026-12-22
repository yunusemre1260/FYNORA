package com.fynora.report.repository;

import com.fynora.report.entity.ReportPhoto;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Bildirim fotoğrafı varlıkları için veri erişim arayüzü.
 */
public interface ReportPhotoRepository extends JpaRepository<ReportPhoto, Long> {

    List<ReportPhoto> findByItemReportId(Long itemReportId);

    List<ReportPhoto> findByItemReportIdOrderByDisplayOrderAsc(Long itemReportId);

    Optional<ReportPhoto> findByIdAndItemReportId(Long id, Long itemReportId);

    long countByItemReportId(Long itemReportId);

    Optional<ReportPhoto> findTopByItemReportIdOrderByDisplayOrderDesc(Long itemReportId);
}
