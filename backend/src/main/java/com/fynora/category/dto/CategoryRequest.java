package com.fynora.category.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Kategori oluşturma/güncelleme isteği (yalnızca SUPER_ADMIN).
 *
 * @param name        benzersiz kategori adı
 * @param description isteğe bağlı açıklama
 * @param parentId    isteğe bağlı üst kategori kimliği
 */
public record CategoryRequest(
        @NotBlank(message = "Kategori adı boş bırakılamaz.")
        @Size(max = 100, message = "Kategori adı en fazla 100 karakter olabilir.")
        String name,

        @Size(max = 1000, message = "Açıklama en fazla 1000 karakter olabilir.")
        String description,

        Long parentId) {
}
