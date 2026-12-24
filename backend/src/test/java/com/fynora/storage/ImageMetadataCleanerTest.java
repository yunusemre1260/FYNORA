package com.fynora.storage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fynora.storage.ImageTypeDetector.ImageType;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class ImageMetadataCleanerTest {

    private static final String SECRET = "GPS-36.9177N-34.8928E";

    @Test
    void jpeg_removesExifAndComment_keepsOrientationAndPixels() throws IOException {
        byte[] original = image("jpg");
        byte[] tagged = insert(original, 2, concat(exif(6), segment(0xFE, SECRET.getBytes(StandardCharsets.US_ASCII))));

        byte[] cleaned = ImageMetadataCleaner.clean(concat(tagged, SECRET.getBytes(StandardCharsets.US_ASCII)),
                ImageType.JPEG);

        String text = new String(cleaned, StandardCharsets.ISO_8859_1);
        assertThat(text).doesNotContain("GPS").contains("Exif");
        assertThat(cleaned[2 + 4 + 6 + 8 + 2 + 9]).isEqualTo((byte) 6);
        assertSamePixels(cleaned, original);
        assertThat(ImageMetadataCleaner.clean(cleaned, ImageType.JPEG)).isEqualTo(cleaned);
    }

    @Test
    void jpeg_withoutMetadata_isUnchanged() throws IOException {
        byte[] original = image("jpg");
        assertThat(ImageMetadataCleaner.clean(original, ImageType.JPEG)).isEqualTo(original);
    }

    @Test
    void png_removesTextChunk_keepsPixels() throws IOException {
        byte[] original = image("png");
        byte[] tagged = insert(original, 33, pngChunk("tEXt", SECRET));

        byte[] cleaned = ImageMetadataCleaner.clean(tagged, ImageType.PNG);

        assertThat(cleaned).isEqualTo(original);
    }

    @Test
    void webp_removesExifChunkAndFixesHeader() {
        byte[] file = "RIFF____WEBPVP8X\n\0\0\0\u000c123456789EXIF\u0004\0\0\0GPS!VP8 \u0002\0\0\0ab"
                .getBytes(StandardCharsets.ISO_8859_1);
        ByteBuffer.wrap(file).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(4, file.length - 8);

        byte[] cleaned = ImageMetadataCleaner.clean(file, ImageType.WEBP);

        assertThat(new String(cleaned, StandardCharsets.ISO_8859_1)).doesNotContain("GPS").contains("VP8 ");
        assertThat(cleaned[20]).isZero();
        assertThat(ByteBuffer.wrap(cleaned).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(4))
                .isEqualTo(cleaned.length - 8);
    }

    @Test
    void truncatedFiles_areRejected() throws IOException {
        for (ImageType type : new ImageType[]{ImageType.JPEG, ImageType.PNG}) {
            byte[] original = image(type.extension());
            byte[] half = Arrays.copyOf(original, original.length / 2);
            assertThatThrownBy(() -> ImageMetadataCleaner.clean(half, type))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> ImageMetadataCleaner.clean("RIFF____WEBP".getBytes(StandardCharsets.US_ASCII),
                ImageType.WEBP)).isInstanceOf(IllegalArgumentException.class);
    }

    private static byte[] image(String format) throws IOException {
        BufferedImage image = new BufferedImage(40, 30, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < 1200; i++) {
            image.setRGB(i % 40, i / 40, i * 7919);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, format, out);
        return out.toByteArray();
    }

    private static void assertSamePixels(byte[] actual, byte[] expected) throws IOException {
        BufferedImage a = ImageIO.read(new ByteArrayInputStream(actual));
        BufferedImage b = ImageIO.read(new ByteArrayInputStream(expected));
        assertThat(a.getRGB(0, 0, 40, 30, null, 0, 40)).isEqualTo(b.getRGB(0, 0, 40, 30, null, 0, 40));
    }

    private static byte[] exif(int orientation) {
        byte[] body = concat("Exif\0\0II*\0\b\0\0\0\u0001\0\u0012\u0001\u0003\0\u0001\0\0\0"
                        .getBytes(StandardCharsets.ISO_8859_1),
                new byte[]{(byte) orientation, 0, 0, 0, 0, 0, 0, 0});
        return segment(0xE1, concat(body, SECRET.getBytes(StandardCharsets.US_ASCII)));
    }

    private static byte[] segment(int marker, byte[] payload) {
        int length = payload.length + 2;
        return concat(new byte[]{(byte) 0xFF, (byte) marker, (byte) (length >> 8), (byte) length}, payload);
    }

    private static byte[] pngChunk(String type, String data) {
        byte[] body = (type + data).getBytes(StandardCharsets.US_ASCII);
        CRC32 crc = new CRC32();
        crc.update(body);
        return ByteBuffer.allocate(body.length + 8).putInt(data.length()).put(body).putInt((int) crc.getValue()).array();
    }

    private static byte[] insert(byte[] source, int at, byte[] extra) {
        return concat(concat(Arrays.copyOf(source, at), extra), Arrays.copyOfRange(source, at, source.length));
    }

    private static byte[] concat(byte[] a, byte[] b) {
        byte[] result = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, result, a.length, b.length);
        return result;
    }
}
