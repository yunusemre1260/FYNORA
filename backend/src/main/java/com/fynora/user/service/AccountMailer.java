package com.fynora.user.service;

import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.fynora.mail.EmailLayout;
import com.fynora.mail.EmailSender;
import com.fynora.mail.MailQuota;
import com.fynora.mail.SiteLinks;
import com.fynora.user.entity.User;
import com.fynora.user.repository.UserRepository;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Hesap güvenliği e-postaları: adres doğrulama ve "şifren değişti" uyarısı. Bildirim tercihinden etkilenmez.
 * İşlem kesinleştikten sonra arka planda gönderilir; gönderim hatası kaydı veya şifre değişikliğini bozmaz.
 */
@Component
public class AccountMailer {

    private static final Logger log = LoggerFactory.getLogger(AccountMailer.class);

    private final UserRepository userRepository;
    private final EmailVerificationService verificationService;
    private final EmailSender emailSender;
    private final SiteLinks siteLinks;
    private final MailQuota quota;
    private final Executor executor;

    @Autowired
    public AccountMailer(UserRepository userRepository, EmailVerificationService verificationService,
                         EmailSender emailSender, SiteLinks siteLinks, MailQuota quota) {
        this(userRepository, verificationService, emailSender, siteLinks, quota, backgroundExecutor());
    }

    AccountMailer(UserRepository userRepository, EmailVerificationService verificationService,
                  EmailSender emailSender, SiteLinks siteLinks, MailQuota quota, Executor executor) {
        this.userRepository = userRepository;
        this.verificationService = verificationService;
        this.emailSender = emailSender;
        this.siteLinks = siteLinks;
        this.quota = quota;
        this.executor = executor;
    }

    private static Executor backgroundExecutor() {
        ThreadPoolExecutor pool = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS, new ArrayBlockingQueue<>(200),
                runnable -> {
                    Thread thread = new Thread(runnable, "account-mail");
                    thread.setDaemon(true);
                    return thread;
                });
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRegistered(UserRegisteredEvent event) {
        if (emailSender.isConfigured()) {
            enqueue(event.userId(), this::sendVerification);
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPasswordChanged(PasswordChangedEvent event) {
        if (emailSender.isConfigured()) {
            enqueue(event.userId(), this::sendPasswordAlert);
        }
    }

    /** Kullanıcının isteğiyle doğrulama e-postasını yeniden yollar. */
    public void requestVerification(User user) {
        if (user.isEmailVerified()) {
            throw ApiException.conflict("E-posta adresiniz zaten doğrulanmış.");
        }
        if (!emailSender.isConfigured() || !enqueue(user.getId(), this::sendVerification)) {
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE,
                    "Doğrulama e-postası şu an gönderilemiyor. Lütfen daha sonra tekrar deneyin.");
        }
    }

    private boolean enqueue(Long userId, Consumer<User> mail) {
        try {
            executor.execute(() -> {
                try {
                    userRepository.findById(userId)
                            .filter(user -> user.getStatus() == User.UserStatus.ACTIVE)
                            .ifPresent(mail);
                } catch (RuntimeException e) {
                    // E-posta adresi ve kod loglanmaz.
                    log.error("Hesap e-postası gönderilemedi: {}", e.getMessage());
                }
            });
            return true;
        } catch (RejectedExecutionException e) {
            log.warn("Hesap e-postası kuyruğu dolu; e-posta atlandı.");
            return false;
        }
    }

    private void sendVerification(User user) {
        if (user.isEmailVerified() || !quota.tryUse(MailQuota.Kind.VERIFICATION)) {
            return;
        }
        send(user, "E-postanı doğrula", "Bu adresle bir FYNORA hesabı açıldı. Bildirimleri e-postayla alabilmek için "
                        + "adresin sana ait olduğunu doğrula.", "E-postamı doğrula",
                siteLinks.to("/e-posta-dogrula#kod=" + verificationService.createToken(user)),
                "Bağlantı 24 saat geçerlidir. Bu hesabı sen açmadıysan bu e-postayı yok say; sana bildirim gönderilmez.");
    }

    private void sendPasswordAlert(User user) {
        if (!user.isEmailVerified() || !quota.tryUse(MailQuota.Kind.SECURITY_ALERT)) {
            return;
        }
        send(user, "Şifren değişti", "FYNORA hesabının şifresi az önce değiştirildi ve açık olan diğer oturumlar "
                        + "kapatıldı. Bunu sen yaptıysan bir şey yapmana gerek yok.", "Ben yapmadım, şifremi yenile",
                siteLinks.to("/sifremi-unuttum"),
                "Bu bir güvenlik uyarısıdır ve bildirim ayarından etkilenmez.");
    }

    private void send(User user, String title, String message, String button, String link, String footer) {
        emailSender.send(user.getEmail(), user.getFullName(), "FYNORA: " + title,
                EmailLayout.text(user.getFullName(), message, link, footer),
                EmailLayout.html(title, user.getFullName(), message, button, link, footer));
    }
}
