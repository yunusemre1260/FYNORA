package com.fynora.common.text;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Aramada Türkçe harf farkını ortadan kaldırır: "cuzdan", "Cüzdan" ve "CÜZDAN" aynı sayılır.
 *
 * <p>Veritabanı tarafında aynı sonuç {@code lower(translate(kolon, FROM, TO))} ile elde edilir;
 * bu yüzden iki sabit aynı uzunlukta olmalı ve birlikte değişmelidir.</p>
 */
public final class SearchText {

    public static final String FROM = "ÇĞİIÖŞÜÂÎÛçğıöşüâîû";
    public static final String TO = "cgiiosuaiucgiosuaiu";
    /** Çok uzun aramaların veritabanını yormaması için üst sınır. */
    static final int MAX_WORDS = 8;

    private SearchText() {
    }

    public static String fold(String value) {
        StringBuilder result = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            int index = FROM.indexOf(c);
            result.append(index >= 0 ? TO.charAt(index) : c);
        }
        return result.toString().toLowerCase(Locale.ROOT);
    }

    /** Aranan kelimeler; sıra önemli değildir, her biri ilanda ayrı ayrı aranır. */
    public static List<String> words(String query) {
        return Arrays.stream(fold(query).trim().split("\\s+"))
                .filter(word -> !word.isEmpty())
                .distinct()
                .limit(MAX_WORDS)
                .toList();
    }
}
