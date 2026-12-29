package cl.streambox.tv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.net.URI;
import java.util.Arrays;

/**
 * Reglas puras de tamaño de logos.
 *
 * La propuesta de logos 5 (2026-12-29) reemplazó la superficie óptica por un volumen visible:
 * 1.000 dp² en la Guía y 2.250 dp² en el OSD, con caja de 78×28 y 117×42 dp. La marca se mide
 * completa, incluidas las segundas filas (ESPN 8 The Ocho, ESPN Premium y los HBO apilados).
 */
public final class LogoFitTest {
    private static final float GUIDE_VOLUME = 1000f;
    private static final float GUIDE_MAX_WIDTH = 78f;
    private static final float GUIDE_MAX_HEIGHT = 28f;
    private static final float OSD_VOLUME = 2250f;
    private static final float OSD_MAX_WIDTH = 117f;
    private static final float OSD_MAX_HEIGHT = 42f;
    private static final String LOGOS = "https://raw.githubusercontent.com/SPxMM3R1/lista-m3u/main/logos/";

    @Test
    public void approvedVolumeTargetsKeepTheMockupSizes() {
        assertEquals(GUIDE_VOLUME, LogoFit.GUIDE_LOGO_VOLUME_DP2, 0f);
        assertEquals(GUIDE_MAX_WIDTH, LogoFit.GUIDE_LOGO_MAX_WIDTH_DP, 0f);
        assertEquals(GUIDE_MAX_HEIGHT, LogoFit.GUIDE_LOGO_MAX_HEIGHT_DP, 0f);
        assertEquals(OSD_VOLUME, LogoFit.OSD_LOGO_VOLUME_DP2, 0f);
        assertEquals(OSD_MAX_WIDTH, LogoFit.OSD_LOGO_MAX_WIDTH_DP, 0f);
        assertEquals(OSD_MAX_HEIGHT, LogoFit.OSD_LOGO_MAX_HEIGHT_DP, 0f);

        // TVN en la Guía: 48,4 × 20,7 dp (la muestra de la propuesta).
        float[] tvn = LogoFit.volumeSize(505, 216, GUIDE_VOLUME, GUIDE_MAX_WIDTH, GUIDE_MAX_HEIGHT);
        assertArea(GUIDE_VOLUME, tvn);
        assertEquals(48.35f, tvn[0], 0.02f);
        assertEquals(20.68f, tvn[1], 0.02f);

        // ESPN de una fila: 72,7 × 13,8 dp en Guía y 109,0 × 20,6 dp en OSD.
        float[] espnGuide = LogoFit.volumeSize(512, 97, GUIDE_VOLUME, GUIDE_MAX_WIDTH,
                GUIDE_MAX_HEIGHT);
        assertArea(GUIDE_VOLUME, espnGuide);
        assertEquals(72.65f, espnGuide[0], 0.02f);
        assertEquals(13.76f, espnGuide[1], 0.02f);
        float[] espnOsd = LogoFit.volumeSize(512, 97, OSD_VOLUME, OSD_MAX_WIDTH, OSD_MAX_HEIGHT);
        assertArea(OSD_VOLUME, espnOsd);
        assertEquals(108.98f, espnOsd[0], 0.02f);
        assertEquals(20.65f, espnOsd[1], 0.02f);

        // CHV vertical en el OSD: el tope de alto (42 dp) manda antes que el volumen.
        float[] chvOsd = LogoFit.volumeSize(259, 512, OSD_VOLUME, OSD_MAX_WIDTH, OSD_MAX_HEIGHT);
        assertEquals(42f, chvOsd[1], 0.01f);
        assertEquals(21.25f, chvOsd[0], 0.01f);

        // CHV girado en la Guía: 44,5 × 22,5 dp.
        float[] chvGuide = LogoFit.volumeSize(512, 259, GUIDE_VOLUME, GUIDE_MAX_WIDTH,
                GUIDE_MAX_HEIGHT);
        assertArea(GUIDE_VOLUME, chvGuide);
        assertEquals(44.46f, chvGuide[0], 0.02f);
        assertEquals(22.49f, chvGuide[1], 0.02f);

        // HBO 2 y HBO Family: las dos alcanzan el tope en ambos contextos.
        float[] hbo2Guide = LogoFit.volumeSize(370, 110, GUIDE_VOLUME, GUIDE_MAX_WIDTH,
                GUIDE_MAX_HEIGHT);
        assertEquals(58.00f, hbo2Guide[0], 0.02f);
        assertEquals(17.24f, hbo2Guide[1], 0.02f);
        float[] familyOsd = LogoFit.volumeSize(266, 206, OSD_VOLUME, OSD_MAX_WIDTH,
                OSD_MAX_HEIGHT);
        assertArea(OSD_VOLUME, familyOsd);
        assertEquals(53.90f, familyOsd[0], 0.02f);
        assertEquals(41.74f, familyOsd[1], 0.02f);
    }

