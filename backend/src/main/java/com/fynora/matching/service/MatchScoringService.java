package com.fynora.matching.service;

import com.fynora.institution.entity.Institution;
import com.fynora.matching.config.MatchingProperties;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.matching.service.CategoryCatalog.CategoryNode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Kayıp (LOST) ve buluntu (FOUND) ilanlarını karşılaştıran deterministik, yerel puanlama motoru.
 *
 * <p>Toplam ağırlık 100'dür: kategori 25, marka 15, renk 15, model 10, ayırt edici özellikler 10,
 * tarih 10, kurum/konum 10, başlık+açıklama 5. Erişilemeyen (eksik) kriterlerin ağırlığı toplamdan
 * düşülür ve mevcut ağırlıklar üzerinden normalize edilir; ayrıca kapsama katsayısı
 * ({@code min(1, availableWeight / 60)}) seyrek verileri cezalandırır.</p>
 *
 * <p>Harici servis, model veya rastgelelik yoktur; aynı girdiler (ve yapılandırma) her zaman
 * aynı sonucu üretir. Gizli sahiplik kanıtları ({@code ItemPrivateDetail}) asla kullanılmaz.</p>
 */
@Service
public class MatchScoringService {

    /** Kapsama katsayısının 1.0'a ulaştığı en düşük erişilebilir ağırlık toplamı. */
    static final double FULL_COVERAGE_WEIGHT = 60.0;
    /** İsteğe bağlı hiçbir ayırt edici alan yoksa gereken en düşük başlık+açıklama benzerliği. */
    static final double MIN_TEXT_SCORE_FOR_SPARSE_EVIDENCE = 60.0;

    /** İki taraf da farklı alt kategori seçtiyse (ör. telefon / şarj cihazı) toplam puanın çarpanı. */
    static final double SIBLING_CATEGORY_FACTOR = 0.8;
    /** Aynı ürün ailesinin farklı modeli ise (ör. iPhone 13 / iPhone 14) toplam puanın çarpanı. */
    static final double MODEL_CONFLICT_FACTOR = 0.75;

    private static final Locale TURKISH = Locale.forLanguageTag("tr-TR");
    private static final Duration NEGATIVE_TOLERANCE = Duration.ofHours(1);
    private static final Duration FULL_DATE_WINDOW = Duration.ofHours(24);

    private static final Set<String> STOP_WORDS = Set.of(
            "ve", "ile", "bir", "bu", "su", "icin", "olan", "olarak", "ama", "fakat", "cok", "daha", "en",
            "de", "da", "ki", "mi", "mu", "ben", "sen", "biz", "siz", "var", "yok", "gibi", "kadar",
            "sonra", "once", "diye", "ise", "ne", "her", "the", "and", "of", "for", "with", "in", "on",
            "at", "to", "an", "is", "was", "were", "it", "this", "that");

    private static final Map<String, String> COLOR_SYNONYMS = Map.ofEntries(
            Map.entry("siyah", "black"), Map.entry("black", "black"),
            Map.entry("beyaz", "white"), Map.entry("white", "white"),
            Map.entry("kirmizi", "red"), Map.entry("red", "red"),
            Map.entry("mavi", "blue"), Map.entry("blue", "blue"),
            Map.entry("yesil", "green"), Map.entry("green", "green"),
            Map.entry("sari", "yellow"), Map.entry("yellow", "yellow"),
            Map.entry("kahverengi", "brown"), Map.entry("brown", "brown"),
            Map.entry("gri", "gray"), Map.entry("gray", "gray"), Map.entry("grey", "gray"),
            Map.entry("turuncu", "orange"), Map.entry("orange", "orange"),
            Map.entry("mor", "purple"), Map.entry("purple", "purple"),
            Map.entry("pembe", "pink"), Map.entry("pink", "pink"));

    private final int maxDateWindowDays;

    public MatchScoringService(MatchingProperties properties) {
        this.maxDateWindowDays = properties.maxDateWindowDays();
    }

    /** Puanlama kriterleri ve toplamı 100 olan ağırlıkları. */
    public enum Criterion {
        CATEGORY(25),
        BRAND(15),
        COLOR(15),
        MODEL(10),
        DISTINGUISHING_FEATURES(10),
        DATE(10),
        INSTITUTION_LOCATION(10),
        TITLE_DESCRIPTION(5);

