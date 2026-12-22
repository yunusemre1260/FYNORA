package com.fynora.storage;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * Dosya depolama yapılandırması ({@code fynora.storage.*}).
 *
 * @param basePath            yerel depolama kök dizini (proje klasörü dışında tutulmalı; ortam değişkeniyle değiştirilebilir)
 * @param maxFileSize         tek bir fotoğraf için izin verilen en büyük boyut
 * @param maxPhotosPerReport  bir ilanda izin verilen en fazla fotoğraf sayısı
 */
@ConfigurationProperties(prefix = "fynora.storage")
public record StorageProperties(
        Path basePath,
        @DefaultValue("5MB") DataSize maxFileSize,
        @DefaultValue("5") int maxPhotosPerReport) {

    public StorageProperties {
        if (basePath == null) {
            throw new IllegalArgumentException("Depolama dizini (fynora.storage.base-path) tanımlı olmalıdır.");
        }
        if (basePath.toString().contains("${")) {
            // Çözülmemiş ortam değişkeni: canlıda kalıcı disk bağlanmamış demektir. Geçici diske yazmak yerine dur.
            throw new IllegalArgumentException("Kalıcı depolama yolu çözülemedi (" + basePath
                    + "). Railway Volume bağlayın veya FYNORA_STORAGE_PATH tanımlayın.");
        }
        if (maxFileSize == null || maxFileSize.toBytes() <= 0) {
            throw new IllegalArgumentException("fynora.storage.max-file-size pozitif olmalıdır.");
        }
        if (maxPhotosPerReport <= 0) {
            throw new IllegalArgumentException("fynora.storage.max-photos-per-report pozitif olmalıdır.");
        }
    }
}
