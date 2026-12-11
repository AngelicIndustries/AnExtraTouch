package industries.angelic.anextratouch.handlers.client.effects;

import static org.junit.Assert.*;

import java.awt.image.BufferedImage;

import org.junit.Test;

public class SplashShaderMeshTest {

    @Test
    public void rowsCoveringTheSameColumnsShareOneQuad() {
        BufferedImage image = new BufferedImage(8, 6, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 4; y++) {
            for (int x = 2; x < 6; x++) image.setRGB(x, y, 0xFFFFFFFF);
        }
        image.setRGB(7, 3, 0xFFFFFFFF);
        for (int y = 4; y < 6; y++) {
            for (int x = 0; x < 2; x++) image.setRGB(x, y, 0xFFFFFFFF);
        }
        // Four rows of columns 2 to 5, a lone pixel, and two rows of columns 0 and 1.
        assertEquals(
            3,
            SplashShaderMesh.fromImage(image)
                .quads());
    }

    @Test
    public void transparentPixelsMakeNoQuads() {
        BufferedImage image = new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(1, 1, 0x02FFFFFF);
        assertEquals(
            0,
            SplashShaderMesh.fromImage(image)
                .quads());
    }
}
