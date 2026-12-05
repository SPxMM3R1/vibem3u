package cl.streambox.tv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

/**
 * ESPN 8 y ESPN Premium comparten la fila exacta de ESPN 7 en el OSD: el texto de abajo es otro
 * archivo que solo se agrega al dibujar y no puede alterar ni un píxel de las letras.
 */
public final class LogoBelowTest {
    private static final int FAMILY_WIDTH = 512;
    private static final int FAMILY_HEIGHT = 97;

    @Test
    public void espnBelowKeepsTheEspn7RowPixelsAtEveryDensity() {
        for (float density : new float[] {1f, 1.5f, 2f, 3f}) {
            int[] frame = familyFrame(density);
            int boxWidth = frame[0];
            int boxHeight = frame[1];
            float fit = Math.min(boxWidth / (float) FAMILY_WIDTH,
                    boxHeight / (float) FAMILY_HEIGHT);
            int exactWidth = Math.max(1, Math.round(FAMILY_WIDTH * fit));
            int exactHeight = Math.max(1, Math.round(FAMILY_HEIGHT * fit));
            // ESPN 7: la fila se achica en la CPU a su tamaño exacto y se dibuja 1:1.
            int[] espn7 = LogoScaler.areaDownscale(espnRow(), FAMILY_WIDTH, FAMILY_HEIGHT,
                    exactWidth, exactHeight);
            int budget = budget(density, boxHeight, exactHeight);

            assertRowMatches("espn-8", LogoFit.BELOW.get("espn-8"), espn7,
                    exactWidth, exactHeight, 50, budget);
            assertRowMatches("espn-premium", LogoFit.BELOW.get("espn-premium"), espn7,
                    exactWidth, exactHeight, 75, budget);
        }
    }

    private static void assertRowMatches(String name, LogoFit.Below spec, int[] espn7,
            int exactWidth, int exactHeight, int belowHeight, int budget) {
        LogoFit.BelowComposite composite = LogoFit.composeBelow(espn7, exactWidth, exactHeight,
                belowCanvas(belowHeight), FAMILY_WIDTH, belowHeight,
                spec.gap, spec.centerColumn, spec.align, budget);
        // Toda la fila se copia sin remuestrear (más estricto que las columnas 0–392).
        for (int y = 0; y < exactHeight; y++) {
            assertArrayEquals(name + " fila " + y,
                    Arrays.copyOfRange(espn7, y * exactWidth, (y + 1) * exactWidth),
                    Arrays.copyOfRange(composite.pixels,
                            y * composite.width, y * composite.width + exactWidth));
        }
        // El cuadro mide lo mismo (ancho exacto) y el texto queda fuera de la medida.
        assertEquals(name + " ancho", exactWidth, composite.width);
        assertTrue(name + " texto debajo", composite.height > exactHeight);
    }

    /** Medida del cuadro de ESPN 7 (512×97) con la superficie y topes del OSD. */
    private static int[] familyFrame(float density) {
        float area = dp(LogoFit.OSD_LOGO_AREA_WIDTH_DP, density)
                * (float) dp(LogoFit.OSD_LOGO_AREA_HEIGHT_DP, density);
        float[] size = LogoFit.opticalSize(FAMILY_WIDTH, FAMILY_HEIGHT, area,
                dp(LogoFit.OSD_LOGO_MAX_WIDTH_DP, density),
                dp(LogoFit.OSD_LOGO_MAX_HEIGHT_DP, density));
        return new int[] {Math.max(1, Math.round(size[0])), Math.max(1, Math.round(size[1]))};
    }

    private static int budget(float density, int boxHeight, int exactHeight) {
        float frameHeight = Math.max(dp(42f, density), boxHeight);
        float rowTop = (boxHeight - exactHeight) / 2f;
        float rowBottom = rowTop + exactHeight;
        return Math.round((frameHeight - boxHeight) / 2f + (boxHeight - rowBottom)
                + dp(11f, density) - dp(2f, density));
    }

    private static int dp(float value, float density) {
        return Math.round(value * density);
    }

    /** Fila de la familia: puntos alfa 12 en las esquinas y letras en las columnas 0–392. */
    private static int[] espnRow() {
        int[] pixels = new int[FAMILY_WIDTH * FAMILY_HEIGHT];
        for (int y = 0; y < FAMILY_HEIGHT; y++) {
            for (int x = 0; x < FAMILY_WIDTH; x++) {
                if ((x == 0 || x == FAMILY_WIDTH - 1)
                        && (y == 0 || y == FAMILY_HEIGHT - 1)) {
                    pixels[y * FAMILY_WIDTH + x] = 0x0CFFFFFF;
                } else if (x < 393 && (x + y) % 3 == 0) {
                    pixels[y * FAMILY_WIDTH + x] = 0xFF101010 | (x << 8);
                }
            }
        }
        return pixels;
    }

    /** Lienzo de abajo: mismo ancho (512), con sus puntos de esquina y una caja de texto. */
    private static int[] belowCanvas(int height) {
        int[] pixels = new int[FAMILY_WIDTH * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < FAMILY_WIDTH; x++) {
                if ((x == 0 || x == FAMILY_WIDTH - 1) && (y == 0 || y == height - 1)) {
                    pixels[y * FAMILY_WIDTH + x] = 0x0CFFFFFF;
                } else if (x >= 92 && x <= 309 && y >= height / 4 && y < height * 3 / 4) {
                    pixels[y * FAMILY_WIDTH + x] = 0xFFE0E0E0;
                }
            }
        }
        return pixels;
    }
}
