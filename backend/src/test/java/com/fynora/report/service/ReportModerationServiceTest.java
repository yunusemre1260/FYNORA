package com.fynora.report.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ReportModerationServiceTest {

    private final ReportModerationService moderation = new ReportModerationService();

    private static final String NORMAL_TITLE = "Kayıp siyah deri cüzdan";
    private static final String NORMAL_DESCRIPTION =
            "Kütüphane ikinci kattaki çalışma masasında unutuldu, içinde öğrenci kartı vardı.";

    @Test
    void normalContent_isNotSuspicious() {
        assertThat(moderation.isSuspicious(NORMAL_TITLE, NORMAL_DESCRIPTION)).isFalse();
    }

    @Test
    void shortDescription_isSuspicious() {
        assertThat(moderation.firstViolation(NORMAL_TITLE, "kısa")).isPresent()
                .get().asString().contains("kısa");
    }

    @Test
    void tooShortTitle_isSuspicious() {
        assertThat(moderation.firstViolation("Kısa", NORMAL_DESCRIPTION)).isPresent();
    }

    @Test
    void urlInContent_isSuspicious() {
        assertThat(moderation.firstViolation(NORMAL_TITLE,
                "Detaylar için https://spam.example.com adresine bakın lütfen.")).isPresent()
                .get().asString().contains("bağlantı");
    }

    @Test
    void repeatedCharacters_isSuspicious() {
        assertThat(moderation.firstViolation(NORMAL_TITLE,
                "Cüzdan aaaaaaaaaaaaaa kütüphanede bulundu arkadaşlar.")).isPresent()
                .get().asString().contains("tekrar");
    }

    @Test
    void repeatedWords_isSuspicious() {
        assertThat(moderation.firstViolation(NORMAL_TITLE,
                "kayıp kayıp kayıp kayıp cüzdan kütüphanede bulundu.")).isPresent();
    }

    @Test
    void mostlyNumericContent_isSuspicious() {
        assertThat(moderation.firstViolation(NORMAL_TITLE,
                "1234567890 9876543210 1122334455 6677889900 12345")).isPresent();
    }
}
