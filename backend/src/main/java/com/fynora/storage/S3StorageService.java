package com.fynora.storage;

import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Fotoğrafları S3 uyumlu depoda (Railway Bucket) tutan {@link StorageService}. Depo dışarıya kapalıdır;
 * dosyalar yalnızca yetki denetiminden geçen backend uçlarından okunur.
 */
public class S3StorageService implements StorageService {

    private static final Logger log = LoggerFactory.getLogger(S3StorageService.class);

    private final S3Client client;

    public S3StorageService(S3Client client) {
        this.client = client;
    }

    @Override
    public String store(byte[] content, String extension) {
        String key = StorageKeys.create(extension);
        call(() -> {
            client.put(key, content);
            return null;
        });
        return key;
    }

    @Override
    public byte[] load(String key) {
        byte[] content = call(() -> client.get(key));
        if (content == null) {
            throw ApiException.notFound("Fotoğraf dosyası bulunamadı.");
        }
        return content;
    }

    @Override
    public void delete(String key) {
        tryDelete(key);
    }

    @Override
    public boolean tryDelete(String key) {
        try {
            client.delete(key);
            return true;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("Depolama dosyası silinemedi: {}", key, e);
            return false;
        }
    }

    private static <T> T call(Supplier<T> action) {
        try {
            return action.get();
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (RuntimeException e) {
            log.error("Dosya deposu hatası", e);
            throw new ApiException(ErrorCode.SERVICE_UNAVAILABLE,
                    "Fotoğraf deposuna şu anda ulaşılamıyor. Lütfen biraz sonra tekrar deneyin.", e);
        }
    }
}
