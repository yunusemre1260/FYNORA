package com.fynora.category.controller;

import com.fynora.category.dto.CategoryRequest;
import com.fynora.category.dto.CategoryResponse;
import com.fynora.category.dto.CategoryStatusRequest;
import com.fynora.category.service.CategoryService;
import com.fynora.common.dto.ApiResponse;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Merkezi kategori yönetimi uç noktaları. Erişim yalnızca SUPER_ADMIN'e açıktır
 * ({@code SecurityConfig}: {@code /api/admin/categories/**}).
 */
@RestController
@RequestMapping("/api/admin/categories")
public class AdminCategoryController {

    private final CategoryService categoryService;

    public AdminCategoryController(CategoryService categoryService) {
        this.categoryService = categoryService;
    }

    /** Aktif ve pasif tüm kategorileri ağaç yapısında listeler. */
    @GetMapping
    public ApiResponse<List<CategoryResponse>> listAll() {
        return ApiResponse.ok(categoryService.listAllForAdmin());
    }

    @PostMapping
    public ResponseEntity<ApiResponse<CategoryResponse>> create(@Valid @RequestBody CategoryRequest request) {
        CategoryResponse created = categoryService.create(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Kategori oluşturuldu.", created));
    }

    @PutMapping("/{id}")
    public ApiResponse<CategoryResponse> update(@PathVariable Long id, @Valid @RequestBody CategoryRequest request) {
        return ApiResponse.ok("Kategori güncellendi.", categoryService.update(id, request));
    }

    /** Kategoriyi fiziksel olarak silmeden pasifleştirir/aktifleştirir. */
    @PatchMapping("/{id}/status")
    public ApiResponse<CategoryResponse> changeStatus(@PathVariable Long id,
                                                      @Valid @RequestBody CategoryStatusRequest request) {
        return ApiResponse.ok("Kategori durumu güncellendi.",
                categoryService.changeStatus(id, request.active()));
    }
}
