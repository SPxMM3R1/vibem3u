package cl.streambox.tv;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public final class SoftGlowTest {
    @Test
    public void blurMatchesPillowReference() {
        // Pillow: cuadrado de 21 px a 255 en 121 × 121, GaussianBlur(9), fila central.
        int size = 121;
        float[] channel = new float[size * size];
        for (int y = 50; y <= 70; y++) {
            for (int x = 50; x <= 70; x++) channel[y * size + x] = 255f;
        }
        SoftGlow.blur(channel, size, size, 9f);
        int[] columns = {60, 55, 50, 45, 40, 35, 30};
        int[] expected = {141, 129, 97, 60, 29, 10, 2};
        for (int index = 0; index < columns.length; index++) {
            assertEquals(expected[index], channel[60 * size + columns[index]], 1f);
        }
    }

    @Test
    public void blurKeepsAFlatAreaUpToTheEdges() {
        float[] channel = new float[40 * 20];
        java.util.Arrays.fill(channel, 200f);
        SoftGlow.blur(channel, 40, 20, 14f);
        for (float value : channel) assertEquals(200f, value, 0.5f);
    }
}
