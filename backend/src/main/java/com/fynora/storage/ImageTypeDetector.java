package com.fynora.storage;

/**
 * Dosya içeriğinin ilk baytlarından ("magic bytes") görsel türünü tespit eder.
 * Uzantı veya istemcinin bildirdiği MIME türü tek başına güvenilir kabul edilmez.
 */
public final class ImageTypeDetector {

    public enum ImageType {
        JPEG("image/jpeg", "jpg"),
        PNG("image/png", "png"),
        WEBP("image/webp", "webp");

        private final String contentType;
        private final String extension;

        ImageType(String contentType, String extension) {
            this.contentType = contentType;
            this.extension = extension;
        }

        public String contentType() {
            return contentType;
        }

        public String extension() {
            return extension;
        }
    }

    private ImageTypeDetector() {
    }

    /** İçerik desteklenen bir görsel türü değilse {@code null} döner. */
    public static ImageType detect(byte[] content) {
        if (content == null) {
            return null;
        }
        if (isJpeg(content)) {
            return ImageType.JPEG;
        }
        if (isPng(content)) {
            return ImageType.PNG;
        }
        if (isWebp(content)) {
            return ImageType.WEBP;
        }
        return null;
    }

    private static boolean isJpeg(byte[] b) {
        return b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF;
    }

    private static boolean isPng(byte[] b) {
        if (b.length < 8) {
            return false;
        }
        int[] signature = {0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A};
        for (int i = 0; i < signature.length; i++) {
            if ((b[i] & 0xFF) != signature[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean isWebp(byte[] b) {
        return b.length >= 12
                && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P';
    }
}
