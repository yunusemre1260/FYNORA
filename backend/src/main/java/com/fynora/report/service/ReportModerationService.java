package com.fynora.report.service;

import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * Kural tabanlı şüpheli ilan tespiti (hibrit moderasyonun ilk katmanı).
 *
 * <p>İlkeler:</p>
 * <ul>
 *   <li>Temel doğrulamadan (Bean Validation) geçen ilanlar otomatik yayınlanır
 *       ({@code PUBLISHED}); bu servis şüpheli gördüğü ilanları
 *       {@code PENDING_REVIEW} durumuna yönlendirir.</li>
 *   <li>Kurallar deterministik ve açıklanabilirdir; ileride ML/dış servis tabanlı
 *       gelişmiş moderasyon eklenebilmesi için tek giriş noktası budur.</li>
 * </ul>
 */
@Service
public class ReportModerationService {

    /** Açıklamanın anlamlı sayılabilmesi için en az normalize uzunluk. */
    static final int MIN_DESCRIPTION_LENGTH = 20;
    /** Başlık için en az normalize uzunluk. */
    static final int MIN_TITLE_LENGTH = 5;
    /** Aynı karakterin art arda bu kadar tekrarı (ör. "aaaaaaaa") şüphelidir. */
    static final int MAX_CONSECUTIVE_REPEAT = 8;
    /** Aynı sözcüğün art arda bu kadar tekrarı şüphelidir. */
    static final int MAX_CONSECUTIVE_WORD_REPEAT = 4;

    private static final Pattern URL_PATTERN = Pattern.compile(
            "(?i)(https?://|www\\.|\\b[a-z0-9-]+\\.(com|net|org|io|xyz|info|biz)\\b)");
    private static final Pattern REPEATED_CHAR_PATTERN = Pattern.compile("(?i)(.)\\1{" + (MAX_CONSECUTIVE_REPEAT - 1) + ",}");
    private static final Pattern REPEATED_WORD_PATTERN = Pattern.compile(
            "(?i)\\b(\\p{L}+)\\b(?:\\s+\\1\\b){" + (MAX_CONSECUTIVE_WORD_REPEAT - 1) + ",}");

    public boolean isSuspicious(String title, String description) {
        return firstViolation(title, description).isPresent();
    }

    /**
     * İçerikte bulunan ilk şüphe kuralının açıklamasını döner; şüphe yoksa boş.
     * Dönen değer yönetici incelemesi için modereasyon notuna yazılabilir.
     */
    public Optional<String> firstViolation(String title, String description) {
        String normalizedTitle = title == null ? "" : title.trim();
        String normalizedDescription = description == null ? "" : description.trim();

        if (normalizedTitle.length() < MIN_TITLE_LENGTH) {
            return Optional.of("Başlık çok kısa veya anlamsız.");
        }
        if (normalizedDescription.length() < MIN_DESCRIPTION_LENGTH) {
            return Optional.of("Açıklama çok kısa.");
        }
        if (URL_PATTERN.matcher(normalizedTitle).find() || URL_PATTERN.matcher(normalizedDescription).find()) {
            return Optional.of("İçerikte harici bağlantı bulunuyor.");
        }
        if (REPEATED_CHAR_PATTERN.matcher(normalizedTitle).find()
                || REPEATED_CHAR_PATTERN.matcher(normalizedDescription).find()
                || REPEATED_WORD_PATTERN.matcher(normalizedTitle).find()
                || REPEATED_WORD_PATTERN.matcher(normalizedDescription).find()) {
            return Optional.of("İçerikte aşırı tekrar var.");
        }
        if (letterRatio(normalizedTitle) < 0.5 || letterRatio(normalizedDescription) < 0.4) {
            return Optional.of("İçerik anlamlı metin içermiyor.");
        }
        return Optional.empty();
    }

    private static double letterRatio(String text) {
        String compact = text.replaceAll("\\s+", "");
        if (compact.isEmpty()) {
            return 0;
        }
        int letters = 0;
        for (int i = 0; i < compact.length(); i++) {
            if (Character.isLetter(compact.charAt(i))) {
                letters++;
            }
        }
        return (double) letters / compact.length();
    }
}
