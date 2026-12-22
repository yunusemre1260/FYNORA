package com.fynora.matching.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Otomatik eşleştirme yapılandırması ({@code fynora.matching.*}).
 *
 * @param minScore                öneri oluşturmak için gereken en düşük toplam puan (0–100, varsayılan 65)
 * @param maxDateWindowDays       aday seçimi ve tarih puanı için en büyük gün farkı (pozitif, varsayılan 30)
 * @param candidateLimit          bir ilan için değerlendirilecek en fazla aday sayısı (pozitif, varsayılan 200)
 * @param crossInstitutionAllowed farklı kurum ilanları arasında eşleşme üretilsin mi (varsayılan true)
 */
@ConfigurationProperties(prefix = "fynora.matching")
public record MatchingProperties(
        @DefaultValue("65") int minScore,
        @DefaultValue("30") int maxDateWindowDays,
        @DefaultValue("200") int candidateLimit,
        @DefaultValue("true") boolean crossInstitutionAllowed) {

    public MatchingProperties {
        if (minScore < 0 || minScore > 100) {
            throw new IllegalArgumentException("fynora.matching.min-score 0 ile 100 arasında olmalıdır.");
        }
        if (maxDateWindowDays <= 0) {
            throw new IllegalArgumentException("fynora.matching.max-date-window-days pozitif olmalıdır.");
        }
        if (candidateLimit <= 0) {
            throw new IllegalArgumentException("fynora.matching.candidate-limit pozitif olmalıdır.");
        }
    }
}
