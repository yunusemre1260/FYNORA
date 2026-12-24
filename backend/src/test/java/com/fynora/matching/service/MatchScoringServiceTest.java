package com.fynora.matching.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.fynora.category.entity.Category;
import com.fynora.institution.entity.Institution;
import com.fynora.matching.config.MatchingProperties;
import com.fynora.matching.dto.ScoreBreakdownItem;
import com.fynora.matching.service.MatchScoringService.Criterion;
import com.fynora.matching.service.MatchScoringService.CriterionResult;
import com.fynora.matching.service.MatchScoringService.MatchScore;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.ReportType;
import com.fynora.user.entity.User;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Arrays;

class MatchScoringServiceTest {

    private static final Instant BASE = Instant.parse("2026-12-01T10:00:00Z");

    private final MatchingProperties properties = new MatchingProperties(65, 30, 200, true);
    private final MatchScoringService scoring = new MatchScoringService(properties);

    // Kategori ağacı: 1 Elektronik (kök) -> 2 Telefon, 3 Bilgisayar; 4 Giyim (kök); 5 Diğer (kök); 6 Gözlük (kök)
    private final CategoryCatalog catalog = CategoryCatalog.of(
            new CategoryCatalog.CategoryNode(1L, "Elektronik", null),
            new CategoryCatalog.CategoryNode(2L, "Telefon", 1L),
            new CategoryCatalog.CategoryNode(3L, "Bilgisayar", 1L),
            new CategoryCatalog.CategoryNode(4L, "Giyim", null),
            new CategoryCatalog.CategoryNode(5L, "Diğer", null),
            new CategoryCatalog.CategoryNode(6L, "Gözlük", null));

    @Test
    void weights_sumTo100() {
        int sum = Arrays.stream(Criterion.values()).mapToInt(Criterion::weight).sum();
        assertThat(sum).isEqualTo(100);
        assertThat(Criterion.CATEGORY.weight()).isEqualTo(25);
        assertThat(Criterion.BRAND.weight()).isEqualTo(15);
        assertThat(Criterion.COLOR.weight()).isEqualTo(15);
        assertThat(Criterion.MODEL.weight()).isEqualTo(10);
        assertThat(Criterion.DISTINGUISHING_FEATURES.weight()).isEqualTo(10);
        assertThat(Criterion.DATE.weight()).isEqualTo(10);
        assertThat(Criterion.INSTITUTION_LOCATION.weight()).isEqualTo(10);
        assertThat(Criterion.TITLE_DESCRIPTION.weight()).isEqualTo(5);
    }

    @Test
    void identicalReports_score100AndAreEligible() {
        ItemReport lost = baseReport(ReportType.LOST, 2L, BASE);
        ItemReport found = baseReport(ReportType.FOUND, 2L, BASE.plus(Duration.ofHours(3)));

        MatchScore score = scoring.evaluate(lost, found, catalog);

        assertThat(score.eligible()).isTrue();
        assertThat(score.totalScore()).isCloseTo(100.0, within(0.001));
        assertThat(score.scorePercent()).isEqualTo(100);
        assertThat(score.similarityScore()).isEqualByComparingTo(new BigDecimal("1.0000"));
    }

    @Test
    void fullMatchWithoutOptionalFields_renormalizesAvailableWeights() {
        // model ve ayırt edici özellikler iki tarafta da yok: yalnızca mevcut ağırlıklar normalize edilir.
        ItemReport lost = ItemReportBuilder.lost().category(2L).brand("Apple").color("Siyah")
                .model(null).features(null).incidentAt(BASE).institution(10L).location("Merkez Kütüphane")
                .title("Kayıp telefon").description("Kütüphanede masada unutuldu").build();
        ItemReport found = ItemReportBuilder.found().category(2L).brand("apple").color("siyah")
                .model(null).features(null).incidentAt(BASE.plus(Duration.ofHours(2))).institution(10L)
                .location("Merkez Kütüphane").title("Bulunan telefon")
                .description("Kütüphanede masada bulundu").build();

        MatchScore score = scoring.evaluate(lost, found, catalog);

        assertThat(score.eligible()).isTrue();
        assertThat(score.breakdown()).filteredOn(r -> r.criterion() == Criterion.MODEL).singleElement()
                .matches(r -> !r.available());
        assertThat(score.totalScore()).isGreaterThan(65.0);
    }

