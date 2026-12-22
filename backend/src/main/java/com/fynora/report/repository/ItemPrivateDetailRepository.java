package com.fynora.report.repository;

import com.fynora.report.entity.ItemPrivateDetail;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Bildirim gizli detay varlıkları için temel veri erişim arayüzü.
 */
public interface ItemPrivateDetailRepository extends JpaRepository<ItemPrivateDetail, Long> {

    Optional<ItemPrivateDetail> findByItemReportId(Long itemReportId);
}
