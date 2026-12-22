package com.fynora.category.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fynora.category.dto.CategoryRequest;
import com.fynora.category.dto.CategoryResponse;
import com.fynora.category.entity.Category;
import com.fynora.category.repository.CategoryRepository;
import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class CategoryServiceTest {

    @Mock
    private CategoryRepository categoryRepository;

    private CategoryService categoryService;

    @BeforeEach
    void setUp() {
        categoryService = new CategoryService(categoryRepository);
    }

    @Test
    void listActiveTree_buildsParentChildHierarchy() {
        Category electronics = category(1L, "Elektronik", null, true);
        Category phone = category(2L, "Telefon", electronics, true);
        Category keys = category(3L, "Anahtar", null, true);
        when(categoryRepository.findByActiveTrueOrderByNameAsc()).thenReturn(List.of(electronics, keys, phone));

        List<CategoryResponse> tree = categoryService.listActiveTree();

        assertThat(tree).hasSize(2);
        CategoryResponse electronicsNode = tree.stream().filter(c -> c.id().equals(1L)).findFirst().orElseThrow();
        assertThat(electronicsNode.children()).extracting(CategoryResponse::name).containsExactly("Telefon");
        assertThat(electronicsNode.children().get(0).parentId()).isEqualTo(1L);
    }

    @Test
    void create_withDuplicateName_isRejected() {
        when(categoryRepository.existsByNameIgnoreCase("Elektronik")).thenReturn(true);

        assertThatThrownBy(() -> categoryService.create(new CategoryRequest(" Elektronik ", null, null)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.DUPLICATE_RESOURCE);
        verify(categoryRepository, never()).save(any());
    }

    @Test
    void create_underPassiveParent_isRejected() {
        Category passiveParent = category(1L, "Eski", null, false);
        when(categoryRepository.existsByNameIgnoreCase("Alt")).thenReturn(false);
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(passiveParent));

        assertThatThrownBy(() -> categoryService.create(new CategoryRequest("Alt", null, 1L)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void create_withValidParent_savesActiveCategory() {
        Category parent = category(1L, "Elektronik", null, true);
        when(categoryRepository.existsByNameIgnoreCase("Tablet")).thenReturn(false);
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(parent));
        when(categoryRepository.save(any(Category.class))).thenAnswer(inv -> inv.getArgument(0));

        CategoryResponse response = categoryService.create(new CategoryRequest("Tablet", " tablet ", 1L));

        assertThat(response.name()).isEqualTo("Tablet");
        assertThat(response.parentId()).isEqualTo(1L);
        assertThat(response.active()).isTrue();
    }

    @Test
    void update_movingCategoryUnderItsOwnDescendant_isRejected() {
        Category root = category(1L, "Elektronik", null, true);
        Category child = category(2L, "Telefon", root, true);
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(root));
        when(categoryRepository.existsByNameIgnoreCaseAndIdNot("Elektronik", 1L)).thenReturn(false);
        when(categoryRepository.findById(2L)).thenReturn(Optional.of(child));

        assertThatThrownBy(() -> categoryService.update(1L, new CategoryRequest("Elektronik", null, 2L)))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void changeStatus_deactivate_cascadesToActiveChildren() {
        Category parent = category(1L, "Elektronik", null, true);
        Category child = category(2L, "Telefon", parent, true);
        when(categoryRepository.findById(1L)).thenReturn(Optional.of(parent));
        when(categoryRepository.findByParentCategoryId(1L)).thenReturn(List.of(child));
        when(categoryRepository.save(any(Category.class))).thenAnswer(inv -> inv.getArgument(0));

        CategoryResponse response = categoryService.changeStatus(1L, false);

        assertThat(response.active()).isFalse();
        assertThat(child.isActive()).isFalse();
    }

    @Test
    void requireUsableCategory_passiveCategory_isRejectedWithValidationError() {
        when(categoryRepository.findById(5L)).thenReturn(Optional.of(category(5L, "Pasif", null, false)));

        assertThatThrownBy(() -> categoryService.requireUsableCategory(5L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.VALIDATION_ERROR);
    }

    @Test
    void requireUsableCategory_missingCategory_returnsNotFound() {
        when(categoryRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> categoryService.requireUsableCategory(99L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void getActiveById_passiveCategory_returnsNotFound() {
        when(categoryRepository.findById(5L)).thenReturn(Optional.of(category(5L, "Pasif", null, false)));

        assertThatThrownBy(() -> categoryService.getActiveById(5L))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
    }

    private static Category category(Long id, String name, Category parent, boolean active) {
        Category category = new Category();
        ReflectionTestUtils.setField(category, "id", id);
        category.setName(name);
        category.setParentCategory(parent);
        category.setActive(active);
        return category;
    }
}
