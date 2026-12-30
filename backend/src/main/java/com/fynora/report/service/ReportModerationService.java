package com.fynora.report.service;

import java.util.Optional;
import java.util.regex.Matcher;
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

    /** Türkiye cep telefonu: 05xx xxx xx xx, +90 5xx..., 5xxxxxxxxx. */
    private static final Pattern PHONE_PATTERN = Pattern.compile(
            "(?<!\\d)(?:(?:\\+|00)?90[\\s.-]?|0[\\s.-]?)?\\(?5\\d{2}\\)?[\\s.-]?\\d{3}[\\s.-]?\\d{2}[\\s.-]?\\d{2}(?!\\d)");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("[\\w.+-]+@[\\w-]+\\.[\\w.-]+");
    private static final Pattern IBAN_PATTERN = Pattern.compile("(?i)\\bTR\\d{2}(?:\\s?\\d{4}){5}\\s?\\d{2}\\b");
    private static final Pattern ELEVEN_DIGITS = Pattern.compile("(?<!\\d)[1-9]\\d{10}(?!\\d)");

    /** Metinlerden birinde telefon, e-posta, T.C. kimlik veya hesap numarası var mı? */
    public static boolean containsPersonalData(String... values) {
        for (String value : values) {
            if (value != null && (containsNationalId(value) || IBAN_PATTERN.matcher(value).find()
                    || PHONE_PATTERN.matcher(value).find() || EMAIL_PATTERN.matcher(value).find())) {
                return true;
            }
        }
        return false;
    }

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
        String text = normalizedTitle + "\n" + normalizedDescription;
        if (containsNationalId(text) || IBAN_PATTERN.matcher(text).find()) {
            return Optional.of("İçerikte kimlik veya hesap numarası bulunuyor.");
        }
        if (PHONE_PATTERN.matcher(text).find() || EMAIL_PATTERN.matcher(text).find()) {
            return Optional.of("İçerikte telefon veya e-posta bulunuyor.");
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

    /** Yalnızca sağlama basamakları tutan T.C. kimlik numaraları sayılır; rastgele 11 haneli sayı takılmaz. */
    static boolean containsNationalId(String text) {
        Matcher matcher = ELEVEN_DIGITS.matcher(text);
        while (matcher.find()) {
            int[] d = matcher.group().chars().map(c -> c - '0').toArray();
            int odd = d[0] + d[2] + d[4] + d[6] + d[8];
            int even = d[1] + d[3] + d[5] + d[7];
            int tenth = Math.floorMod(odd * 7 - even, 10);
            if (d[9] == tenth && d[10] == (odd + even + tenth) % 10) {
                return true;
            }
        }
        return false;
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
