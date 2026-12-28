package com.fynora.storage;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * S3 uyumlu dosya deposu ayarları ({@code fynora.storage.s3.*}). Hepsi boşsa yerel disk kullanılır;
 * yarım bırakılmışsa uygulama başlamaz (fotoğraflar fark edilmeden yanlış yere yazılmasın).
 */
@ConfigurationProperties(prefix = "fynora.storage.s3")
public record S3StorageProperties(
        @DefaultValue("") String endpoint,
        @DefaultValue("auto") String region,
        @DefaultValue("") String bucket,
        @DefaultValue("") String accessKeyId,
        @DefaultValue("") String secretAccessKey,
        @DefaultValue("false") boolean pathStyle) {

    public S3StorageProperties {
        boolean any = !endpoint.isBlank() || !bucket.isBlank() || !accessKeyId.isBlank() || !secretAccessKey.isBlank();
        boolean all = !endpoint.isBlank() && !bucket.isBlank() && !accessKeyId.isBlank() && !secretAccessKey.isBlank();
        if (any && !all) {
            throw new IllegalArgumentException("Dosya deposu ayarları eksik: FYNORA_S3_ENDPOINT, FYNORA_S3_BUCKET, "
                    + "FYNORA_S3_ACCESS_KEY_ID ve FYNORA_S3_SECRET_ACCESS_KEY birlikte tanımlanmalıdır.");
        }
    }

    public boolean isConfigured() {
        return !bucket.isBlank();
    }

    /** Gizli anahtar loglara düşmesin. */
    @Override
    public String toString() {
        return "S3StorageProperties[endpoint=" + endpoint + ", bucket=" + bucket + "]";
    }
}
