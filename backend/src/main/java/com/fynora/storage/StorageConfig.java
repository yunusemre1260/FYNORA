package com.fynora.storage;

import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Fotoğrafların nerede tutulacağını seçer: S3 ayarları varsa dosya deposu, yoksa yerel disk.
 */
@Configuration
@EnableConfigurationProperties({StorageProperties.class, S3StorageProperties.class})
public class StorageConfig {

    private static final Logger log = LoggerFactory.getLogger(StorageConfig.class);
    /** İstek sırasında veritabanı bağlantısı da tutulur; depo yavaşsa sistemi kilitlemesin. */
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);

    @Bean
    StorageService storageService(StorageProperties properties, S3StorageProperties s3) {
        if (!s3.isConfigured()) {
            return new LocalFileStorageService(properties);
        }
        log.info("Fotoğraflar dosya deposunda tutuluyor: {}", s3.bucket());
        return new S3StorageService(new S3Client(s3.endpoint(), s3.region(), s3.bucket(), s3.accessKeyId(),
                s3.secretAccessKey(), s3.pathStyle(), REQUEST_TIMEOUT, Clock.systemUTC()));
    }
}
