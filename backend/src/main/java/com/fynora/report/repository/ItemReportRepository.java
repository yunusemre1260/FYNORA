package com.fynora.report.repository;

import com.fynora.report.entity.ItemReport;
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
import jakarta.persistence.LockModeType;

/**
 * Eşya bildirimi varlıkları için veri erişim arayüzü.
 * Listeleme sorgularında kategori/kurum ilişkileri EntityGraph ile tek seferde yüklenir (N+1 önlenir).
 */
public interface ItemReportRepository extends JpaRepository<ItemReport, Long>, JpaSpecificationExecutor<ItemReport> {

    List<ItemReport> findByInstitutionId(Long institutionId);

    List<ItemReport> findByInstitutionIdAndType(Long institutionId, ItemReport.ReportType type);

    List<ItemReport> findByReporterId(Long reporterId);

    /** Kullanıcının verilen andan sonra oluşturduğu ilanların zamanları, en eskisi önce. */
    @Query("select r.createdAt from ItemReport r where r.reporter.id = :reporterId and r.createdAt > :since "
            + "order by r.createdAt")
    List<java.time.Instant> findCreationTimes(@Param("reporterId") Long reporterId,
                                              @Param("since") java.time.Instant since);

    @Override
    @EntityGraph(attributePaths = {"category", "subCategory", "institution"})
    Page<ItemReport> findAll(Specification<ItemReport> specification, Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"category", "subCategory", "institution", "reporter"})
    Optional<ItemReport> findById(Long id);

    @EntityGraph(attributePaths = {"category", "subCategory", "institution"})
    Page<ItemReport> findByReporterId(Long reporterId, Pageable pageable);

    @EntityGraph(attributePaths = {"category", "subCategory", "institution"})
    Page<ItemReport> findByInstitutionId(Long institutionId, Pageable pageable);

    @EntityGraph(attributePaths = {"category", "subCategory", "institution", "reporter"})
    Page<ItemReport> findByStatus(ItemReport.ReportStatus status, Pageable pageable);

    long countByCategoryId(Long categoryId);

    long countBySubCategoryId(Long subCategoryId);

    /**
     * Eşleştirme için satır kilidiyle (PESSIMISTIC_WRITE) yükler; aynı ilanı tetikleyen
     * eşzamanlı eşleştirmeler bu satır üzerinde sıraya girer.
     *
     * <p>Bilinçli olarak {@code @EntityGraph} kullanılmaz: Hibernate 7'de PESSIMISTIC_WRITE kilidi
     * EntityGraph dış birleştirmeleriyle birlikte kullanıldığında ilişkileri (ör. ters yönlü
     * {@code privateDetail}) FOR UPDATE çözümlemesine katmaya çalışıp hata veriyor. Puanlama yalnızca
     * ilanın kendi skaler alanlarını ve ilişki kimliklerini (lazy proxy {@code getId()}) kullanır;
     * kategori hiyerarşisi zaten {@link com.fynora.matching.service.CategoryCatalog} üzerinden gelir.</p>
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ItemReport r where r.id = :id")
    Optional<ItemReport> findForMatchingById(@Param("id") Long id);

    /**
     * Eşleştirme adaylarını toplu olarak (tek sorgu, EntityGraph) döner:
     * yalnızca karşı türdeki PUBLISHED ilanlar, aynı kullanıcının ilanları hariç,
     * tarih penceresi içinde ve istenirse yalnızca aynı/boş kurum kapsamında.
     */
    @EntityGraph(attributePaths = {"category", "subCategory", "institution", "reporter"})
    @Query("""
            select r from ItemReport r
            where r.status = :status
              and r.type = :type
              and r.id <> :excludeId
              and r.reporter.id <> :reporterId
              and r.incidentAt between :from and :to
              and (:sameInstitutionOnly = false
                   or :institutionId is null
                   or r.institution is null
                   or r.institution.id = :institutionId)
            order by r.incidentAt desc
            """)
    List<ItemReport> findMatchingCandidates(
            @Param("status") ItemReport.ReportStatus status,
            @Param("type") ItemReport.ReportType type,
            @Param("excludeId") Long excludeId,
            @Param("reporterId") Long reporterId,
            @Param("from") java.time.Instant from,
            @Param("to") java.time.Instant to,
            @Param("sameInstitutionOnly") boolean sameInstitutionOnly,
            @Param("institutionId") Long institutionId,
            Pageable pageable);

    /**
     * Mevcut eşleşme önerilerinin karşı ilanlarını toplu olarak (tek sorgu, EntityGraph) yükler.
     * Aday limiti (candidate-limit) dışında kalmış ama zaten eşleşmesi bulunan ilanların
     * yanlışlıkla EXPIRED yapılmaması için kullanılır. Metot adı bilinçli olarak "By" içermez
     * (PartTree türetilmiş sorgu doğrulamasından muaf; JPQL @Query açıkça tanımlıdır).
     */
    @EntityGraph(attributePaths = {"category", "subCategory", "institution", "reporter"})
    @Query("select r from ItemReport r where r.id in :ids")
    List<ItemReport> findDetailsForIds(@Param("ids") java.util.Collection<Long> ids);

    /**
     * Söz konusu ilanı satır kilidiyle yükler; talep onayı, teslim tamamlama ve talep oluşturma
     * gibi durum değiştiren işlemler aynı ilan üzerinde sıraya girer (çift onay / çift teslim engeli).
     * EntityGraph kullanılmaz (Hibernate 7 kilit + dış birleştirme kısıtı).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ItemReport r where r.id = :id")
    Optional<ItemReport> findForClaimUpdateById(@Param("id") Long id);
}