    @Test
    public void boxLimitsWinWithoutDeforming() {
        float[] wide = LogoFit.volumeSize(1000, 50, GUIDE_VOLUME, GUIDE_MAX_WIDTH,
                GUIDE_MAX_HEIGHT);
        assertEquals(GUIDE_MAX_WIDTH, wide[0], 0.01f);
        assertEquals(3.9f, wide[1], 0.01f);

        float[] narrow = LogoFit.volumeSize(50, 1000, GUIDE_VOLUME, GUIDE_MAX_WIDTH,
                GUIDE_MAX_HEIGHT);
        assertEquals(GUIDE_MAX_HEIGHT, narrow[1], 0.01f);
        assertEquals(1.4f, narrow[0], 0.01f);
    }

    @Test
    public void uhdLogosKeepTheNormalHeightAndStayWider() {
        float[] normal = LogoFit.volumeSize(846, 353, GUIDE_VOLUME, GUIDE_MAX_WIDTH,
                GUIDE_MAX_HEIGHT);
        float[] uhd = LogoFit.volumeSize(1098, 353, GUIDE_VOLUME, GUIDE_MAX_WIDTH,
                GUIDE_MAX_HEIGHT, LogoFit.UHD_WIDTH_FACTOR);
        assertEquals(normal[1], uhd[1], 0.05f);
        assertTrue(uhd[0] > normal[0] * 1.25f);
    }

    @Test
    public void invalidSizesReturnZero() {
        assertArrayEquals(new float[] {0f, 0f},
                LogoFit.volumeSize(0, 10, GUIDE_VOLUME, GUIDE_MAX_WIDTH, GUIDE_MAX_HEIGHT), 0f);
        assertArrayEquals(new float[] {0f, 0f},
                LogoFit.volumeSize(10, 10, 0f, GUIDE_MAX_WIDTH, GUIDE_MAX_HEIGHT), 0f);
    }

    @Test
    public void onlyUhdFileNamesGetTheFamilyFactor() {
        assertEquals(LogoFit.UHD_WIDTH_FACTOR, LogoFit.familyWidthFactor(
                URI.create(LOGOS + "sky-sports-f1-uhd.png")), 0f);
        assertEquals(1f, LogoFit.familyWidthFactor(URI.create(LOGOS + "sky-sports-f1.png")), 0f);
        assertEquals(1f, LogoFit.familyWidthFactor(null), 0f);
    }

    @Test
    public void exactFamiliesAreRecognisedByFileName() {
        assertEquals("espn", LogoFit.exactFamily(URI.create(LOGOS + "espn.svg")));
        assertEquals("espn", LogoFit.exactFamily(URI.create(LOGOS + "espn-7.png")));
        assertEquals("espn", LogoFit.exactFamily(URI.create(LOGOS + "espn-premium.png")));
        assertEquals("tnt-sports", LogoFit.exactFamily(URI.create(LOGOS + "tnt-sports-2.png")));
        assertEquals("eurosport", LogoFit.exactFamily(URI.create(LOGOS + "eurosport-1.png")));
        assertEquals("golden", LogoFit.exactFamily(
                URI.create(LOGOS + "golden-familia/golden.png")));
        assertNull(LogoFit.exactFamily(URI.create(LOGOS + "catalogue/espn-6-lam.png")));
        assertNull(LogoFit.exactFamily(URI.create(LOGOS + "sky-sports-f1.png")));
        assertNull(LogoFit.exactFamily(null));
    }

    @Test
    public void espn8AndPremiumDeclareTheCompleteLockupGeometry() {
        LogoFit.Below espn8 = LogoFit.BELOW.get("espn-8");
        assertEquals("espn-8-abajo.png", espn8.fileName);
        assertEquals(28, espn8.gap);
        assertEquals(LogoFit.BelowAlign.LEFT, espn8.align);
        assertEquals(512, espn8.fileWidth);
        assertEquals(50, espn8.fileHeight);

        LogoFit.Below premium = LogoFit.BELOW.get("espn-premium");
        assertEquals("espn-premium-abajo.png", premium.fileName);
        assertEquals(28, premium.gap);
        assertEquals(LogoFit.BelowAlign.CENTER, premium.align);
        assertEquals(196, premium.centerColumn);
        assertEquals(512, premium.fileWidth);
        assertEquals(75, premium.fileHeight);
    }

