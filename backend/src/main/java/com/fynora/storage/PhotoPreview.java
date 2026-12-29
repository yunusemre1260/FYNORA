package com.fynora.storage;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Base64;
import java.util.Iterator;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

/**
 * İlan listesinde gösterilen bulanık önizlemeyi üretir.
 *
 * <p>Görsel en fazla {@value #MAX_EDGE} piksele küçültülür. Ayrıntı dosyada hiç bulunmadığı için
 * tarayıcıdaki bulanıklık kaldırılsa bile geri getirilemez.</p>
 */
public final class PhotoPreview {

    static final int MAX_EDGE = 20;
    /** Çok büyük çözünürlüklü görseli açmak sunucu belleğini tüketebilir. */
    private static final long MAX_PIXELS = 25_000_000L;

    private PhotoPreview() {
    }

    /**
     * Küçük JPEG'i {@code data:} adresi olarak döner. Önizleme ikincildir: üretilemezse
     * (WEBP, bozuk veya çok büyük görsel) {@code null} döner ve yükleme sürer.
     */
    public static String of(byte[] content) {
        try (ImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(content))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                return null;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if ((long) width * height > MAX_PIXELS) {
                    return null;
                }
                // Tamamını belleğe açmamak için satır ve sütun atlanarak okunur.
                int step = Math.max(1, Math.max(width, height) / (MAX_EDGE * 8));
                ImageReadParam param = reader.getDefaultReadParam();
                param.setSourceSubsampling(step, step, 0, 0);
                return encode(shrink(reader.read(0, param)));
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException | LinkageError e) {
            return null;
        }
    }

    private static BufferedImage shrink(BufferedImage source) {
        int width = source.getWidth();
        int height = source.getHeight();
        double scale = Math.min(1.0, (double) MAX_EDGE / Math.max(width, height));
        int targetWidth = Math.max(1, (int) Math.round(width * scale));
        int targetHeight = Math.max(1, (int) Math.round(height * scale));
        BufferedImage target = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < targetHeight; y++) {
            for (int x = 0; x < targetWidth; x++) {
                target.setRGB(x, y, average(source, x * width / targetWidth, (x + 1) * width / targetWidth,
                        y * height / targetHeight, (y + 1) * height / targetHeight));
            }
        }
        return target;
    }

    /** Bölgenin ortalama rengi; saydam kısımlar beyaz sayılır. */
    private static int average(BufferedImage source, int x0, int x1, int y0, int y1) {
        long red = 0;
        long green = 0;
        long blue = 0;
        long count = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                int argb = source.getRGB(x, y);
                int alpha = argb >>> 24;
                int white = 255 * (255 - alpha);
                red += ((argb >> 16 & 0xFF) * alpha + white) / 255;
                green += ((argb >> 8 & 0xFF) * alpha + white) / 255;
                blue += ((argb & 0xFF) * alpha + white) / 255;
                count++;
            }
        }
        return (int) (red / count) << 16 | (int) (green / count) << 8 | (int) (blue / count);
    }

    private static String encode(BufferedImage image) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ImageOutputStream output = new MemoryCacheImageOutputStream(out)) {
            if (!ImageIO.write(image, "jpg", output)) {
                return null;
            }
        }
        return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
    }
}