        private final int weight;

        Criterion(int weight) {
            this.weight = weight;
        }

        public int weight() {
            return weight;
        }
    }

    /** Tek bir kriterin sonucu. {@code available=false} ise puan fonksiyona katılmaz. */
    public record CriterionResult(Criterion criterion, int weight, double score, boolean available) {
    }

    /**
     * Toplam puanlama sonucu.
     *
     * @param totalScore            0–100 arası nihai puan (uygun değilse 0)
     * @param eligible              öneri oluşturmaya uygun mu (kategori kapısı + minimum kanıt)
     * @param disqualificationReason uygun değilse nedeni, aksi hâlde null
     * @param breakdown             kriter dökümü (açıklanabilirlik için)
     */
    public record MatchScore(double totalScore, boolean eligible, String disqualificationReason,
                             List<CriterionResult> breakdown) {

        /** Veritabanında saklanan 0–1 aralığındaki benzerlik puanı (4 ondalık). */
        public BigDecimal similarityScore() {
            return BigDecimal.valueOf(totalScore / 100.0).setScale(4, RoundingMode.HALF_UP);
        }

        /** Kullanıcıya gösterilecek 0–100 arası tam sayı puan. */
        public int scorePercent() {
            return (int) Math.round(totalScore);
        }

        /** Deterministik, ayrıştırılabilir özet: {@code CATEGORY=100.0/25;BRAND=NA/15;...} */
        public String breakdownString() {
            return breakdown.stream()
                    .map(result -> result.criterion().name() + "="
                            + (result.available() ? String.format(Locale.ROOT, "%.1f", result.score()) : "NA")
                            + "/" + result.weight())
                    .collect(Collectors.joining(";"));
        }
    }