    @Test
    void partialMatch_isAboveThresholdButBelowFullScore() {
        ItemReport lost = baseReport(ReportType.LOST, 2L, BASE);
        ItemReport found = baseReport(ReportType.FOUND, 2L, BASE.plus(Duration.ofDays(10)));
        found.setBrand("Samsung");
        found.setModel("Galaxy S24");
        found.setDistinguishingFeatures("ekran koruyucu kenarında hafif çizik var");
        found.setDescription("Kütüphanede masada bulundu, siyah kılıfı var");

        MatchScore score = scoring.evaluate(lost, found, catalog);

        assertThat(score.eligible()).isTrue();
        assertThat(score.totalScore()).isGreaterThan(65.0).isLessThan(100.0);
        assertThat(score.breakdown()).filteredOn(r -> r.criterion() == Criterion.BRAND).singleElement()
                .extracting(CriterionResult::score).isEqualTo(0.0);
    }

    @Test
    void differentRootCategories_disqualifyMatch() {
        ItemReport lost = baseReport(ReportType.LOST, 1L, BASE);
        ItemReport found = baseReport(ReportType.FOUND, 4L, BASE.plus(Duration.ofHours(1)));

        MatchScore score = scoring.evaluate(lost, found, catalog);

        assertThat(score.eligible()).isFalse();
        assertThat(score.disqualificationReason()).isEqualTo("CATEGORY_MISMATCH");
        assertThat(score.totalScore()).isZero();
    }

    @Test
    void differentRootsWithOtherCategory_areNotDisqualified_butGetNeutralCategoryScore() {
        ItemReport lost = baseReport(ReportType.LOST, 6L, BASE);
        ItemReport found = baseReport(ReportType.FOUND, 5L, BASE.plus(Duration.ofHours(1)));

        MatchScore score = scoring.evaluate(lost, found, catalog);

        assertThat(score.eligible()).isTrue();
        assertThat(breakdownScore(score, Criterion.CATEGORY)).isEqualTo(50.0);
    }

    @Test
    void parentChildCategoryRelationship_scores80() {
        ItemReport lost = baseReport(ReportType.LOST, 1L, BASE); // Elektronik
        ItemReport found = baseReport(ReportType.FOUND, 2L, BASE.plus(Duration.ofHours(1))); // Telefon

        MatchScore score = scoring.evaluate(lost, found, catalog);

        assertThat(score.eligible()).isTrue();
        assertThat(breakdownScore(score, Criterion.CATEGORY)).isEqualTo(80.0);
    }

    @Test
    void siblingCategoriesUnderSameRoot_score40() {
        ItemReport lost = baseReport(ReportType.LOST, 2L, BASE); // Telefon
        ItemReport found = baseReport(ReportType.FOUND, 3L, BASE.plus(Duration.ofHours(1))); // Bilgisayar

        MatchScore score = scoring.evaluate(lost, found, catalog);

        assertThat(score.eligible()).isTrue();
        assertThat(breakdownScore(score, Criterion.CATEGORY)).isEqualTo(40.0);
    }

    @Test
    void differentSubCategories_doNotReachSuggestionThreshold() {
        // Aynı ana kategori, marka, renk, yer ve zaman; ama biri telefon diğeri bilgisayar.
        ItemReport lost = withSubCategory(sparsePhone(ReportType.LOST), 2L);
        ItemReport found = withSubCategory(sparsePhone(ReportType.FOUND), 3L);

        MatchScore score = scoring.evaluate(lost, found, catalog);

        assertThat(breakdownScore(score, Criterion.CATEGORY)).isEqualTo(40.0);
        assertThat(score.totalScore()).isLessThan(properties.minScore());
    }

