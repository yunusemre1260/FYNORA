package com.fynora.category.service;

import com.fynora.category.entity.Category;
import com.fynora.category.repository.CategoryRepository;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Başlangıç kategorilerini uygulama her açıldığında <b>idempotent</b> olarak ekler.
 * Adı zaten mevcut olan (büyük/küçük harf duyarsız) kategoriler atlanır; mevcut kayıtlar
 * değiştirilmez, mükerrer kategori oluşmaz.
 */
@Component
public class CategorySeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CategorySeeder.class);

    /** Üst kategori → alt kategoriler. */
    static final Map<String, List<String>> DEFAULT_CATEGORIES = buildDefaults();

    private final CategoryRepository categoryRepository;

    public CategorySeeder(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    private static Map<String, List<String>> buildDefaults() {
        Map<String, List<String>> defaults = new LinkedHashMap<>();
        defaults.put("Elektronik", List.of("Telefon", "Bilgisayar", "Tablet", "Kulaklık", "Şarj cihazı"));
        defaults.put("Kişisel Eşyalar", List.of("Gözlük", "Saat", "Şemsiye", "Su matarası"));
        defaults.put("Giyim", List.of());
        defaults.put("Çanta ve Cüzdan", List.of());
        defaults.put("Anahtar", List.of());
        defaults.put("Belgeler ve Kartlar", List.of("Öğrenci kartı", "Kimlik", "Banka kartı", "Sürücü belgesi"));
        defaults.put("Takı ve Aksesuar", List.of());
        defaults.put("Kitap ve Kırtasiye", List.of());
        defaults.put("Spor Ekipmanları", List.of());
        defaults.put("Diğer", List.of());
        return defaults;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        int created = 0;
        for (Map.Entry<String, List<String>> entry : DEFAULT_CATEGORIES.entrySet()) {
            Category parent = categoryRepository.findByNameIgnoreCase(entry.getKey()).orElse(null);
            if (parent == null) {
                parent = create(entry.getKey(), null);
                created++;
            }
            for (String childName : entry.getValue()) {
                if (categoryRepository.findByNameIgnoreCase(childName).isEmpty()) {
                    create(childName, parent);
                    created++;
                }
            }
        }
        if (created > 0) {
            log.info("Başlangıç kategorileri eklendi: {} yeni kategori.", created);
        }
    }

    private Category create(String name, Category parent) {
        Category category = new Category();
        category.setName(name);
        category.setParentCategory(parent);
        category.setActive(true);
        return categoryRepository.save(category);
    }
}
