package com.fynora.category.service;

import com.fynora.category.dto.CategoryRequest;
import com.fynora.category.dto.CategoryResponse;
import com.fynora.category.entity.Category;
import com.fynora.category.repository.CategoryRepository;
import com.fynora.common.exception.ApiException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Kategori yönetimi iş mantığı.
 *
 * <ul>
 *   <li>Herkese açık listeleme yalnızca aktif kategorileri döner.</li>
 *   <li>İlan oluşturmada pasif kategoriler kullanılamaz ({@link #requireUsableCategory(Long)}).</li>
 *   <li>Kategoriler fiziksel olarak silinmez; pasifleştirme ({@code active=false}) kullanılır.
 *       Bir üst kategori pasifleştirildiğinde aktif alt kategorileri de pasifleştirilir.</li>
 * </ul>
 */
@Service
public class CategoryService {

    private final CategoryRepository categoryRepository;

    public CategoryService(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    // --- Herkese açık ---

    /** Aktif kategorileri üst → alt ağaç yapısında döner (tek sorgu, N+1 yok). */
    @Transactional(readOnly = true)
    public List<CategoryResponse> listActiveTree() {
        List<Category> active = categoryRepository.findByActiveTrueOrderByNameAsc();
        Map<Long, List<Category>> byParentId = new LinkedHashMap<>();
        for (Category category : active) {
            Long parentId = category.getParentCategory() != null ? category.getParentCategory().getId() : null;
            if (parentId != null) {
                byParentId.computeIfAbsent(parentId, key -> new ArrayList<>()).add(category);
            }
        }
        List<CategoryResponse> roots = new ArrayList<>();
        active.stream()
                .filter(category -> category.getParentCategory() == null)
                .sorted(Comparator.comparing(Category::getName))
                .forEach(root -> {
                    List<CategoryResponse> children = byParentId
                            .getOrDefault(root.getId(), List.of()).stream()
                            .map(CategoryResponse::of)
                            .toList();
                    roots.add(CategoryResponse.of(root, children));
                });
        return roots;
    }

    /** Aktif tek kategori; pasif veya olmayan kategori 404 döner. */
    @Transactional(readOnly = true)
    public CategoryResponse getActiveById(Long id) {
        Category category = categoryRepository.findById(id).orElseThrow(ApiException::categoryNotFound);
        if (!category.isActive()) {
            throw ApiException.categoryNotFound();
        }
        List<CategoryResponse> children = category.getParentCategory() != null
                ? List.of()
                : categoryRepository.findByParentCategoryIdAndActiveTrueOrderByNameAsc(category.getId()).stream()
                        .map(CategoryResponse::of)
                        .toList();
        return CategoryResponse.of(category, children);
    }

    /**
     * İlan oluşturma/güncellemede kullanılacak kategoriyi doğrular.
     * Olmayan kategori 404, pasif kategori 400 doğrulama hatası üretir.
     */
    @Transactional(readOnly = true)
    public Category requireUsableCategory(Long categoryId) {
        Category category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> ApiException.notFound("Kategori bulunamadı."));
        if (!category.isActive()) {
            throw ApiException.badRequest("Pasif bir kategori yeni ilanlarda kullanılamaz.");
        }
        return category;
    }

    // --- Yönetim (SUPER_ADMIN) ---

    @Transactional(readOnly = true)
    public List<CategoryResponse> listAllForAdmin() {
        List<Category> all = categoryRepository.findAll();
        Map<Long, List<Category>> byParentId = new LinkedHashMap<>();
        for (Category category : all) {
            Long parentId = category.getParentCategory() != null ? category.getParentCategory().getId() : null;
            if (parentId != null) {
                byParentId.computeIfAbsent(parentId, key -> new ArrayList<>()).add(category);
            }
        }
        return all.stream()
                .filter(category -> category.getParentCategory() == null)
                .sorted(Comparator.comparing(Category::getName))
                .map(root -> CategoryResponse.of(root, byParentId.getOrDefault(root.getId(), List.of()).stream()
                        .map(CategoryResponse::of)
                        .toList()))
                .toList();
    }

    @Transactional
    public CategoryResponse create(CategoryRequest request) {
        String name = request.name().trim();
        if (categoryRepository.existsByNameIgnoreCase(name)) {
            throw ApiException.duplicate("Bu isimde bir kategori zaten mevcut.");
        }
        Category category = new Category();
        category.setName(name);
        category.setDescription(trimToNull(request.description()));
        category.setActive(true);
        if (request.parentId() != null) {
            Category parent = categoryRepository.findById(request.parentId())
                    .orElseThrow(() -> ApiException.notFound("Üst kategori bulunamadı."));
            if (!parent.isActive()) {
                throw ApiException.badRequest("Pasif bir üst kategorinin altına kategori eklenemez.");
            }
            category.setParentCategory(parent);
        }
        return CategoryResponse.of(categoryRepository.save(category));
    }

    @Transactional
    public CategoryResponse update(Long id, CategoryRequest request) {
        Category category = categoryRepository.findById(id).orElseThrow(ApiException::categoryNotFound);
        String name = request.name().trim();
        if (categoryRepository.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw ApiException.duplicate("Bu isimde bir kategori zaten mevcut.");
        }
        category.setName(name);
        category.setDescription(trimToNull(request.description()));
        if (request.parentId() != null) {
            if (request.parentId().equals(id)) {
                throw ApiException.badRequest("Kategori kendi üst kategorisi olamaz.");
            }
            Category parent = categoryRepository.findById(request.parentId())
                    .orElseThrow(() -> ApiException.notFound("Üst kategori bulunamadı."));
            if (isDescendant(parent, id)) {
                throw ApiException.badRequest("Kategori kendi alt kategorisinin altına taşınamaz.");
            }
            category.setParentCategory(parent);
        } else {
            category.setParentCategory(null);
        }
        return CategoryResponse.of(categoryRepository.save(category));
    }

    @Transactional
    public CategoryResponse changeStatus(Long id, boolean active) {
        Category category = categoryRepository.findById(id).orElseThrow(ApiException::categoryNotFound);
        category.setActive(active);
        if (!active) {
            // Üst kategori pasifleşince aktif alt kategorileri de kullanılamaz hale gelir.
            for (Category child : categoryRepository.findByParentCategoryId(id)) {
                if (child.isActive()) {
                    child.setActive(false);
                }
            }
        }
        return CategoryResponse.of(categoryRepository.save(category));
    }

    /** {@code candidate}'ın üst zincirinde {@code ancestorId} var mı? (döngü engelleme) */
    private boolean isDescendant(Category candidate, Long ancestorId) {
        Category current = candidate;
        int guard = 0;
        while (current != null && guard++ < 100) {
            if (current.getId().equals(ancestorId)) {
                return true;
            }
            current = current.getParentCategory();
        }
        return false;
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
