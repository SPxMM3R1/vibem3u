package cl.streambox.tv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class OsdScrimViewTest {
    private static final float[] LOGO = {64, 780, 264, 820};
    private static final float[] NEXT = {64, 1016, 400, 1040};
    private static final float[] CLOCK = {1650, 880, 1848, 940};
    private static final float[] TECH = {1300, 1016, 1848, 1040};

    private static float[][] contours(List<float[]> left, List<float[]> right) {
        return OsdScrimView.contours(left, right, 1920, 1080, 40, 320, 8);
    }

    private static List<float[]> leftWithTitleUpTo(float right) {
        return Arrays.asList(LOGO, new float[] {64, 890, right, 950}, NEXT);
    }

    @Test
    public void bothSidesMeetAtTheVertexOfOneV() {
        float[][] v = contours(leftWithTitleUpTo(300), Arrays.asList(CLOCK, TECH));
        // Baja recto desde el logo y desde la hora hasta el mismo punto, entre 400 y 1300.
        assertArrayEquals(new float[] {-40, 92, 38, 92, 106, 122, 106, 175, -40, 175}, v[0], 0f);
        assertArrayEquals(new float[] {106, 122, 201, 105, 280, 105, 280, 175, 106, 175}, v[1], 0f);
    }

    @Test
    public void aLongTitleStretchesTheVeil() {
        float[] left = contours(leftWithTitleUpTo(1500), Arrays.asList(CLOCK, TECH))[0];
        assertArrayEquals(new float[] {-40, 92, 38, 92, 193, 106, 193, 175, -40, 175}, left, 0f);
    }

    @Test
    public void withOneColumnThereIsNoVertex() {
        float[][] v = contours(leftWithTitleUpTo(300), Collections.emptyList());
        assertArrayEquals(new float[] {-40, 92, 38, 92, 55, 122, 55, 175, -40, 175}, v[0], 0f);
        assertEquals(0, v[1].length);
    }
}
