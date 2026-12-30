package com.fynora.report.service;

import com.fynora.category.entity.Category;
import com.fynora.common.exception.ApiException;
import com.fynora.report.entity.ItemReport;
import com.fynora.report.entity.ItemReport.HandoverMode;
import com.fynora.report.entity.ItemReport.ReportType;
import java.util.List;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Kurumu olmayan buluntu ilanında eşyanın sahibine nasıl ulaşacağı: görevliye bırakma veya elden teslim. */
@Component
public class DirectHandoverRules {

    /** Kimlik, kart ve takı elden verilemez; bu sözcüklerden birini içeren kategoriler kapsamdadır. */
    private static final List<String> RESTRICTED = List.of("kimlik", "belge", "kart", "takı");
    private static final Locale TURKISH = Locale.forLanguageTag("tr");

    private final boolean enabled;

    public DirectHandoverRules(@Value("${fynora.direct-handover.enabled:true}") boolean enabled) {
        this.enabled = enabled;
    }

    /** İlan sahibinin formda seçtiği teslim yolu. */
    public record Plan(HandoverMode mode, String dropOffPlace, String question, Boolean noValuables) {
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** Planı doğrulayıp ilana yazar. {@code mode} yoksa ilan yönetici onaylı eski akışta kalır. */
    public void apply(ItemReport report, Plan plan) {
        if (plan.mode() == null) {
            write(report, null, null, null);
            return;
        }
        if (report.getType() != ReportType.FOUND || report.getInstitution() != null) {
            throw ApiException.badRequest("Teslim yolu yalnızca kurumu olmayan buluntu ilanlarında seçilir.");
        }
        // Özellik kapatılsa da önceden açılmış ilanlar düzenlenebilir.
        if (!enabled && report.getHandoverMode() == null) {
            throw ApiException.badRequest("Doğrudan teslim şu an kullanılamıyor.");
        }
        String question = require(plan.question(), "Gizli soruyu yazın.", 300);
        String place = null;
        if (plan.mode() == HandoverMode.SECURITY_DESK) {
            place = require(plan.dropOffPlace(), "Eşyayı nereye bıraktığınızı yazın.", 200);
        } else {
            if (isRestricted(report.getCategory()) || isRestricted(report.getSubCategory())) {
                throw ApiException.badRequest("Kimlik, kart, belge ve takı elden verilemez. "
                        + "Eşyayı güvenliğe veya polise bırakıp \"Güvenliğe bıraktım\" seçeneğini kullanın.");
            }
            if (!Boolean.TRUE.equals(plan.noValuables())) {
                throw ApiException.badRequest("Elden vermek için eşyada kimlik, banka kartı, para veya değerli "
                        + "eşya olmadığını onaylayın.");
            }
        }
        if (ReportModerationService.containsPersonalData(question, place)) {
            throw ApiException.badRequest("Soruya veya bırakılan yere telefon, e-posta ya da kimlik numarası yazmayın.");
        }
        write(report, plan.mode(), place, question);
    }

    /** Elden teslimden vazgeçilip eşya görevliye bırakılır; gizli soru aynı kalır. */
    public void dropOff(ItemReport report, String dropOffPlace) {
        String place = require(dropOffPlace, "Eşyayı nereye bıraktığınızı yazın.", 200);
        if (ReportModerationService.containsPersonalData(place)) {
            throw ApiException.badRequest("Bırakılan yere telefon, e-posta ya da kimlik numarası yazmayın.");
        }
        write(report, HandoverMode.SECURITY_DESK, place, report.getOwnerQuestion());
    }

    private static void write(ItemReport report, HandoverMode mode, String place, String question) {
        report.setHandoverMode(mode);
        report.setDropOffPlace(place);
        report.setOwnerQuestion(question);
    }

    private static boolean isRestricted(Category category) {
        String name = category == null ? "" : category.getName().toLowerCase(TURKISH);
        return RESTRICTED.stream().anyMatch(name::contains);
    }

    private static String require(String value, String message, int max) {
        if (value == null || value.isBlank()) {
            throw ApiException.badRequest(message);
        }
        String trimmed = value.trim();
        if (trimmed.length() > max) {
            throw ApiException.badRequest("Soru ve yer bilgisi çok uzun; en fazla " + max + " karakter yazın.");
        }
        return trimmed;
    }
}