    @Test
    public void twoRowLogosAreMeasuredComplete() {
        LogoFit.Below espn8 = LogoFit.BELOW.get("espn-8");
        float[] guide = LogoFit.lockupSize(512, 97, espn8, GUIDE_VOLUME,
                GUIDE_MAX_WIDTH, GUIDE_MAX_HEIGHT);
        assertEquals(512f / 175f, guide[0] / guide[1], 0.001f);
        assertArea(GUIDE_VOLUME, guide);
        assertEquals(54.09f, guide[0], 0.03f);
        assertEquals(18.49f, guide[1], 0.03f);

        float[] osd = LogoFit.lockupSize(512, 97, espn8, OSD_VOLUME,
                OSD_MAX_WIDTH, OSD_MAX_HEIGHT);
        assertEquals(512f / 175f, osd[0] / osd[1], 0.001f);
        assertArea(OSD_VOLUME, osd);
        assertEquals(81.13f, osd[0], 0.03f);
        assertEquals(27.73f, osd[1], 0.03f);

        LogoFit.Below premium = LogoFit.BELOW.get("espn-premium");
        float[] premiumGuide = LogoFit.lockupSize(512, 97, premium, GUIDE_VOLUME,
                GUIDE_MAX_WIDTH, GUIDE_MAX_HEIGHT);
        assertEquals(512f / 200f, premiumGuide[0] / premiumGuide[1], 0.001f);
        assertEquals(50.60f, premiumGuide[0], 0.03f);
        assertEquals(19.76f, premiumGuide[1], 0.03f);
        float[] premiumOsd = LogoFit.lockupSize(512, 97, premium, OSD_VOLUME,
                OSD_MAX_WIDTH, OSD_MAX_HEIGHT);
        assertEquals(75.89f, premiumOsd[0], 0.03f);
        assertEquals(29.65f, premiumOsd[1], 0.03f);
    }

    @Test
    public void chvIsTheOnlyLogoTurnedInTheGuide() {
        assertTrue(LogoFit.rotatesInGuide(URI.create(LOGOS + "chv.png")));
        assertTrue(LogoFit.rotatesInGuide(URI.create(LOGOS + "CHV.svg")));
        assertFalse(LogoFit.rotatesInGuide(URI.create(LOGOS + "chv-noticias.svg")));
        assertFalse(LogoFit.rotatesInGuide(URI.create(LOGOS + "espn.png")));
        assertFalse(LogoFit.rotatesInGuide(null));
    }

    @Test
    public void belowUriKeepsTheLogoExtension() {
        assertEquals(URI.create(LOGOS + "espn-8-abajo.svg"),
                LogoFit.belowUri(URI.create(LOGOS + "espn-8.svg")));
        assertEquals(URI.create(LOGOS + "espn-8-abajo.png"),
                LogoFit.belowUri(URI.create(LOGOS + "espn-8.png")));
        assertEquals(URI.create(LOGOS + "espn-premium-abajo.svg"),
                LogoFit.belowUri(URI.create(LOGOS + "espn-premium.svg")));
        assertEquals(URI.create(LOGOS + "espn-premium-abajo.png"),
                LogoFit.belowUri(URI.create(LOGOS + "espn-premium.png")));
    }

    @Test
    public void familySvgsRasterizeAtFileSize() {
        assertTrue(LogoFit.rasterizesAtFileSize(URI.create(LOGOS + "espn-7.svg")));
        assertTrue(LogoFit.rasterizesAtFileSize(
                URI.create(LOGOS + "hbo-familia/hbo-pop.svg")));
        assertTrue(LogoFit.rasterizesAtFileSize(
                URI.create(LOGOS + "golden-familia/golden.svg")));
        assertTrue(LogoFit.rasterizesAtFileSize(URI.create(LOGOS + "tnt-sports-3.svg")));
        assertTrue(LogoFit.rasterizesAtFileSize(URI.create(LOGOS + "eurosport-2.svg")));
        assertTrue(LogoFit.rasterizesAtFileSize(URI.create(LOGOS + "espn-8-abajo.svg")));
        assertFalse(LogoFit.rasterizesAtFileSize(URI.create(LOGOS + "cnn.svg")));
        assertFalse(LogoFit.rasterizesAtFileSize(URI.create(LOGOS + "france24.svg")));
        assertFalse(LogoFit.rasterizesAtFileSize((URI) null));
    }

