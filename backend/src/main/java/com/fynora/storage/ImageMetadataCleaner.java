package com.fynora.storage;

import com.fynora.storage.ImageTypeDetector.ImageType;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Set;

/**
 * Yüklenen görselden gizli bilgileri (GPS konumu, cihaz, çekim zamanı, gömülü küçük resim, yorum) siler.
 *
 * <p>Görsel yeniden sıkıştırılmaz; yalnızca üst veri blokları atılır, kalite değişmez. JPEG'de telefonun
 * dönüş bilgisi (orientation) korunur, aksi halde fotoğraf yan görünür. Yapısı bozuk dosya için
 * {@link IllegalArgumentException} fırlatılır.</p>
 */
public final class ImageMetadataCleaner {

    private static final Set<String> PNG_METADATA = Set.of("eXIf", "tEXt", "zTXt", "iTXt", "tIME");
    private static final byte[] EXIF_HEADER = "Exif\0\0".getBytes(StandardCharsets.ISO_8859_1);
    private static final byte[] ICC_HEADER = "ICC_PROFILE\0".getBytes(StandardCharsets.ISO_8859_1);

    private ImageMetadataCleaner() {
    }

    public static byte[] clean(byte[] content, ImageType type) {
        try {
            return switch (type) {
                case JPEG -> cleanJpeg(content);
                case PNG -> cleanPng(content);
                case WEBP -> cleanWebp(content);
            };
        } catch (IndexOutOfBoundsException e) {
            throw corrupt();
        }
    }

    private static byte[] cleanJpeg(byte[] b) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(b.length);
        out.write(b, 0, 2);
        int pos = 2;
        boolean scanSeen = false;
        boolean orientationWritten = false;
        while (true) {
            if ((b[pos] & 0xFF) != 0xFF) {
                throw corrupt();
            }
            while ((b[pos + 1] & 0xFF) == 0xFF) {
                pos++; // dolgu baytları
            }
            int marker = b[pos + 1] & 0xFF;
            if (marker == 0xD9) {
                if (!scanSeen) {
                    throw corrupt();
                }
                // Dosya sonundan sonrası (ör. gömülü video veya ikinci görsel) bilinçli olarak alınmaz.
                out.write(b, pos, 2);
                return out.toByteArray();
            }
            int length = u16be(b, pos + 2);
            int end = pos + 2 + length;
            if (length < 2 || end > b.length) {
                throw corrupt();
            }
            int payload = pos + 4;
            boolean metadata = (marker >= 0xE1 && marker <= 0xEF) || marker == 0xFE;
            boolean needed = marker == 0xEE || (marker == 0xE2 && startsWith(b, payload, ICC_HEADER));
            if (!metadata || needed) {
                out.write(b, pos, end - pos);
            } else if (marker == 0xE1 && !orientationWritten && startsWith(b, payload, EXIF_HEADER)) {
                int orientation = readOrientation(b, payload + EXIF_HEADER.length, end);
                if (orientation > 1) {
                    out.writeBytes(orientationSegment(orientation));
                    orientationWritten = true;
                }
            }
            pos = end;
            if (marker == 0xDA) {
                scanSeen = true;
                int dataStart = pos;
                while (!((b[pos] & 0xFF) == 0xFF && isSegmentMarker(b[pos + 1] & 0xFF))) {
                    pos++;
                }
                out.write(b, dataStart, pos - dataStart);
            }
        }
    }

    /** Sıkıştırılmış veri içindeki FF00, RST ve dolgu baytları yeni bölüm başlatmaz. */
    private static boolean isSegmentMarker(int next) {
        return next != 0x00 && next != 0xFF && !(next >= 0xD0 && next <= 0xD7);
    }

    /** EXIF içindeki yön değerini (1-8) okur; yoksa veya okunamıyorsa 1 döner. */
    private static int readOrientation(byte[] b, int tiff, int end) {
        if (tiff + 8 > end) {
            return 1;
        }
        boolean little = b[tiff] == 'I';
        int directory = tiff + (int) Math.min(u32(b, tiff + 4, little), Integer.MAX_VALUE / 2);
        if (directory < tiff || directory + 2 > end) {
            return 1;
        }
        int entries = u16(b, directory, little);
        for (int i = 0; i < entries; i++) {
            int entry = directory + 2 + i * 12;
            if (entry + 12 > end) {
                return 1;
            }
            if (u16(b, entry, little) == 0x0112) {
                int value = u16(b, entry + 8, little);
                return value >= 1 && value <= 8 ? value : 1;
            }
        }
        return 1;
    }

    /** Yalnızca yön bilgisi içeren en küçük EXIF bölümü. */
    private static byte[] orientationSegment(int orientation) {
        return new byte[]{(byte) 0xFF, (byte) 0xE1, 0x00, 0x22, 'E', 'x', 'i', 'f', 0, 0,
                'M', 'M', 0, 0x2A, 0, 0, 0, 8, 0, 1,
                0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, (byte) orientation, 0, 0, 0, 0, 0, 0};
    }

    private static byte[] cleanPng(byte[] b) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(b.length);
        out.write(b, 0, 8);
        int pos = 8;
        while (true) {
            long length = u32(b, pos, false);
            String type = new String(b, pos + 4, 4, StandardCharsets.ISO_8859_1);
            long end = pos + 12L + length;
            if (end > b.length) {
                throw corrupt();
            }
            if (!PNG_METADATA.contains(type)) {
                out.write(b, pos, (int) end - pos);
            }
            pos = (int) end;
            if ("IEND".equals(type)) {
                return out.toByteArray();
            }
        }
    }

    private static byte[] cleanWebp(byte[] b) {
        long declaredEnd = 8L + u32(b, 4, true);
        if (declaredEnd > b.length) {
            throw corrupt();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(b.length);
        out.write(b, 0, 12);
        int pos = 12;
        while (pos < declaredEnd) {
            String type = new String(b, pos, 4, StandardCharsets.ISO_8859_1);
            long size = u32(b, pos + 4, true);
            long end = pos + 8L + size + (size & 1);
            if (end > b.length) {
                throw corrupt();
            }
            if (!"EXIF".equals(type) && !"XMP ".equals(type)) {
                byte[] chunk = Arrays.copyOfRange(b, pos, (int) end);
                if ("VP8X".equals(type)) {
                    chunk[8] &= (byte) ~0x0C; // EXIF ve XMP var bayrakları
                }
                out.writeBytes(chunk);
            }
            pos = (int) end;
        }
        byte[] result = out.toByteArray();
        if (result.length == 12) {
            throw corrupt();
        }
        int riffSize = result.length - 8;
        for (int i = 0; i < 4; i++) {
            result[4 + i] = (byte) (riffSize >>> (8 * i));
        }
        return result;
    }

    private static boolean startsWith(byte[] b, int offset, byte[] prefix) {
        return offset + prefix.length <= b.length
                && Arrays.equals(b, offset, offset + prefix.length, prefix, 0, prefix.length);
    }

    private static int u16be(byte[] b, int offset) {
        return u16(b, offset, false);
    }

    private static int u16(byte[] b, int offset, boolean little) {
        int first = b[offset] & 0xFF;
        int second = b[offset + 1] & 0xFF;
        return little ? second << 8 | first : first << 8 | second;
    }

    private static long u32(byte[] b, int offset, boolean little) {
        long high = u16(b, little ? offset + 2 : offset, little);
        long low = u16(b, little ? offset : offset + 2, little);
        return high << 16 | low;
    }

    private static IllegalArgumentException corrupt() {
        return new IllegalArgumentException("Görsel dosyası bozuk veya eksik.");
    }
}