    /**
     * İki ilanı (biri LOST, biri FOUND) değerlendirir.
     *
     * @param lost         LOST türündeki ilan
     * @param found        FOUND türündeki ilan
     * @param catalog      kategori hiyerarşisi (DB sorgusu tetiklemez)
     */
    public MatchScore evaluate(ItemReport lost, ItemReport found, CategoryCatalog catalog) {
        if (lost == null || found == null || lost.getType() != ReportType.LOST || found.getType() != ReportType.FOUND) {
            throw new IllegalArgumentException("Eşleştirme yalnızca bir LOST ve bir FOUND ilanı arasında yapılabilir.");
        }

        List<CriterionResult> breakdown = new ArrayList<>(Criterion.values().length);

        // 1) Kategori (her zaman erişilebilir; kapı niteliğinde)
        CategoryEvaluation categoryEvaluation = evaluateCategory(categoryId(lost, catalog), categoryId(found, catalog), catalog);
        breakdown.add(new CriterionResult(Criterion.CATEGORY, Criterion.CATEGORY.weight(),
                categoryEvaluation.score(), true));

        // 2) Marka
        String lostBrand = normalizeText(lost.getBrand());
        String foundBrand = normalizeText(found.getBrand());
        boolean brandAvailable = !lostBrand.isEmpty() && !foundBrand.isEmpty();
        double brandScore = brandAvailable ? scoreBrand(lostBrand, foundBrand) : 0.0;
        breakdown.add(new CriterionResult(Criterion.BRAND, Criterion.BRAND.weight(), brandScore, brandAvailable));

        // 3) Renk
        String lostColor = normalizeText(lost.getColor());
        String foundColor = normalizeText(found.getColor());
        boolean colorAvailable = !lostColor.isEmpty() && !foundColor.isEmpty();
        double colorScore = colorAvailable ? scoreColor(lostColor, foundColor) : 0.0;
        breakdown.add(new CriterionResult(Criterion.COLOR, Criterion.COLOR.weight(), colorScore, colorAvailable));

        // 4) Model
        String lostModel = normalizeText(lost.getModel());
        String foundModel = normalizeText(found.getModel());
        boolean modelAvailable = !lostModel.isEmpty() && !foundModel.isEmpty();
        double modelScore = modelAvailable ? scoreModel(lostModel, foundModel) : 0.0;
        breakdown.add(new CriterionResult(Criterion.MODEL, Criterion.MODEL.weight(), modelScore, modelAvailable));

        // 5) Ayırt edici özellikler
        Set<String> lostFeatures = tokenize(lost.getDistinguishingFeatures());
        Set<String> foundFeatures = tokenize(found.getDistinguishingFeatures());
        boolean featuresAvailable = lostFeatures.size() >= 2 && foundFeatures.size() >= 2;
        double featuresScore = featuresAvailable ? diceScore(lostFeatures, foundFeatures) : 0.0;
        breakdown.add(new CriterionResult(Criterion.DISTINGUISHING_FEATURES,
                Criterion.DISTINGUISHING_FEATURES.weight(), featuresScore, featuresAvailable));

        // 6) Tarih
        boolean dateAvailable = lost.getIncidentAt() != null && found.getIncidentAt() != null;
        double dateScore = dateAvailable ? scoreDate(lost.getIncidentAt(), found.getIncidentAt()) : 0.0;
        breakdown.add(new CriterionResult(Criterion.DATE, Criterion.DATE.weight(), dateScore, dateAvailable));

        // 7) Kurum + konum
        String lostLocation = normalizeText(lost.getLocation());
        String foundLocation = normalizeText(found.getLocation());
        boolean locationAvailable = !lostLocation.isEmpty() && !foundLocation.isEmpty();
        double locationScore = locationAvailable ? diceScore(tokenize(lostLocation), tokenize(foundLocation)) : 0.0;
        boolean bothInstitutions = lost.getInstitution() != null && found.getInstitution() != null;
        double institutionLocationScore;
        if (bothInstitutions) {
            boolean sameInstitution = Objects.equals(institutionId(lost.getInstitution()), institutionId(found.getInstitution()));
            institutionLocationScore = 0.5 * locationScore + (sameInstitution ? 50.0 : 0.0);
        } else {
            institutionLocationScore = locationScore;
        }
        breakdown.add(new CriterionResult(Criterion.INSTITUTION_LOCATION, Criterion.INSTITUTION_LOCATION.weight(),
                institutionLocationScore, locationAvailable || bothInstitutions));

        // 8) Başlık + açıklama
        Set<String> lostText = tokenize(joinText(lost.getTitle(), lost.getDescription()));
        Set<String> foundText = tokenize(joinText(found.getTitle(), found.getDescription()));
        boolean textAvailable = !lostText.isEmpty() && !foundText.isEmpty();
        double textScore = textAvailable ? diceScore(lostText, foundText) : 0.0;
        breakdown.add(new CriterionResult(Criterion.TITLE_DESCRIPTION, Criterion.TITLE_DESCRIPTION.weight(),
                textScore, textAvailable));

        // Ağırlıklı ortalama, yalnızca erişilebilir ağırlıklar üzerinden normalize edilir.
        double weightedSum = 0.0;
        double availableWeight = 0.0;
        for (CriterionResult result : breakdown) {
            if (result.available()) {
                weightedSum += result.weight() * clamp(result.score());
                availableWeight += result.weight();
            }
        }
        double normalized = availableWeight > 0 ? weightedSum / availableWeight : 0.0;
        double coverageFactor = Math.min(1.0, availableWeight / FULL_COVERAGE_WEIGHT);
        // Bu iki fark, diğer alanların uyumuyla kapanmasın diye toplam puanı doğrudan düşürür.
        double conflictFactor = (categoryEvaluation.sibling() ? SIBLING_CATEGORY_FACTOR : 1.0)
                * (modelAvailable && isModelConflict(lostModel, foundModel) ? MODEL_CONFLICT_FACTOR : 1.0);
        double total = clamp(normalized * coverageFactor * conflictFactor);

        String reason = null;
        if (!categoryEvaluation.eligible()) {
            reason = "CATEGORY_MISMATCH";
        } else {
            boolean hasOptionalEvidence = brandAvailable || colorAvailable || modelAvailable || featuresAvailable;
            if (!hasOptionalEvidence && textScore < MIN_TEXT_SCORE_FOR_SPARSE_EVIDENCE) {
                reason = "INSUFFICIENT_EVIDENCE";
            }
        }
        boolean eligible = reason == null;
        return new MatchScore(eligible ? total : 0.0, eligible, reason, List.copyOf(breakdown));
    }

