package com.fynora.mail;

import org.springframework.web.util.HtmlUtils;

/** Tüm FYNORA e-postalarının ortak görünümü. Metinler HTML'e karşı kaçışlanır. */
public final class EmailLayout {

    private EmailLayout() {
    }

    public static String html(String title, String name, String message, String button, String link, String footer) {
        return """
                <div style="font-family:Arial,sans-serif;max-width:480px;margin:auto;color:#1f2933;line-height:1.6">
                <h2>%1$s</h2>
                <p>Merhaba %2$s,</p>
                <p>%3$s</p>
                <p><a href="%5$s" style="display:inline-block;background:#0f766e;color:#ffffff;padding:12px 22px;border-radius:10px;text-decoration:none;font-weight:bold">%4$s</a></p>
                <p style="font-size:13px">Düğme çalışmazsa bu adresi tarayıcına yapıştır:<br>%5$s</p>
                <p style="font-size:13px">%6$s</p>
                </div>
                """.formatted(escape(title), escape(name), escape(message), escape(button), escape(link), escape(footer));
    }

    public static String text(String name, String message, String link, String footer) {
        return "Merhaba " + name + ",\n\n" + message + "\n\n" + link + "\n\n" + footer + "\n\nFYNORA";
    }

    private static String escape(String value) {
        return HtmlUtils.htmlEscape(value, "UTF-8");
    }
}
