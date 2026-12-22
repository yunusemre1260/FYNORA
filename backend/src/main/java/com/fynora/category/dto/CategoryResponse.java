package com.fynora.category.dto;

import com.fynora.category.entity.Category;
import java.util.List;

/**
 * Kategori yanıtı. {@code children} yalnızca ağaç görünümünde doldurulur.
 */
public record CategoryResponse(
        Long id,
        String name,
        String description,
        Long parentId,
        boolean active,
        List<CategoryResponse> children) {

    public static CategoryResponse of(Category category) {
        return new CategoryResponse(
                category.getId(),
                category.getName(),
                category.getDescription(),
                category.getParentCategory() != null ? category.getParentCategory().getId() : null,
                category.isActive(),
                List.of());
    }

    public static CategoryResponse of(Category category, List<CategoryResponse> children) {
        return new CategoryResponse(
                category.getId(),
                category.getName(),
                category.getDescription(),
                category.getParentCategory() != null ? category.getParentCategory().getId() : null,
                category.isActive(),
                children);
    }
}
