package com.fynora.mail;

import java.time.Clock;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Sağlayıcının günlük 300 e-postalık ücretsiz hakkını paylaştırır. Buradaki toplam 240'tır; kalan 60
 * şifre yenilemeye ayrılır, böylece diğer e-postalar o yolu tıkayamaz.
 *
 * <p>Sayaçlar bellektedir; yeniden başlatmada sıfırlanır ve tek sunucu içindir.</p>
 */
@Component
public class MailQuota {

    public enum Kind {
        NOTIFICATION(150), VERIFICATION(60), SECURITY_ALERT(30);

        private final int perDay;

        Kind(int perDay) {
            this.perDay = perDay;
        }

        public int perDay() {
            return perDay;
        }
    }

    private static final Logger log = LoggerFactory.getLogger(MailQuota.class);

    private final Clock clock;
    private final Map<Kind, Integer> used = new EnumMap<>(Kind.class);
    private LocalDate day;

    @Autowired
    public MailQuota() {
        this(Clock.systemUTC());
    }

    public MailQuota(Clock clock) {
        this.clock = clock;
    }

    /** Bugün bu türden bir e-posta daha gönderilebiliyorsa hakkı kullanır. */
    public synchronized boolean tryUse(Kind kind) {
        LocalDate today = LocalDate.ofInstant(clock.instant(), clock.getZone());
        if (!today.equals(day)) {
            day = today;
            used.clear();
        }
        int count = used.getOrDefault(kind, 0);
        if (count >= kind.perDay()) {
            log.warn("Günlük e-posta sınırına ulaşıldı ({}: {}); e-posta atlandı.", kind, kind.perDay());
            return false;
        }
        used.put(kind, count + 1);
        return true;
    }
}
