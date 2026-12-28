package com.fynora.storage;

import com.fynora.common.exception.ApiException;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Yerel dosya sistemi tabanlı {@link StorageService} implementasyonu.
 *
 * <ul>
 *   <li>Kök dizin yapılandırmadan gelir; proje klasörü içine yazılmaz.</li>
 *   <li>Anahtar {@code yyyy/MM/<uuid>.<uzantı>} biçimindedir; kullanıcı dosya adı hiç kullanılmaz.</li>
 *   <li>Her yol çözümlemesinde hedefin kök dizin içinde kaldığı doğrulanır (path traversal koruması).</li>
 * </ul>
 */
public class LocalFileStorageService implements StorageService {

    private static final Logger log = LoggerFactory.getLogger(LocalFileStorageService.class);

    private final Path baseDir;

    public LocalFileStorageService(StorageProperties properties) {
        if (properties.basePath().toString().contains("${")) {
            // Çözülmemiş ortam değişkeni: canlıda ne dosya deposu ne kalıcı disk var. Geçici diske yazmak yerine dur.
            throw new IllegalArgumentException("Fotoğraflar için kalıcı yer bulunamadı (" + properties.basePath()
                    + "). FYNORA_S3_* değişkenlerini (Railway Bucket) veya FYNORA_STORAGE_PATH tanımlayın.");
        }
        this.baseDir = properties.basePath().toAbsolutePath().normalize();
    }

    @PostConstruct
    void init() {
        try {
            Files.createDirectories(baseDir);
            log.info("Yerel fotoğraf depolama dizini hazır: {}", baseDir);
        } catch (IOException e) {
            throw new UncheckedIOException("Depolama dizini oluşturulamadı: " + baseDir, e);
        }
    }

    @Override
    public String store(byte[] content, String extension) {
        String key = StorageKeys.create(extension);
        Path target = resolveWithinBase(key);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, content);
        } catch (IOException e) {
            throw new UncheckedIOException("Dosya depolanamadı.", e);
        }
        return key;
    }

    @Override
    public byte[] load(String key) {
        Path target = resolveWithinBase(key);
        if (!Files.isRegularFile(target)) {
            throw ApiException.notFound("Fotoğraf dosyası bulunamadı.");
        }
        try {
            return Files.readAllBytes(target);
        } catch (IOException e) {
            throw new UncheckedIOException("Dosya okunamadı.", e);
        }
    }

    @Override
    public void delete(String key) {
        tryDelete(key);
    }

    @Override
    public boolean tryDelete(String key) {
        Path target = resolveWithinBase(key);
        try {
            Files.deleteIfExists(target);
            return true;
        } catch (IOException e) {
            log.warn("Depolama dosyası silinemedi: {}", key, e);
            return false;
        }
    }

    private Path resolveWithinBase(String key) {
        if (key == null || key.isBlank() || key.contains("..")) {
            throw new IllegalArgumentException("Geçersiz depolama anahtarı.");
        }
        Path resolved = baseDir.resolve(key).normalize();
        if (!resolved.startsWith(baseDir)) {
            throw new IllegalArgumentException("Depolama anahtarı kök dizin dışına çıkıyor.");
        }
        return resolved;
    }
}
