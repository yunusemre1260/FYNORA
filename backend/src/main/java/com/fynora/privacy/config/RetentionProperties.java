package com.fynora.privacy.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Saklama süreleri, gün olarak ({@code fynora.retention.*}).
 *
 * <p><b>Boş bırakılan süre uygulanmaz ve o türde hiçbir kayıt kendiliğinden silinmez.</b> Süreler kodda bilinçli
 * olarak önerilmez: işleme amacı ve zamanaşımı değerlendirilerek veri sorumlusu tarafından belirlenmelidir
 * (bkz. {@code docs/KVKK.md}).</p>
 *
 * @param closedReportDays   kapatılmış, reddedilmiş veya arşivlenmiş ilan
 * @param closedClaimDays    reddedilmiş veya iptal edilmiş sahiplik talebi ve kanıtları
 * @param handoverDays       teslimi tamamlanmış talebin kanıtları ve teslim tutanağı bilgileri
 * @param notificationDays   site içi bildirim
 * @param privacyRequestDays sonuçlanmış KVKK başvurusu
 * @param accessRecordDays   yönetici erişim kaydı
 * @param disposalRecordDays imha kaydı; yönetmelik gereği en az üç yıl
 */
@ConfigurationProperties(prefix = "fynora.retention")
public record RetentionProperties(
        Integer closedReportDays,
        Integer closedClaimDays,
        Integer handoverDays,
        Integer notificationDays,
        Integer privacyRequestDays,
        Integer accessRecordDays,
        Integer disposalRecordDays) {

    static final int MIN_DISPOSAL_RECORD_DAYS = 3 * 366;

    public RetentionProperties {
        for (Integer days : new Integer[]{closedReportDays, closedClaimDays, handoverDays, notificationDays,
                privacyRequestDays, accessRecordDays, disposalRecordDays}) {
            if (days != null && days <= 0) {
                throw new IllegalArgumentException("Saklama süresi pozitif olmalıdır; uygulanmayacaksa boş bırakın.");
            }
        }
        if (disposalRecordDays != null && disposalRecordDays < MIN_DISPOSAL_RECORD_DAYS) {
            throw new IllegalArgumentException("İmha kayıtları en az üç yıl (" + MIN_DISPOSAL_RECORD_DAYS
                    + " gün) saklanmalıdır.");
        }
    }
}
