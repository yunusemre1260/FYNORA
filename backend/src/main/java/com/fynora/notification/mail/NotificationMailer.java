package com.fynora.notification.mail;

import com.fynora.mail.EmailLayout;
import com.fynora.mail.EmailSender;
import com.fynora.mail.MailQuota;
import com.fynora.mail.SiteLinks;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Seçilmiş bildirimleri e-postayla da gönderir.
 *
 * <ul>
 *   <li>Yalnızca iş işlemi kesinleşince (commit) çalışır; geri alınan işlem için e-posta gitmez.</li>
 *   <li>Arka planda gönderir; e-posta hatası talep, ilan veya eşleştirme işlemini etkilemez.</li>
 *   <li>Yalnızca doğrulanmış adrese gider; böylece başkasının e-postasıyla açılan hesap o kişiyi rahatsız edemez.</li>
 *   <li>Kapatmış veya askıya alınmış kullanıcıya gönderilmez.</li>
 *   <li>Günlük sayı {@link MailQuota} ile, eşleşme e-postası kişi başına saatte bir ile sınırlıdır. Site içi
 *       bildirim her durumda oluşur.</li>
 * </ul>
 *
 * <p>Sayaçlar bellektedir; yeniden başlatmada sıfırlanır ve tek sunucu içindir.</p>
 */
@Component
public class NotificationMailer {

    static final Duration THROTTLE = Duration.ofHours(1);
    static final String FOOTER = "Bu e-postaları almak istemiyorsan FYNORA'da Profil sayfasından kapatabilirsin.";

    private static final Logger log = LoggerFactory.getLogger(NotificationMailer.class);

    private final UserRepository userRepository;
    private final EmailSender emailSender;
    private final SiteLinks siteLinks;
    private final MailQuota quota;
    private final Executor executor;
    private final Clock clock;

    private final Map<Long, Instant> lastThrottled = new HashMap<>();

    @Autowired
    public NotificationMailer(UserRepository userRepository, EmailSender emailSender, SiteLinks siteLinks,
                              MailQuota quota) {
        this(userRepository, emailSender, siteLinks, quota, backgroundExecutor(), Clock.systemUTC());
    }

    NotificationMailer(UserRepository userRepository, EmailSender emailSender, SiteLinks siteLinks,
                       MailQuota quota, Executor executor, Clock clock) {
        this.userRepository = userRepository;
        this.emailSender = emailSender;
        this.siteLinks = siteLinks;
        this.quota = quota;
        this.executor = executor;
        this.clock = clock;
    }

    private static Executor backgroundExecutor() {
        ThreadPoolExecutor pool = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS, new ArrayBlockingQueue<>(500),
                runnable -> {
                    Thread thread = new Thread(runnable, "notification-mail");
                    thread.setDaemon(true);
                    return thread;
                });
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onNotification(NotificationMailEvent event) {
        if (!emailSender.isConfigured()) {
            return;
        }
        try {
            executor.execute(() -> send(event));
        } catch (RejectedExecutionException e) {
            log.warn("Bildirim e-postası kuyruğu dolu; e-posta atlandı.");
        }
    }

    private void send(NotificationMailEvent event) {
        try {
            User user = userRepository.findById(event.recipientId()).orElse(null);
            if (user == null || user.getStatus() != User.UserStatus.ACTIVE || !user.isEmailVerified()
                    || !user.isEmailNotificationsEnabled() || !reserve(event)) {
                return;
            }
            String link = siteLinks.to(event.path());
            emailSender.send(user.getEmail(), user.getFullName(), "FYNORA: " + event.title(),
                    EmailLayout.text(user.getFullName(), event.content(), link, FOOTER),
                    EmailLayout.html(event.title(), user.getFullName(), event.content(), "FYNORA'da aç", link, FOOTER));
        } catch (RuntimeException e) {
            // E-posta adresi loglanmaz.
            log.error("Bildirim e-postası gönderilemedi: {}", e.getMessage());
        }
    }

    private synchronized boolean reserve(NotificationMailEvent event) {
        Instant now = clock.instant();
        lastThrottled.values().removeIf(sentAt -> !sentAt.plus(THROTTLE).isAfter(now));
        if (event.throttled() && lastThrottled.containsKey(event.recipientId())) {
            return false;
        }
        if (!quota.tryUse(MailQuota.Kind.NOTIFICATION)) {
            return false;
        }
        if (event.throttled()) {
            lastThrottled.put(event.recipientId(), now);
        }
        return true;
    }
}
