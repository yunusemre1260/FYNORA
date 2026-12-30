package com.fynora.security;

import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Giriş ve kayıt denemelerini sınırlar (şifre tahmini ve toplu hesap açmaya karşı).
 *
 * <ul>
 *   <li>Aynı adresten aynı hesaba: 15 dakikada 10 deneme.</li>
 *   <li>Aynı hesaba tüm adreslerden: 15 dakikada 50 deneme. Bilinçli olarak yüksektir; saldırganın
 *       birkaç denemeyle gerçek sahibini hesabından kilitlemesi istenmez.</li>
 *   <li>Aynı adresten tüm hesaplara: 15 dakikada 200 deneme (kampüste çok kişi tek IP paylaşır).</li>
 *   <li>Aynı adresten kayıt: saatte 100 hesap.</li>
 *   <li>Şifre yenileme e-postası: saatte aynı hesaba 5, aynı adresten 30. Kodla yenileme denemesi: adres başına 30.</li>
 * </ul>
 *
 * <p>Deneme, şifre kontrolünden önce sayılır; böylece eşzamanlı isteklerle sınır aşılamaz. Başarılı
 * giriş o hesabın sayaçlarını sıfırlar. Sayaçlar bellektedir: yeniden başlatmada sıfırlanır ve tek
 * sunucu içindir; birden fazla sunucuya geçilirse ortak bir depoya (ör. Redis) taşınmalıdır.</p>
 */
@Component
public class AuthRateLimiter {

    static final int MAX_PER_ACCOUNT_AND_IP = 10;
    static final int MAX_PER_ACCOUNT = 50;
    static final int MAX_PER_IP = 200;
    static final int MAX_REGISTRATIONS_PER_IP = 100;
    static final int MAX_RESETS_PER_ACCOUNT = 5;
    static final int MAX_VERIFICATION_MAILS = 3;
    static final int MAX_RESETS_PER_IP = 30;
    static final int MAX_DATA_EXPORTS = 5;
    static final int MAX_HANDOVER_CODES = 5;
    static final Duration LOGIN_WINDOW = Duration.ofMinutes(15);
    static final Duration REGISTER_WINDOW = Duration.ofHours(1);
    /** Belleğin sınırsız büyümemesi için bu sayıda anahtarda süresi dolanlar temizlenir. */
    static final int CLEANUP_THRESHOLD = 10_000;

    private record Counter(int count, long expiresAt) {
    }

    private final Clock clock;
    private final Map<String, Counter> counters = new HashMap<>();
    private long nextCleanupAt;

    @Autowired
    public AuthRateLimiter() {
        this(Clock.systemUTC());
    }

    AuthRateLimiter(Clock clock) {
        this.clock = clock;
    }

    /** Giriş denemesini sayar; sınır aşıldıysa 429 fırlatır. */
    public synchronized void checkLogin(String email, String ip) {
        String account = normalize(email);
        hit("pair:" + ip + "|" + account, MAX_PER_ACCOUNT_AND_IP, LOGIN_WINDOW);
        hit("account:" + account, MAX_PER_ACCOUNT, LOGIN_WINDOW);
        hit("ip:" + ip, MAX_PER_IP, LOGIN_WINDOW);
    }

    /** Başarılı girişten sonra hesabın sayaçlarını sıfırlar. */
    public synchronized void loginSucceeded(String email, String ip) {
        String account = normalize(email);
        counters.remove("pair:" + ip + "|" + account);
        counters.remove("account:" + account);
    }

    /** Kayıt denemesini sayar; sınır aşıldıysa 429 fırlatır. */
    public synchronized void checkRegistration(String ip) {
        hit("register:" + ip, MAX_REGISTRATIONS_PER_IP, REGISTER_WINDOW);
    }

    /** Şifre yenileme e-postası isteğini sayar. Hesap var mı yok mu ayrımı yapılmaz. */
    public synchronized void checkPasswordReset(String email, String ip) {
        hit("reset-ip:" + ip, MAX_RESETS_PER_IP, REGISTER_WINDOW);
        hit("reset:" + normalize(email), MAX_RESETS_PER_ACCOUNT, REGISTER_WINDOW);
    }

    /** E-postadaki kodla şifre belirleme denemesini sayar. */
    public synchronized void checkPasswordResetConfirm(String ip) {
        hit("reset-confirm:" + ip, MAX_RESETS_PER_IP, REGISTER_WINDOW);
    }

    /** Doğrulama e-postasını yeniden isteme: kullanıcı başına saatte 3. */
    public synchronized void checkVerificationMail(Long userId) {
        hit("verify-mail:" + userId, MAX_VERIFICATION_MAILS, REGISTER_WINDOW);
    }

    /** E-posta doğrulama denemesi; kampüste çok kişi tek IP paylaştığı için sınır giriş sınırıyla aynıdır. */
    public synchronized void checkEmailVerification(String ip) {
        hit("verify:" + ip, MAX_PER_IP, LOGIN_WINDOW);
    }

    /** Kişisel veri dökümü: kullanıcı başına saatte 5. */
    public synchronized void checkDataExport(Long userId) {
        hit("export:" + userId, MAX_DATA_EXPORTS, REGISTER_WINDOW);
    }

    /** Teslim kodu denemesi: talep başına 15 dakikada 5. */
    public synchronized void checkHandoverCode(Long claimId) {
        hit("handover-code:" + claimId, MAX_HANDOVER_CODES, LOGIN_WINDOW);
    }

    private void hit(String key, int limit, Duration window) {
        long now = clock.millis();
        cleanup(now);
        Counter current = counters.get(key);
        if (current == null || current.expiresAt() <= now) {
            counters.put(key, new Counter(1, now + window.toMillis()));
            return;
        }
        if (current.count() >= limit) {
            long minutes = Math.max(1, (current.expiresAt() - now + 59_999) / 60_000);
            throw new ApiException(ErrorCode.TOO_MANY_REQUESTS,
                    "Çok fazla deneme yapıldı. Lütfen " + minutes + " dakika sonra tekrar deneyin.");
        }
        counters.put(key, new Counter(current.count() + 1, current.expiresAt()));
    }

    private void cleanup(long now) {
        if (counters.size() >= CLEANUP_THRESHOLD && now >= nextCleanupAt) {
            counters.values().removeIf(counter -> counter.expiresAt() <= now);
            nextCleanupAt = now + 60_000;
        }
    }

    private static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}
