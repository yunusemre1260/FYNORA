package com.fynora.mail;

/** E-posta gönderim kapısı. Sağlayıcı değişirse yalnızca uygulaması değişir. */
public interface EmailSender {

    /** Gönderim için gerekli ayarlar tanımlı mı? */
    boolean isConfigured();

    /** Gönderilemezse {@link IllegalStateException} fırlatır. */
    void send(String toEmail, String toName, String subject, String text, String html);
}
