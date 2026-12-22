package com.fynora.storage;

import static org.assertj.core.api.Assertions.assertThat;

import com.fynora.storage.ImageTypeDetector.ImageType;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class ImageTypeDetectorTest {

    @Test
    void detectsJpegFromMagicBytes() {
        byte[] jpeg = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10};
        assertThat(ImageTypeDetector.detect(jpeg)).isEqualTo(ImageType.JPEG);
    }

    @Test
    void detectsPngFromMagicBytes() {
        byte[] png = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00};
        assertThat(ImageTypeDetector.detect(png)).isEqualTo(ImageType.PNG);
    }

    @Test
    void detectsWebpFromMagicBytes() {
        byte[] webp = "RIFF____WEBP".getBytes(StandardCharsets.US_ASCII);
        assertThat(ImageTypeDetector.detect(webp)).isEqualTo(ImageType.WEBP);
    }

    @Test
    void rejectsDisguisedExecutableOrHtml() {
        byte[] fake = "MZ\u0090\u0000\u0003\u0000\u0000\u0000".getBytes(StandardCharsets.ISO_8859_1);
        assertThat(ImageTypeDetector.detect(fake)).isNull();
        assertThat(ImageTypeDetector.detect("<html>not an image</html>".getBytes(StandardCharsets.UTF_8))).isNull();
        assertThat(ImageTypeDetector.detect(new byte[0])).isNull();
        assertThat(ImageTypeDetector.detect(null)).isNull();
    }
}
