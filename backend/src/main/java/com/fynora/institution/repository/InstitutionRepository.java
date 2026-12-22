package com.fynora.institution.repository;

import com.fynora.institution.entity.Institution;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Kurum varlıkları için temel veri erişim arayüzü.
 */
public interface InstitutionRepository extends JpaRepository<Institution, Long> {

    Optional<Institution> findByCode(String code);

    boolean existsByCode(String code);

    List<Institution> findByStatusOrderByNameAsc(Institution.InstitutionStatus status);

    List<Institution> findAllByOrderByNameAsc();
}
