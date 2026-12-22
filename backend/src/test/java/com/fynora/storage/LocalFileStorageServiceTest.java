package com.fynora.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fynora.common.exception.ApiException;
import com.fynora.common.exception.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.unit.DataSize;

class LocalFileStorageServiceTest {

    @TempDir
    Path tempDir;

    private LocalFileStorageService storage;

    @BeforeEach
    void setUp() {
        storage = new LocalFileStorageService(new StorageProperties(tempDir, DataSize.ofMegabytes(5), 5));
        storage.init();
    }

    @Test
    void store_generatesRandomKeyOutsideOriginalName_andRoundTripsContent() {
        byte[] content = "image-bytes".getBytes(StandardCharsets.UTF_8);

        String key = storage.store(content, "jpg");

        assertThat(key).matches("\\d{4}/\\d{2}/[0-9a-f\\-]{36}\\.jpg");
        assertThat(Files.exists(tempDir.resolve(key))).isTrue();
        assertThat(storage.load(key)).isEqualTo(content);
    }

    @Test
    void store_producesUniqueKeysForSameContent() {
        byte[] content = {1, 2, 3};

        String first = storage.store(content, "png");
        String second = storage.store(content, "png");

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void delete_removesStoredFile_andIgnoresMissingFile() {
        String key = storage.store(new byte[]{1}, "webp");

        storage.delete(key);
        storage.delete(key);

        assertThat(Files.exists(tempDir.resolve(key))).isFalse();
    }

    @Test
    void load_missingKey_returnsNotFound() {
        assertThatThrownBy(() -> storage.load("2026/01/missing.jpg"))
                .isInstanceOf(ApiException.class)
                .extracting(ex -> ((ApiException) ex).getErrorCode())
                .isEqualTo(ErrorCode.RESOURCE_NOT_FOUND);
    }

    @Test
    void pathTraversalKey_isRejected() {
        assertThatThrownBy(() -> storage.load("../outside.jpg"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> storage.store(new byte[]{1}, "../exe"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
