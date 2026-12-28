package com.fynora.mail;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/**
 * Brevo'nun HTTPS API'si ile e-posta gönderir. Railway ücretsiz planlarda SMTP'yi kapattığı için SMTP
 * kullanılmaz. Anahtar yalnızca {@code BREVO_API_KEY} ortam değişkeninden okunur ve loglanmaz.
 */
@Component
public class BrevoEmailSender implements EmailSender {

    private static final Pattern ERROR_CODE = Pattern.compile("\"code\"\\s*:\\s*\"([A-Za-z_-]{1,60})\"");
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();
    private final ObjectMapper objectMapper;
    private final String apiKey;
    private final String fromEmail;
    private final URI endpoint;

    public BrevoEmailSender(ObjectMapper objectMapper,
                            @Value("${fynora.mail.brevo-api-key:}") String apiKey,
                            @Value("${fynora.mail.from:}") String fromEmail,
                            @Value("${fynora.mail.brevo-url:https://api.brevo.com/v3/smtp/email}") String endpoint) {
        this.objectMapper = objectMapper;
        this.apiKey = apiKey.trim();
        this.fromEmail = fromEmail.trim();
        this.endpoint = URI.create(endpoint);
    }

    @Override
    public boolean isConfigured() {
        return !apiKey.isEmpty() && !fromEmail.isEmpty();
    }

    @Override
    public void send(String toEmail, String toName, String subject, String text, String html) {
        String body = objectMapper.writeValueAsString(Map.of(
                "sender", Map.of("name", "FYNORA", "email", fromEmail),
                "to", List.of(Map.of("email", toEmail, "name", toName)),
                "subject", subject,
                "textContent", text,
                "htmlContent", html));
        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .timeout(TIMEOUT)
                .header("api-key", apiKey)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                .build();
        try {
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                throw new IllegalStateException("Brevo HTTP " + response.statusCode() + errorCode(response.body()));
            }
        } catch (IOException e) {
            throw new IllegalStateException("Brevo'ya ulaşılamadı.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("E-posta gönderimi kesildi.", e);
        }
    }

    /** Yanıtın tamamı alıcının adresini içerebilir ve loga düşer; yalnızca hata kodu alınır. */
    private static String errorCode(String body) {
        Matcher matcher = ERROR_CODE.matcher(body == null ? "" : body);
        return matcher.find() ? ": " + matcher.group(1) : "";
    }
}
