package cl.streambox.tv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class LogoScalerTest {
    private static final int WHITE = 0xFFFFFFFF;
    private static final int BLACK = 0xFF000000;

    @Test
    public void checkerboardAveragesToMediumGray() {
        int[] source = new int[16];
        for (int y = 0; y < 4; y++) {
            for (int x = 0; x < 4; x++) {
                source[y * 4 + x] = (x + y) % 2 == 0 ? WHITE : BLACK;
            }
        }

        int[] scaled = LogoScaler.areaDownscale(source, 4, 4, 2, 2);

        assertEquals(4, scaled.length);
        for (int pixel : scaled) {
            assertEquals(255, pixel >>> 24);
            int gray = pixel & 0xFF;
            assertEquals((pixel >> 16) & 0xFF, gray);
            assertEquals((pixel >> 8) & 0xFF, gray);
            assertEquals(127.5f, gray, 0.5f);
        }
    }

    @Test
    public void fractionalCoverageWeighsEachEdgePixel() {
        int[] source = {WHITE, BLACK, WHITE};

        int[] scaled = LogoScaler.areaDownscale(source, 3, 1, 2, 1);

        assertEquals(2, scaled.length);
        for (int pixel : scaled) {
            assertEquals(255, pixel >>> 24);
            assertEquals(2f / 3f * 255f, pixel & 0xFF, 0.5f);
        }
    }

    @Test
    public void transparentPixelDoesNotDarkenTheResult() {
        int[] source = {0xFFFF0000, 0x00000000};

        int[] scaled = LogoScaler.areaDownscale(source, 2, 1, 1, 1);

        assertEquals(1, scaled.length);
        int pixel = scaled[0];
        assertEquals(128f, pixel >>> 24, 0.5f);
        assertEquals(255, (pixel >> 16) & 0xFF);
        assertEquals(0, (pixel >> 8) & 0xFF);
        assertEquals(0, pixel & 0xFF);
    }

    @Test
    public void sameSizeKeepsTheSameValues() {
        int[] source = {0xFFFF0000, 0x8000FF00, 0x400000FF, 0x00000000};

        assertArrayEquals(source, LogoScaler.areaDownscale(source, 2, 2, 2, 2));
    }
}