    @Test
    void sameSubCategory_scoresFull_andMissingSubCategoryScores80() {
        ItemReport lost = withSubCategory(sparsePhone(ReportType.LOST), 2L);
        ItemReport found = withSubCategory(sparsePhone(ReportType.FOUND), 2L);
        assertThat(breakdownScore(scoring.evaluate(lost, found, catalog), Criterion.CATEGORY)).isEqualTo(100.0);

        found.setSubCategory(null);
        MatchScore score = scoring.evaluate(lost, found, catalog);
        assertThat(breakdownScore(score, Criterion.CATEGORY)).isEqualTo(80.0);
        assertThat(score.totalScore()).isGreaterThan(properties.minScore());
    }

    @Test
    void differentModelNumber_isConflict_butNameVersusSerialCodeIsNot() {
        assertThat(MatchScoringService.scoreModel("iphone 13", "iphone 14")).isZero();
        assertThat(MatchScoringService.scoreModel("iphone 13 pro max", "iphone 14 pro max")).isZero();
        assertThat(MatchScoringService.scoreModel("watch 7", "watch 8")).isZero();
        assertThat(MatchScoringService.scoreModel("iphone 13", "iphone 13 pro")).isEqualTo(70.0);
        assertThat(MatchScoringService.isModelConflict("galaxy s21", "galaxy s24")).isTrue();
        assertThat(MatchScoringService.isModelConflict("galaxy s21", "sm-g991b")).isFalse();

        ItemReport lost = sparsePhone(ReportType.LOST);
        lost.setModel("iPhone 13");
        ItemReport found = sparsePhone(ReportType.FOUND);
        found.setModel("iPhone 14");
        assertThat(scoring.evaluate(lost, found, catalog).totalScore()).isLessThan(properties.minScore());
    }

    @Test
    void singleSharedWord_isNotEnoughForBrandOrColor() {
        assertThat(MatchScoringService.scoreBrand("mavi jeans istanbul", "mavi kalem kutusu")).isZero();
        assertThat(MatchScoringService.scoreBrand("the north face", "north face tr")).isEqualTo(60.0);
        assertThat(MatchScoringService.scoreColor("siyah beyaz kirmizi", "siyah yesil mor")).isZero();
        assertThat(MatchScoringService.scoreColor("siyah gri", "siyah")).isEqualTo(70.0);
    }

    @Test
    void brandMismatch_scoresZero() {
        ItemReport lost = baseReport(ReportType.LOST, 2L, BASE);
        ItemReport found = baseReport(ReportType.FOUND, 2L, BASE.plus(Duration.ofHours(1)));
        found.setBrand("Samsung");

        MatchScore score = scoring.evaluate(lost, found, catalog);

        assertThat(breakdownScore(score, Criterion.BRAND)).isZero();
    }

    @Test
    void brandContainment_scores70() {
        ItemReport lost = baseReport(ReportType.LOST, 2L, BASE);
        lost.setBrand("Nike");
        ItemReport found = baseReport(ReportType.FOUND, 2L, BASE.plus(Duration.ofHours(1)));
        found.setBrand("Nike Air");

        MatchScore score = scoring.evaluate(lost, found, catalog);

        assertThat(breakdownScore(score, Criterion.BRAND)).isEqualTo(70.0);
    }

    @Test
    void turkishLocale_handlesUppercaseAndDiacritics() {
        ItemReport lost = baseReport(ReportType.LOST, 2L, BASE);
        lost.setBrand("ŞARJ CİHAZI");
        lost.setColor("Kırmızı");
        ItemReport found = baseReport(ReportType.FOUND, 2L, BASE.plus(Duration.ofHours(1)));
        found.setBrand("şarj cihazı");
        found.setColor("red");

        MatchScore score = scoring.evaluate(lost, found, catalog);

        assertThat(breakdownScore(score, Criterion.BRAND)).isEqualTo(100.0);
        assertThat(breakdownScore(score, Criterion.COLOR)).isEqualTo(100.0);
    }

