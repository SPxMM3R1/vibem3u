package cl.streambox.tv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;

/**
 * HBO Family, Pop y Xtreme en la Guía: sus letras deben ser idénticas, píxel a píxel, a las de
 * HBO solo, y empezar en la misma columna. Solo cambia el texto que va debajo.
 */
public final class HboStackedGuideTest {
    private static final int WIDTH = 266;
    private static final int HBO_HEIGHT = 110;
    private static final int STACKED_HEIGHT = 206;
    private static final int SPLIT_ROW = 116;
    private static final int XTREME_HEIGHT = 181;
    private static final int XTREME_SPLIT_ROW = 120;
    private static final int HUGE_BUDGET = 100_000;

    @Test
    public void stackedLettersMatchHboAtEveryScale() {
        int[] hbo = hboPixels();
        int[] stacked = stackedPixels(hbo);
        for (float k : new float[] {0.25f, 0.34f, 0.45f}) {
            int letterWidth = Math.max(1, Math.round(LogoFit.HBO_CANVAS_WIDTH * k));
            int letterHeight = Math.max(1, Math.round(LogoFit.HBO_CANVAS_HEIGHT * k));
            LogoFit.BelowComposite expected = LogoFit.composeHboRow(
                    hbo, WIDTH, HBO_HEIGHT, letterWidth, letterHeight, 0, letterHeight);
            LogoFit.BelowComposite actual = LogoFit.composeHboStacked(
                    stacked, WIDTH, STACKED_HEIGHT, STACKED_HEIGHT, HBO_HEIGHT, SPLIT_ROW,
                    letterWidth, letterHeight, LogoFit.HBO_STACKED_GAP_FILE_PX,
                    LogoFit.HBO_CANVAS_WIDTH / 2, HUGE_BUDGET);
            assertEquals("ancho k=" + k, letterWidth, actual.width);
            assertEquals("columna inicial k=" + k, firstInkColumn(expected, letterWidth, letterHeight),
                    firstInkColumn(actual, letterWidth, letterHeight));
            for (int y = 0; y < letterHeight; y++) {
                assertArrayEquals("fila " + y + " k=" + k,
                        Arrays.copyOfRange(expected.pixels, y * expected.width,
                                y * expected.width + letterWidth),
                        Arrays.copyOfRange(actual.pixels, y * actual.width,
                                y * actual.width + letterWidth));
            }
        }
    }

    @Test
    public void xtremeLettersMatchHboWithItsFullFileHeight() {
        // hbo-xtreme.png mide 266×181: si el recorte le quita la última fila (alfa ≤15), las
        // letras se remuestrean desde 109 filas en vez de 110 y quedan ~1 px más bajas.
        int[] hbo = hboPixels();
        int[] xtreme = stackedPixels(hbo, XTREME_HEIGHT);
        for (float k : new float[] {0.25f, 0.33f, 0.45f}) {
            int letterWidth = Math.max(1, Math.round(LogoFit.HBO_CANVAS_WIDTH * k));
            int letterHeight = Math.max(1, Math.round(LogoFit.HBO_CANVAS_HEIGHT * k));
            LogoFit.BelowComposite expected = LogoFit.composeHboRow(
                    hbo, WIDTH, HBO_HEIGHT, letterWidth, letterHeight, 0, letterHeight);
            LogoFit.BelowComposite actual = LogoFit.composeHboStacked(
                    xtreme, WIDTH, XTREME_HEIGHT, XTREME_HEIGHT, HBO_HEIGHT, XTREME_SPLIT_ROW,
                    letterWidth, letterHeight, LogoFit.HBO_STACKED_GAP_FILE_PX,
                    LogoFit.HBO_CANVAS_WIDTH / 2, HUGE_BUDGET);
            assertEquals("ancho k=" + k, letterWidth, actual.width);
            for (int y = 0; y < letterHeight; y++) {
                assertArrayEquals("fila " + y + " k=" + k,
                        Arrays.copyOfRange(expected.pixels, y * expected.width,
                                y * expected.width + letterWidth),
                        Arrays.copyOfRange(actual.pixels, y * actual.width,
                                y * actual.width + letterWidth));
            }
        }
    }

    private static int firstInkColumn(LogoFit.BelowComposite composite, int width, int height) {
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                if ((composite.pixels[y * composite.width + x] >>> 24) != 0) return x;
            }
        }
        return -1;
    }

    /** «HBO» sintético: las letras que comparten los seis logos. */
    private static int[] hboPixels() {
        int[] pixels = new int[WIDTH * HBO_HEIGHT];
        for (int y = 0; y < HBO_HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                pixels[y * WIDTH + x] = 0xFF000000 | ((x * 31 + y * 17) & 0xFFFFFF);
            }
        }
        return pixels;
    }

    /** Apilado sintético 266×206 con las filas 0–109 iguales al «HBO» de 266×110. */
    private static int[] stackedPixels(int[] hbo) {
        return stackedPixels(hbo, STACKED_HEIGHT);
    }

    /** Apilado sintético 266×{@code height} con las filas 0–109 iguales al «HBO» de 266×110. */
    private static int[] stackedPixels(int[] hbo, int height) {
        int[] pixels = new int[WIDTH * height];
        System.arraycopy(hbo, 0, pixels, 0, hbo.length);
        for (int y = HBO_HEIGHT; y < height; y++) {
            for (int x = 0; x < WIDTH; x++) {
                pixels[y * WIDTH + x] = 0xFF000000 | ((x * 11 + y * 23) & 0xFFFFFF);
            }
        }
        return pixels;
    }
}
