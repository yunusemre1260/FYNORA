package com.fynora.user.service;

import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import com.fynora.mail.EmailLayout;
import com.fynora.mail.EmailSender;
import com.fynora.mail.SiteLinks;
import com.fynora.user.dto.PasswordResetConfirmRequest;
import com.fynora.user.entity.PasswordResetToken;
import com.fynora.user.entity.User;
import com.fynora.user.repository.PasswordResetTokenRepository;
import com.fynora.user.repository.UserRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * "Şifremi unuttum" akışı.
 *
 * <ul>
 *   <li>Hesabın var olup olmadığı ne yanıttan ne de yanıt süresinden anlaşılır: asıl iş arka planda yapılır.</li>
 *   <li>Kod 256 bit rastgeledir, 2 dakika geçerlidir, tek kullanımlıktır ve yalnızca özeti saklanır.</li>
 *   <li>Bağlantı adresi ayardan gelir; istekteki Host başlığına güvenilmez. Kod adresin {@code #} kısmındadır,
 *       bu yüzden sunucu loglarına düşmez.</li>
 *   <li>Şifre yenilenince daha önce açılmış oturumlar geçersiz olur.</li>
 * </ul>
 */
@Service
public class PasswordResetService {

    static final Duration VALIDITY = Duration.ofMinutes(2);
    static final String INVALID_LINK = "Bu bağlantı geçersiz veya süresi dolmuş. Yeni bir bağlantı isteyin.";
    private static final int MAX_PASSWORD_BYTES = 72;

    private static final Logger log = LoggerFactory.getLogger(PasswordResetService.class);

    private final UserRepository userRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailSender emailSender;
    private final TransactionTemplate transaction;
    private final SiteLinks siteLinks;
    private final ApplicationEventPublisher events;
    private final Executor executor;
    private final SecureRandom random = new SecureRandom();

    @Autowired
    public PasswordResetService(UserRepository userRepository, PasswordResetTokenRepository tokenRepository,
                                PasswordEncoder passwordEncoder, EmailSender emailSender,
                                PlatformTransactionManager transactionManager, SiteLinks siteLinks,
                                ApplicationEventPublisher events) {
        this(userRepository, tokenRepository, passwordEncoder, emailSender, transactionManager,
                siteLinks, events, backgroundExecutor());
    }

    PasswordResetService(UserRepository userRepository, PasswordResetTokenRepository tokenRepository,
                         PasswordEncoder passwordEncoder, EmailSender emailSender,
                         PlatformTransactionManager transactionManager, SiteLinks siteLinks,
                         ApplicationEventPublisher events, Executor executor) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailSender = emailSender;
        this.transaction = new TransactionTemplate(transactionManager);
        this.siteLinks = siteLinks;
        this.events = events;
        this.executor = executor;
    }

    private static Executor backgroundExecutor() {
        ThreadPoolExecutor pool = new ThreadPoolExecutor(2, 2, 30, TimeUnit.SECONDS, new ArrayBlockingQueue<>(200),
                runnable -> {
                    Thread thread = new Thread(runnable, "password-reset-mail");
                    thread.setDaemon(true);
                    return thread;
                });
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }

    /** Hesap varsa bağlantıyı e-postayla yollar. Hesap yoksa da aynı şekilde sessizce döner. */
    public void requestReset(String email) {
        if (!emailSender.isConfigured()) {
            throw unavailable();
        }
        String normalized = email.trim().toLowerCase(Locale.ROOT);
        try {
            executor.execute(() -> createAndSend(normalized));
        } catch (RejectedExecutionException e) {
            throw unavailable();
        }
    }

    private void createAndSend(String email) {
        try {
            User user = userRepository.findByEmail(email).orElse(null);
            if (user == null || user.getStatus() != User.UserStatus.ACTIVE) {
                return;
            }
            String token = newToken();
            Instant now = Instant.now();
            transaction.executeWithoutResult(status -> {
                tokenRepository.deleteForUserAndExpired(user.getId(), now);
                tokenRepository.save(new PasswordResetToken(user.getId(), hash(token), now.plus(VALIDITY)));
            });
            sendMail(user, siteLinks.to("/sifre-yenile#kod=" + token));
        } catch (RuntimeException e) {
            // Kod ve e-posta adresi loglanmaz.
            log.error("Şifre yenileme e-postası gönderilemedi: {}", e.getMessage());
        }
    }

    @Transactional
    public void confirmReset(PasswordResetConfirmRequest request) {
        if (request.newPassword().getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw ApiException.badRequest("Yeni şifre çok uzun; daha kısa bir şifre seçin.");
        }
        String hash = hash(request.token());
        Instant now = Instant.now();
        Long userId = tokenRepository.findByTokenHash(hash).map(PasswordResetToken::getUserId).orElse(null);
        if (userId == null || tokenRepository.consume(hash, now) != 1) {
            throw ApiException.badRequest(INVALID_LINK);
        }
        User user = userRepository.findById(userId)
                .filter(found -> found.getStatus() == User.UserStatus.ACTIVE)
                .orElseThrow(() -> ApiException.badRequest(INVALID_LINK));
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.endExistingSessions();
        // Bağlantı e-postaya geldiği için adresin sahibi olduğu da kanıtlanmıştır.
        user.markEmailVerified();
        userRepository.save(user);
        events.publishEvent(new PasswordChangedEvent(userId));
    }

    private void sendMail(User user, String link) {
        String message = "FYNORA hesabın için şifre yenileme isteği aldık. Yeni şifreni belirlemek için bağlantıyı aç.";
        String footer = "Bağlantı 2 dakika geçerlidir ve bir kez kullanılabilir. "
                + "Bu isteği sen yapmadıysan bu e-postayı yok say; şifren değişmez.";
        String text = EmailLayout.text(user.getFullName(), message, link, footer);
        String html = EmailLayout.html("Şifreni yenile", user.getFullName(), message, "Yeni şifre belirle", link, footer);
        emailSender.send(user.getEmail(), user.getFullName(), "FYNORA şifre yenileme", text, html);
    }

    private String newToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String hash(String token) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static ApiException unavailable() {
        return new ApiException(ErrorCode.SERVICE_UNAVAILABLE,
                "Şifre yenileme e-postası şu an gönderilemiyor. Lütfen daha sonra tekrar deneyin.");
    }
}
