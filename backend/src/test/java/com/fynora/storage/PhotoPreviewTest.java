package com.fynora.storage;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Base64;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class PhotoPreviewTest {

    @Test
    void shrinksEverySupportedFormatBelowReadableSize() throws Exception {
        for (String format : new String[]{"jpg", "png"}) {
            BufferedImage preview = decode(PhotoPreview.of(image(3000, 1500, format)));
            assertThat(preview.getWidth()).as(format).isEqualTo(20);
            assertThat(preview.getHeight()).as(format).isEqualTo(10);
        }
        assertThat(PhotoPreview.of(image(3000, 1500, "jpg")).length()).isLessThan(2000);
    }

    @Test
    void keepsTinyAndVeryNarrowImagesValid() throws Exception {
        assertThat(decode(PhotoPreview.of(image(1, 1, "png"))).getWidth()).isEqualTo(1);
        BufferedImage narrow = decode(PhotoPreview.of(image(2, 2000, "png")));
        assertThat(narrow.getWidth()).isEqualTo(1);
        assertThat(narrow.getHeight()).isEqualTo(20);
    }

    @Test
    void returnsNullInsteadOfFailingTheUpload() throws Exception {
        assertThat(PhotoPreview.of(new byte[]{1, 2, 3})).isNull();
        assertThat(PhotoPreview.of("RIFF0000WEBPVP8 ".getBytes())).isNull();
        byte[] broken = image(300, 300, "png");
        assertThat(PhotoPreview.of(java.util.Arrays.copyOf(broken, 40))).isNull();
        // 60000 x 60000 piksel bildiren küçük dosya belleği doldurmadan reddedilir.
        byte[] bomb = image(10, 10, "png");
        bomb[18] = (byte) 0xEA;
        bomb[19] = 0x60;
        bomb[22] = (byte) 0xEA;
        bomb[23] = 0x60;
        assertThat(PhotoPreview.of(bomb)).isNull();
    }

    private static BufferedImage decode(String dataUri) throws Exception {
        return ImageIO.read(new ByteArrayInputStream(
                Base64.getDecoder().decode(dataUri.substring("data:image/jpeg;base64,".length()))));
    }

    private static byte[] image(int width, int height, String format) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, format, out);
        return out.toByteArray();
    }
}