    @Test
    void turkishCharacters_foldCorrectlyForTokenMatching() {
        ItemReport lost = baseReport(ReportType.LOST, 2L, BASE);
        lost.setTitle("Kayıp gözlük");
        lost.setDescription("Işıklı güneş gözlüğü çantası");
        ItemReport found = baseReport(ReportType.FOUND, 2L, BASE.plus(Duration.ofHours(1)));
        found.setTitle("Kayip gozluk");
        found.setDescription("Isikli gunes gozlugu cantasi");

        MatchScore score = scoring.evaluate(lost, found, catalog);

        assertThat(breakdownScore(score, Criterion.TITLE_DESCRIPTION)).isEqualTo(100.0);
    }

    @Test
    void missingOptionalFields_applyCoverageFactorForSparseReports() {
        // Hiçbir isteğe bağlı alan yok; metin aynı olduğu için kanıt kapısı geçilir.
        ItemReport lost = ItemReportBuilder.lost().category(2L).brand(null).color(null).model(null).features(null)
                .incidentAt(BASE).institution(null).location("Merkez Kütüphane")
                .title("Kayıp siyah deri cüzdan").description("Kütüphanede çalışma masasında unutuldu").build();
        ItemReport found = ItemReportBuilder.found().category(2L).brand(null).color(null).model(null).features(null)
                .incidentAt(BASE.plus(Duration.ofHours(1))).institution(null).location("Merkez Kütüphane")
                .title("Kayıp siyah deri cüzdan").description("Kütüphanede çalışma masasında unutuldu").build();

        MatchScore score = scoring.evaluate(lost, found, catalog);

        assertThat(score.eligible()).isTrue();
        // Erişilebilir ağırlık = kategori 25 + tarih 10 + kurum/konum 10 + başlık/açıklama 5 = 50
        // normalized = 100, coverageFactor = 50/60 -> ~83.33
        assertThat(score.totalScore()).isCloseTo(100.0 * 50.0 / 60.0, within(0.1));
    }

    @Test
    void noOptionalFieldsAndWeakText_failsMinimumEvidenceGate() {
        ItemReport lost = ItemReportBuilder.lost().category(2L).brand(null).color(null).model(null).features(null)
                .incidentAt(BASE).institution(null).location("Kampüs A").title("Kayıp eşya")
                .description("Dün akşam kayboldu").build();
        ItemReport found = ItemReportBuilder.found().category(2L).brand(null).color(null).model(null).features(null)
                .incidentAt(BASE.plus(Duration.ofHours(1))).institution(null).location("Şehir parkı")
                .title("Buluntu eşya").description("Bugün sabah bulundu").build();

        MatchScore score = scoring.evaluate(lost, found, catalog);

        assertThat(score.eligible()).isFalse();
        assertThat(score.disqualificationReason()).isEqualTo("INSUFFICIENT_EVIDENCE");
        assertThat(score.totalScore()).isZero();
    }

    @Test
    void distinguishingFeaturesWithSingleTokenAreUnavailable() {
        ItemReport lost = baseReport(ReportType.LOST, 2L, BASE);
        lost.setDistinguishingFeatures("çizik");
        ItemReport found = baseReport(ReportType.FOUND, 2L, BASE.plus(Duration.ofHours(1)));
        found.setDistinguishingFeatures("çizik");

        MatchScore score = scoring.evaluate(lost, found, catalog);

        assertThat(score.breakdown()).filteredOn(r -> r.criterion() == Criterion.DISTINGUISHING_FEATURES)
                .singleElement().matches(r -> !r.available());
    }

