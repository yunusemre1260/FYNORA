package com.fynora.storage;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

/** Depolama anahtarı üretir: {@code yyyy/MM/<uuid>.<uzantı>}. Kullanıcının dosya adı hiç kullanılmaz. */
final class StorageKeys {

    private static final DateTimeFormatter PATH_DATE = DateTimeFormatter.ofPattern("yyyy/MM");

    private StorageKeys() {
    }

    static String create(String extension) {
        if (extension == null || !extension.matches("[a-zA-Z0-9]{1,10}")) {
            throw new IllegalArgumentException("Geçersiz dosya uzantısı.");
        }
        return LocalDate.now().format(PATH_DATE) + "/" + UUID.randomUUID() + "." + extension.toLowerCase(Locale.ROOT);
    }
}
