package com.fynora.matching.dto;

import java.util.ArrayList;
import java.util.List;

/**
 * Puan dökümündeki tek bir kriter satırı.
 * {@code available=false} ise kriterde yeterli veri yoktu ve ağırlık normalizasyonu dışında kaldı.
 */
public record ScoreBreakdownItem(String criterion, int weight, double score, boolean available) {

    /**
     * {@code CATEGORY=100.0/25;BRAND=NA/15;...} biçimindeki deterministik dökümü ayrıştırır.
     */
    public static List<ScoreBreakdownItem> parse(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        List<ScoreBreakdownItem> items = new ArrayList<>();
        for (String part : text.split(";")) {
            String[] nameValue = part.split("=", 2);
            if (nameValue.length != 2) {
                continue;
            }
            String[] valueWeight = nameValue[1].split("/", 2);
            if (valueWeight.length != 2) {
                continue;
            }
            try {
                boolean available = !"NA".equalsIgnoreCase(valueWeight[0]);
                double score = available ? Double.parseDouble(valueWeight[0]) : 0.0;
                int weight = Integer.parseInt(valueWeight[1]);
                items.add(new ScoreBreakdownItem(nameValue[0], weight, score, available));
            } catch (NumberFormatException ignored) {
                // Beklenmeyen biçimli parça atlanır; döküm bilgi amaçlıdır.
            }
        }
        return items;
    }
}
