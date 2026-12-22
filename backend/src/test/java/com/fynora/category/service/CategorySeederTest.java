package com.fynora.category.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fynora.category.entity.Category;
import com.fynora.category.repository.CategoryRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultApplicationArguments;

class CategorySeederTest {

    @Test
    void run_insertsAllDefaultCategoriesOnEmptyDatabase() {
        CategoryRepository repository = mock(CategoryRepository.class);
        when(repository.findByNameIgnoreCase(anyString())).thenReturn(Optional.empty());
        when(repository.save(any(Category.class))).thenAnswer(inv -> inv.getArgument(0));

        new CategorySeeder(repository).run(new DefaultApplicationArguments());

        int parentCount = CategorySeeder.DEFAULT_CATEGORIES.size();
        int childCount = CategorySeeder.DEFAULT_CATEGORIES.values().stream()
                .mapToInt(java.util.List::size).sum();
        assertThat(parentCount).isEqualTo(10);
        verify(repository, times(parentCount + childCount)).save(any(Category.class));
    }

    @Test
    void run_isIdempotent_whenCategoriesAlreadyExist() {
        CategoryRepository repository = mock(CategoryRepository.class);
        when(repository.findByNameIgnoreCase(anyString())).thenAnswer(inv -> {
            Category existing = new Category();
            existing.setName(inv.getArgument(0));
            return Optional.of(existing);
        });

        new CategorySeeder(repository).run(new DefaultApplicationArguments());

        verify(repository, never()).save(any(Category.class));
    }

    @Test
    void defaultCategories_containRequiredInitialTopLevelNames() {
        assertThat(CategorySeeder.DEFAULT_CATEGORIES.keySet()).containsExactly(
                "Elektronik", "Kişisel Eşyalar", "Giyim", "Çanta ve Cüzdan", "Anahtar",
                "Belgeler ve Kartlar", "Takı ve Aksesuar", "Kitap ve Kırtasiye",
                "Spor Ekipmanları", "Diğer");
        assertThat(CategorySeeder.DEFAULT_CATEGORIES.get("Elektronik"))
                .containsExactly("Telefon", "Bilgisayar", "Tablet", "Kulaklık", "Şarj cihazı");
        assertThat(CategorySeeder.DEFAULT_CATEGORIES.get("Belgeler ve Kartlar"))
                .containsExactly("Öğrenci kartı", "Kimlik", "Banka kartı", "Sürücü belgesi");
    }
}
