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
    void personalNumbersInContent_areSuspicious() {
        for (String leak : new String[]{"0532 123 45 67", "+90 532 123 45 67", "5321234567", "ali@tarsus.edu.tr",
                "10000000146", "TR33 0006 1005 1978 6457 8413 26"}) {
            assertThat(moderation.firstViolation(NORMAL_TITLE, NORMAL_DESCRIPTION + " " + leak))
                    .as(leak).isPresent();
        }
    }

    @Test
    void ordinaryNumbers_areNotSuspicious() {
        for (String text : new String[]{"12345678901", "356938035643809", "01.12.2026 saat 15:30", "iPhone 15 256 GB"}) {
            assertThat(moderation.firstViolation(NORMAL_TITLE, NORMAL_DESCRIPTION + " " + text))
                    .as(text).isEmpty();
        }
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

    @Test
    void containsPersonalData_findsContactAndIdentityNumbers() {
        assertThat(ReportModerationService.containsPersonalData("Kantin, 0532 123 45 67")).isTrue();
        assertThat(ReportModerationService.containsPersonalData(null, "Casio", "ali@example.com")).isTrue();
        assertThat(ReportModerationService.containsPersonalData("10000000146")).isTrue();
        assertThat(ReportModerationService.containsPersonalData(null, "Casio", "FX-991", "Kütüphane 2. kat")).isFalse();
    }
}