    // --- Kategori ---

    private record CategoryEvaluation(boolean eligible, double score, boolean sibling) {

        CategoryEvaluation(boolean eligible, double score) {
            this(eligible, score, false);
        }
    }

    /** İlanın en ayrıntılı kategorisi: alt kategori seçildiyse o, seçilmediyse ana kategori. */
    private static Long categoryId(ItemReport report, CategoryCatalog catalog) {
        if (report.getSubCategory() != null && catalog.node(report.getSubCategory().getId()) != null) {
            return report.getSubCategory().getId();
        }
        return report.getCategory() != null ? report.getCategory().getId() : null;
    }

    private static Long institutionId(Institution institution) {
        return institution != null ? institution.getId() : null;
    }

    private CategoryEvaluation evaluateCategory(Long lostCategoryId, Long foundCategoryId, CategoryCatalog catalog) {
        if (lostCategoryId == null || foundCategoryId == null
                || catalog.node(lostCategoryId) == null || catalog.node(foundCategoryId) == null) {
            return new CategoryEvaluation(false, 0.0);
        }
        if (lostCategoryId.equals(foundCategoryId)) {
            return new CategoryEvaluation(true, 100.0);
        }
        if (catalog.isSameOrAncestor(lostCategoryId, foundCategoryId)
                || catalog.isSameOrAncestor(foundCategoryId, lostCategoryId)) {
            return new CategoryEvaluation(true, 80.0);
        }
        Long lostRootId = catalog.rootId(lostCategoryId);
        Long foundRootId = catalog.rootId(foundCategoryId);
        if (Objects.equals(lostRootId, foundRootId)) {
            // Aynı kök kategori altında farklı dallar: zayıf uyum.
            return new CategoryEvaluation(true, 40.0, true);
        }
        if (isOther(catalog.node(lostRootId)) || isOther(catalog.node(foundRootId))) {
            // "Diğer" kategorisi belirsizdir; diskalifiye etmez, orta puan verir.
            return new CategoryEvaluation(true, 50.0);
        }
        // Farklı kök kategoriler: hard gate.
        return new CategoryEvaluation(false, 0.0);
    }

    private static boolean isOther(CategoryNode node) {
        return node != null && node.name() != null && normalizeText(node.name()).equals("diger");
    }

    // --- Alan bazlı puanlayıcılar ---

    static double scoreBrand(String a, String b) {
        if (a.equals(b)) {
            return 100.0;
        }
        if (Math.min(a.length(), b.length()) >= 3 && (a.contains(b) || b.contains(a))) {
            return 70.0;
        }
        return diceScore(tokenize(a), tokenize(b)) >= 50.0 ? 60.0 : 0.0;
    }

    static double scoreColor(String a, String b) {
        Set<String> left = canonicalColorTokens(a);
        Set<String> right = canonicalColorTokens(b);
        if (left.isEmpty() || right.isEmpty()) {
            return 0.0;
        }
        if (left.equals(right)) {
            return 100.0;
        }
        return diceScore(left, right) >= 50.0 ? 70.0 : 0.0;
    }

    static double scoreModel(String a, String b) {
        if (a.equals(b)) {
            return 100.0;
        }
        if (isModelConflict(a, b)) {
            return 0.0;
        }
        if (diceScore(tokenize(a), tokenize(b)) >= 60.0) {
            return 70.0;
        }
        if (Math.min(a.length(), b.length()) >= 3 && (a.contains(b) || b.contains(a))) {
            return 50.0;
        }
        return 0.0;
    }

    /**
     * Ortak adı olan ama numarası farklı modeller: "iphone 13" / "iphone 14", "galaxy s21" / "galaxy s24".
     * Ortak kelime yoksa çelişki sayılmaz; biri ürün adını, diğeri seri kodunu yazmış olabilir.
     */
    static boolean isModelConflict(String a, String b) {
        Set<String> leftNumbers = new HashSet<>();
        Set<String> leftWords = new HashSet<>();
        splitModelTokens(a, leftNumbers, leftWords);
        Set<String> rightNumbers = new HashSet<>();
        Set<String> rightWords = new HashSet<>();
        splitModelTokens(b, rightNumbers, rightWords);
        return !leftNumbers.isEmpty() && !rightNumbers.isEmpty()
                && Collections.disjoint(leftNumbers, rightNumbers)
                && !Collections.disjoint(leftWords, rightWords);
    }

