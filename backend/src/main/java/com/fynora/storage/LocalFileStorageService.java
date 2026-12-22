package com.fynora.storage;

import com.fynora.common.exception.ApiException;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Yerel dosya sistemi tabanlı {@link StorageService} implementasyonu.
 *
 * <ul>
 *   <li>Kök dizin yapılandırmadan gelir; proje klasörü içine yazılmaz.</li>
 *   <li>Anahtar {@code yyyy/MM/<uuid>.<uzantı>} biçimindedir; kullanıcı dosya adı hiç kullanılmaz.</li>
 *   <li>Her yol çözümlemesinde hedefin kök dizin içinde kaldığı doğrulanır (path traversal koruması).</li>
 * </ul>
 */
@Service
public class LocalFileStorageService implements StorageService {

    private static final Logger log = LoggerFactory.getLogger(LocalFileStorageService.class);
    private static final DateTimeFormatter PATH_DATE = DateTimeFormatter.ofPattern("yyyy/MM");

    private final Path baseDir;

    public LocalFileStorageService(StorageProperties properties) {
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
        String key = LocalDate.now().format(PATH_DATE) + "/" + UUID.randomUUID() + "." + sanitizeExtension(extension);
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
        Path target = resolveWithinBase(key);
        try {
            Files.deleteIfExists(target);
        } catch (IOException e) {
            log.warn("Depolama dosyası silinemedi: {}", key, e);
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

    private static String sanitizeExtension(String extension) {
        if (extension == null || !extension.matches("[a-zA-Z0-9]{1,10}")) {
            throw new IllegalArgumentException("Geçersiz dosya uzantısı.");
        }
        return extension.toLowerCase();
    }
}
