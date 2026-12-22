package com.fynora.matching.service;

import com.fynora.category.entity.Category;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Kategori hiyerarşisinin bellekteki salt okunur görünümü.
 * Eşleştirme sırasında kategori üst zincirini sorgulamak için her adayda ek veritabanı
 * sorgusu yapılmasını (N+1) önler; tüm kategoriler eşleştirme başında bir kez yüklenir.
 */
public final class CategoryCatalog {

    public record CategoryNode(Long id, String name, Long parentId) {
    }

    private final Map<Long, CategoryNode> byId;

    private CategoryCatalog(Map<Long, CategoryNode> byId) {
        this.byId = byId;
    }

    /** Entity listesinden katalog üretir; parent referansında yalnızca kimlik okunur (lazy yükleme tetiklenmez). */
    public static CategoryCatalog fromEntities(List<Category> categories) {
        Map<Long, CategoryNode> nodes = new HashMap<>();
        for (Category category : categories) {
            Long parentId = category.getParentCategory() != null ? category.getParentCategory().getId() : null;
            nodes.put(category.getId(), new CategoryNode(category.getId(), category.getName(), parentId));
        }
        return new CategoryCatalog(nodes);
    }

    /** Testler için doğrudan düğüm listesinden katalog. */
    public static CategoryCatalog of(CategoryNode... nodes) {
        Map<Long, CategoryNode> map = new HashMap<>();
        for (CategoryNode node : nodes) {
            map.put(node.id(), node);
        }
        return new CategoryCatalog(map);
    }

    public CategoryNode node(Long id) {
        return id == null ? null : byId.get(id);
    }

    /** Verilen kategorinin en üst (kök) kategori kimliği. Döngülerden korunur. */
    public Long rootId(Long id) {
        CategoryNode current = node(id);
        int guard = 0;
        while (current != null && current.parentId() != null && guard++ < 100) {
            CategoryNode parent = byId.get(current.parentId());
            if (parent == null) {
                return current.parentId();
            }
            current = parent;
        }
        return current != null ? current.id() : null;
    }

    /** {@code ancestorId}, {@code descendantId}'nin kendisi veya üst zincirinde mi? */
    public boolean isSameOrAncestor(Long ancestorId, Long descendantId) {
        if (ancestorId == null || descendantId == null) {
            return false;
        }
        if (ancestorId.equals(descendantId)) {
            return true;
        }
        CategoryNode current = node(descendantId);
        int guard = 0;
        while (current != null && current.parentId() != null && guard++ < 100) {
            if (ancestorId.equals(current.parentId())) {
                return true;
            }
            current = byId.get(current.parentId());
        }
        return false;
    }
}
