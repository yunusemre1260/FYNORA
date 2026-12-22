package com.fynora.category.repository;

import com.fynora.category.entity.Category;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Kategori varlıkları için veri erişim arayüzü.
 */
public interface CategoryRepository extends JpaRepository<Category, Long> {

    Optional<Category> findByName(String name);

    Optional<Category> findByNameIgnoreCase(String name);

    boolean existsByName(String name);

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);

    List<Category> findByParentCategoryId(Long parentCategoryId);

    List<Category> findByParentCategoryIdIsNull();

    List<Category> findByParentCategoryIdIsNullAndActiveTrueOrderByNameAsc();

    List<Category> findByActiveTrueOrderByNameAsc();

    List<Category> findByParentCategoryIdAndActiveTrueOrderByNameAsc(Long parentCategoryId);
}