    /** Tek haneli model numaraları da (ör. "watch 7") ayırt edicidir; bu yüzden {@code tokenize} kullanılmaz. */
    private static void splitModelTokens(String normalizedModel, Set<String> numbers, Set<String> words) {
        for (String token : normalizedModel.split("[^\\p{L}\\p{N}]+")) {
            if (token.chars().anyMatch(Character::isDigit)) {
                numbers.add(token);
            } else if (token.length() >= 2) {
                words.add(token);
            }
        }
    }

    private double scoreDate(Instant lostIncidentAt, Instant foundIncidentAt) {
        Duration delta = Duration.between(lostIncidentAt, foundIncidentAt);
        if (delta.compareTo(NEGATIVE_TOLERANCE.negated()) < 0) {
            // Buluntu, kayıptan belirgin biçimde önce olamaz.
            return 0.0;
        }
        if (delta.compareTo(FULL_DATE_WINDOW) <= 0) {
            return 100.0;
        }
        Duration maxWindow = Duration.ofDays(maxDateWindowDays);
        if (delta.compareTo(maxWindow) >= 0) {
            return 0.0;
        }
        double decaySpanSeconds = maxWindow.getSeconds() - FULL_DATE_WINDOW.getSeconds();
        double elapsedSeconds = delta.getSeconds() - FULL_DATE_WINDOW.getSeconds();
        return clamp(100.0 * (1.0 - elapsedSeconds / decaySpanSeconds));
    }

    // --- Metin işlemleri ---

    /** Türkçe locale ile küçük harfe çevirir, aksanları temel harflere indirger ve boşlukları sadeleştirir. */
    static String normalizeText(String value) {
        if (value == null) {
            return "";
        }
        String lower = value.trim().toLowerCase(TURKISH);
        StringBuilder folded = new StringBuilder(lower.length());
        for (int i = 0; i < lower.length(); i++) {
            char c = lower.charAt(i);
            folded.append(switch (c) {
                case 'ı', 'î', 'İ' -> 'i';
                case 'ğ' -> 'g';
                case 'ü', 'û' -> 'u';
                case 'ş' -> 's';
                case 'ö' -> 'o';
                case 'ç' -> 'c';
                default -> c;
            });
        }
        return folded.toString().replaceAll("\\s+", " ").trim();
    }

    /** Anlamlı token kümesi üretir (stopword ve tek karakterli parçalar atılır). */
    static Set<String> tokenize(String value) {
        String normalized = normalizeText(value);
        if (normalized.isEmpty()) {
            return Set.of();
        }
        Set<String> tokens = new HashSet<>();
        for (String token : normalized.split("[^\\p{L}\\p{N}]+")) {
            if (token.length() >= 2 && !STOP_WORDS.contains(token)) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    private static Set<String> canonicalColorTokens(String normalizedColor) {
        Set<String> result = new HashSet<>();
        for (String token : tokenize(normalizedColor)) {
            result.add(COLOR_SYNONYMS.getOrDefault(token, token));
        }
        return result;
    }

    /** Dice benzerlik katsayısı, 0–100 arası. */
    static double diceScore(Set<String> left, Set<String> right) {
        if (left.isEmpty() || right.isEmpty()) {
            return 0.0;
        }
        int intersection = 0;
        for (String token : left) {
            if (right.contains(token)) {
                intersection++;
            }
        }
        return clamp(100.0 * (2.0 * intersection) / (left.size() + right.size()));
    }

    private static String joinText(String title, String description) {
        String t = title == null ? "" : title;
        String d = description == null ? "" : description;
        return t + " " + d;
    }

    private static double clamp(double value) {
        if (Double.isNaN(value)) {
            return 0.0;
        }
        return Math.max(0.0, Math.min(100.0, value));
    }
}