    @Test
    void dateScoring_coversBoundariesAndDirection() {
        assertThat(scoreForDateDelta(Duration.ofHours(24))).isEqualTo(100.0);
        assertThat(scoreForDateDelta(Duration.ofMinutes(30).negated())).isEqualTo(100.0); // tolerans içinde
        assertThat(scoreForDateDelta(Duration.ofHours(2).negated())).isZero(); // buluntu kayıptan çok önce
        assertThat(scoreForDateDelta(Duration.ofDays(30))).isZero();
        double tenDays = scoreForDateDelta(Duration.ofDays(10));
        assertThat(tenDays).isGreaterThan(0.0).isLessThan(100.0);
        double oneDay = scoreForDateDelta(Duration.ofDays(1));
        assertThat(tenDays).isLessThan(oneDay);
    }

    @Test
    void institutionAndLocationCriterion_reflectsBothSignals() {
        ItemReport lost = baseReport(ReportType.LOST, 2L, BASE); // institution 10
        ItemReport found = baseReport(ReportType.FOUND, 2L, BASE.plus(Duration.ofHours(1))); // institution 10
        double same = breakdownScore(scoring.evaluate(lost, found, catalog), Criterion.INSTITUTION_LOCATION);

        found.setInstitution(institution(11L));
        double different = breakdownScore(scoring.evaluate(lost, found, catalog), Criterion.INSTITUTION_LOCATION);

        found.setInstitution(null);
        double nullInstitution = breakdownScore(scoring.evaluate(lost, found, catalog), Criterion.INSTITUTION_LOCATION);

        assertThat(same).isGreaterThan(different);
        assertThat(different).isGreaterThan(0.0);
        assertThat(nullInstitution).isBetween(different, same);
    }

    @Test
    void score_isAlwaysWithinZeroToHundred_andDeterministic() {
        ItemReport lost = baseReport(ReportType.LOST, 2L, BASE);
        ItemReport found = baseReport(ReportType.FOUND, 2L, BASE.plus(Duration.ofDays(3)));
        found.setBrand("Samsung");
        found.setColor("mavi");

        MatchScore first = scoring.evaluate(lost, found, catalog);
        MatchScore second = scoring.evaluate(lost, found, catalog);

        assertThat(first.totalScore()).isBetween(0.0, 100.0).isNotNaN();
        assertThat(second.totalScore()).isEqualTo(first.totalScore());
        assertThat(second.breakdownString()).isEqualTo(first.breakdownString());
        assertThat(first.similarityScore()).isBetween(BigDecimal.ZERO, BigDecimal.ONE);
    }

