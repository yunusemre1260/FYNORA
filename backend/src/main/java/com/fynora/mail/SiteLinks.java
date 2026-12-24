package com.fynora.mail;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** E-postalardaki bağlantıların adresi. Yalnızca ayardan gelir; istekteki Host başlığına güvenilmez. */
@Component
public class SiteLinks {

    private final String base;

    public SiteLinks(@Value("${fynora.mail.site-url:}") String siteUrl,
                     @Value("${fynora.cors.allowed-origins:http://localhost:5173}") String allowedOrigins) {
        String chosen = siteUrl.isBlank() ? allowedOrigins.split(",")[0] : siteUrl;
        this.base = chosen.trim().replaceAll("/+$", "");
    }

    /** @param path {@code /} ile başlayan site içi yol */
    public String to(String path) {
        return base + path;
    }
}