    @Test
    public void opaqueBoundsIgnoreTransparentMargins() {
        int width = 6;
        int height = 4;
        int[] pixels = new int[width * height];
        pixels[1 * width + 2] = 0xFF000000;
        pixels[2 * width + 4] = 0x80FFFFFF;
        pixels[3 * width + 5] = 0x05FFFFFF; // casi transparente: no cuenta
        assertArrayEquals(new int[] {2, 1, 5, 3}, LogoFit.opaqueBounds(pixels, width, height));
        assertNull(LogoFit.opaqueBounds(new int[12], 4, 3));
        int[] full = new int[9];
        Arrays.fill(full, 0xFFFFFFFF);
        assertArrayEquals(new int[] {0, 0, 3, 3}, LogoFit.opaqueBounds(full, 3, 3));
    }

    @Test
    public void familyBoundsKeepTheFaintCanvasCorners() {
        int width = 10;
        int height = 4;
        int[] pixels = new int[width * height];
        pixels[0] = 0x0CFFFFFF;
        pixels[width * height - 1] = 0x0CFFFFFF;
        pixels[width + 2] = 0xFFFFFFFF;
        assertArrayEquals(new int[] {2, 1, 3, 2}, LogoFit.opaqueBounds(pixels, width, height));
        assertArrayEquals(new int[] {0, 0, width, height},
                LogoFit.opaqueBounds(pixels, width, height, 0));
    }

    @Test
    public void baseNameIgnoresFolderAndExtension() {
        assertEquals("espn-8", LogoFit.baseName(URI.create(LOGOS + "ESPN-8.png")));
        assertEquals("espn-7", LogoFit.baseName(URI.create("logos/espn-7.png")));
    }

    @Test
    public void hboFamilyIsRecognisedByFolderAndFileName() {
        String base = LOGOS + "hbo-familia/";
        for (String name : LogoFit.HBO_FILES.keySet()) {
            assertTrue(name, LogoFit.isHboFamily(URI.create(base + name + ".png")));
        }
        assertFalse(LogoFit.isHboFamily(URI.create(LOGOS + "otra/hbo-2.png")));
        assertFalse(LogoFit.isHboFamily(URI.create(base + "hbo-max.png")));
        assertFalse(LogoFit.isHboFamily(null));
    }

    @Test
    public void hboAndEspnShareOneHandScalePerFamily() {
        URI hbo2 = URI.create(LOGOS + "hbo-familia/hbo-2.png");
        URI hboPop = URI.create(LOGOS + "hbo-familia/hbo-pop.png");
        assertEquals("family:hbo", LogoFit.logoKey(hbo2));
        assertEquals(LogoFit.logoKey(hbo2), LogoFit.logoKey(hboPop));

        URI espn = URI.create(LOGOS + "espn.svg");
        URI premium = URI.create(LOGOS + "espn-premium.png");
        assertEquals("family:espn", LogoFit.logoKey(espn));
        assertEquals(LogoFit.logoKey(espn), LogoFit.logoKey(premium));
    }

    @Test
    public void userScaleIsClampedAndOneRemovesIt() {
        LogoFit.setUserScale("https://x/logo.png", 9f);
        assertEquals(LogoFit.USER_SCALE_MAX, LogoFit.userScale("https://x/logo.png"), 0f);
        LogoFit.setUserScale("https://x/logo.png", 1f);
        assertEquals(1f, LogoFit.userScale("https://x/logo.png"), 0f);
        assertEquals(1f, LogoFit.userScale(null), 0f);
    }

    @Test
    public void osdEyebrowKeepsTheSameGapFromTheVisibleLogo() {
        assertEquals(20, LogoFit.osdEyebrowMargin(84, 84, 0, 84, 20));
        assertEquals(-1, LogoFit.osdEyebrowMargin(84, 42, 0, 42, 20));
        assertEquals(36, LogoFit.osdEyebrowMargin(84, 60, 0, 88, 20));
    }

    private static void assertArea(float expected, float[] size) {
        assertEquals(expected, size[0] * size[1], expected * 0.001f);
    }
}