    @Test
    void evaluate_wrongReportTypes_isRejected() {
        ItemReport lost = baseReport(ReportType.LOST, 2L, BASE);
        ItemReport otherLost = baseReport(ReportType.LOST, 2L, BASE);

        assertThatThrownBy(() -> scoring.evaluate(lost, otherLost, catalog))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void breakdownString_roundTripsThroughParser() {
        MatchScore score = scoring.evaluate(baseReport(ReportType.LOST, 2L, BASE),
                baseReport(ReportType.FOUND, 2L, BASE.plus(Duration.ofHours(1))), catalog);

        List<ScoreBreakdownItem> parsed = ScoreBreakdownItem.parse(score.breakdownString());

        assertThat(parsed).hasSize(Criterion.values().length);
        assertThat(parsed).extracting(ScoreBreakdownItem::criterion)
                .containsExactly(Arrays.stream(Criterion.values()).map(Enum::name).toArray(String[]::new));
        assertThat(parsed.stream().mapToInt(ScoreBreakdownItem::weight).sum()).isEqualTo(100);
    }

    @Test
    void matchingProperties_validateBounds() {
        assertThatThrownBy(() -> new MatchingProperties(-1, 30, 200, true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new MatchingProperties(101, 30, 200, true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new MatchingProperties(65, 0, 200, true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new MatchingProperties(65, 30, 0, true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new MatchingProperties(0, 1, 1, false)).isNotNull();
        assertThat(new MatchingProperties(100, 1, 1, true)).isNotNull();
    }

    // --- Yardımcılar ---

    private double scoreForDateDelta(Duration delta) {
        ItemReport lost = ItemReportBuilder.lost().category(2L).incidentAt(BASE).build();
        ItemReport found = ItemReportBuilder.found().category(2L).incidentAt(BASE.plus(delta)).build();
        return breakdownScore(scoring.evaluate(lost, found, catalog), Criterion.DATE);
    }

    private static double breakdownScore(MatchScore score, Criterion criterion) {
        return score.breakdown().stream()
                .filter(result -> result.criterion() == criterion)
                .findFirst()
                .orElseThrow()
                .score();
    }

    private static ItemReport sparsePhone(ReportType type) {
        ItemReport report = baseReport(type, 1L, type == ReportType.LOST ? BASE : BASE.plus(Duration.ofHours(1)));
        report.setModel(null);
        report.setDistinguishingFeatures(null);
        report.setTitle(type == ReportType.LOST ? "Telefonumu kaybettim" : "Bir eşya bulundu");
        report.setDescription(type == ReportType.LOST ? "Akşam üzeri unuttum" : "Danışmaya bırakıldı");
        return report;
    }

    private static ItemReport withSubCategory(ItemReport report, Long id) {
        Category subCategory = new Category();
        ReflectionTestUtils.setField(subCategory, "id", id);
        report.setSubCategory(subCategory);
        return report;
    }

    private static ItemReport baseReport(ReportType type, Long categoryId, Instant incidentAt) {
        ItemReportBuilder builder = type == ReportType.LOST ? ItemReportBuilder.lost() : ItemReportBuilder.found();
        return builder.category(categoryId).brand("Apple").color("Siyah").model("iPhone 15")
                .features("ekran koruyucu kenarında çizik").incidentAt(incidentAt).institution(10L)
                .location("Merkez Kütüphane ikinci kat").title("Kayıp telefon")
                .description("Kütüphanede masada unutuldu, siyah kılıfı var").build();
    }

    private static Institution institution(Long id) {
        Institution institution = new Institution();
        ReflectionTestUtils.setField(institution, "id", id);
        institution.setStatus(Institution.InstitutionStatus.ACTIVE);
        return institution;
    }

    /** Test verisi üretmek için küçük, okunabilir builder. */
    private static final class ItemReportBuilder {
        private final ItemReport report = new ItemReport();
        private Long categoryId;

        private ItemReportBuilder() {
        }

        static ItemReportBuilder lost() {
            ItemReportBuilder builder = new ItemReportBuilder();
            builder.report.setType(ReportType.LOST);
            return builder;
        }

        static ItemReportBuilder found() {
            ItemReportBuilder builder = new ItemReportBuilder();
            builder.report.setType(ReportType.FOUND);
            return builder;
        }

        ItemReportBuilder category(Long id) {
            this.categoryId = id;
            return this;
        }

        ItemReportBuilder brand(String value) {
            report.setBrand(value);
            return this;
        }

        ItemReportBuilder color(String value) {
            report.setColor(value);
            return this;
        }

        ItemReportBuilder model(String value) {
            report.setModel(value);
            return this;
        }

        ItemReportBuilder features(String value) {
            report.setDistinguishingFeatures(value);
            return this;
        }

        ItemReportBuilder incidentAt(Instant value) {
            report.setIncidentAt(value);
            return this;
        }

        ItemReportBuilder institution(Long id) {
            report.setInstitution(id == null ? null : MatchScoringServiceTest.institution(id));
            return this;
        }

        ItemReportBuilder location(String value) {
            report.setLocation(value);
            return this;
        }

        ItemReportBuilder title(String value) {
            report.setTitle(value);
            return this;
        }

        ItemReportBuilder description(String value) {
            report.setDescription(value);
            return this;
        }

        ItemReport build() {
            Category category = new Category();
            ReflectionTestUtils.setField(category, "id", categoryId);
            report.setCategory(category);
            User reporter = new User();
            ReflectionTestUtils.setField(reporter, "id", 1L);
            report.setReporter(reporter);
            return report;
        }
    }
}
