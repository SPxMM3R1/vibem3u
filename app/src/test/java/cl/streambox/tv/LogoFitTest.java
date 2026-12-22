package cl.streambox.tv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LogoFitTest {
    private static final float AREA = 75f * 23f;

    @Test
    public void everyLogoGetsTheSameVisualAreaWithinLimits() {
        float[] wide = LogoFit.opticalSize(400, 100, AREA, 105f, 32f);
        float[] square = LogoFit.opticalSize(200, 200, AREA, 105f, 32f);

        assertEquals(AREA, wide[0] * wide[1], 1f);
        assertEquals(4f, wide[0] / wide[1], 0.01f);
        // Un logo cuadrado llega al tope de alto antes de alcanzar la superficie.
        assertEquals(32f, square[1], 0.01f);
        assertEquals(32f, square[0], 0.01f);
    }

    @Test
    public void veryWideLogosStopAtTheMaximumWidth() {
        float[] size = LogoFit.opticalSize(1000, 50, AREA, 105f, 32f);

        assertEquals(105f, size[0], 0.01f);
        assertEquals(5.25f, size[1], 0.01f);
    }

    @Test
    public void uhdLogosKeepTheHeightOfTheirNormalVersion() {
        // Sky Sports F1 recortado (846×353) y su UHD (la caja agrega ~30 % de ancho).
        float[] normal = LogoFit.opticalSize(846, 353, AREA, 105f, 32f);
        float[] uhd = LogoFit.opticalSize(1098, 353, AREA, 105f, 32f, LogoFit.UHD_WIDTH_FACTOR);

        assertEquals(normal[1], uhd[1], 0.3f);
        assertTrue(uhd[0] > normal[0] * 1.25f);
    }

    @Test
    public void onlyUhdFileNamesGetTheFamilyFactor() {
        assertEquals(LogoFit.UHD_WIDTH_FACTOR, LogoFit.familyWidthFactor(java.net.URI.create(
                "https://raw.githubusercontent.com/x/lista-m3u/main/logos/sky-sports-f1-uhd.png")), 0f);
        assertEquals(1f, LogoFit.familyWidthFactor(java.net.URI.create(
                "https://raw.githubusercontent.com/x/lista-m3u/main/logos/sky-sports-f1.png")), 0f);
        assertEquals(1f, LogoFit.familyWidthFactor(null), 0f);
    }

    @Test
    public void exactFamiliesAreRecognisedByFileName() {
        String base = "https://raw.githubusercontent.com/x/lista-m3u/main/logos/";
        assertEquals("espn", LogoFit.exactFamily(java.net.URI.create(base + "espn.svg")));
        assertEquals("espn", LogoFit.exactFamily(java.net.URI.create(base + "espn-7.png")));
        assertEquals("tnt-sports", LogoFit.exactFamily(java.net.URI.create(base + "tnt-sports-2.png")));
        assertEquals("eurosport", LogoFit.exactFamily(java.net.URI.create(base + "eurosport-1.png")));
        assertNull(LogoFit.exactFamily(java.net.URI.create(base + "catalogue/espn-6-lam.png")));
        assertNull(LogoFit.exactFamily(java.net.URI.create(base + "sky-sports-f1.png")));
        assertNull(LogoFit.exactFamily(null));
    }

    @Test
    public void goldenFamilySharesCanvasAndMeasuresOnlyTheG() {
        String base = "https://raw.githubusercontent.com/SPxMM3R1/lista-m3u/main/logos/golden-familia/";
        java.net.URI golden = java.net.URI.create(base + "golden.png");
        java.net.URI edge = java.net.URI.create(base + "golden-edge.png");
        java.net.URI premier = java.net.URI.create(base + "golden-premier.png");
        assertEquals("golden", LogoFit.exactFamily(golden));
        assertEquals("golden", LogoFit.exactFamily(edge));
        assertEquals("golden", LogoFit.exactFamily(premier));
        assertNull(LogoFit.exactFamily(java.net.URI.create(
                "https://raw.githubusercontent.com/SPxMM3R1/lista-m3u/main/logos/golden-blanco.png")));
        assertEquals(215f / 509f, LogoFit.brandFraction("golden"), 0f);
        assertEquals("family:golden", LogoFit.logoKey(edge));
        assertEquals(LogoFit.logoKey(golden), LogoFit.logoKey(premier));

        int width = 509;
        int height = 198;
        float shared = -1f;
        for (java.net.URI uri : new java.net.URI[] {golden, edge, premier}) {
            int[] region = LogoFit.inkRegion(width, height, uri, null);
            assertArrayEquals(new int[] {215, height}, region);
            int[] pixels = new int[width * height];
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    // La G (columnas 0–214) es igual en los tres; a la derecha cambia el texto.
                    int alpha;
                    if (x <= 214) {
                        alpha = (x + y) % 2 == 0 ? 0xFF : 0x40;
                    } else {
                        alpha = uri == golden ? 0x80 : uri == edge ? 0x20 : 0xFF;
                    }
                    pixels[y * width + x] = alpha << 24;
                }
            }
            float coverage = LogoFit.inkCoverage(pixels, width, height, region[0]);
            if (shared < 0f) {
                shared = coverage;
            } else {
                assertEquals(uri.toString(), shared, coverage, 0.0001f);
            }
        }
    }

    @Test
    public void familyBoundsKeepTheFaintCanvasCorners() {
        int width = 10;
        int height = 4;
        int[] pixels = new int[width * height];
        pixels[0] = 0x0CFFFFFF;                       // esquina casi transparente
        pixels[width * height - 1] = 0x0CFFFFFF;
        pixels[width + 2] = 0xFFFFFFFF;               // marca
        assertArrayEquals(new int[] {2, 1, 3, 2}, LogoFit.opaqueBounds(pixels, width, height));
        assertArrayEquals(new int[] {0, 0, width, height},
                LogoFit.opaqueBounds(pixels, width, height, 0));
    }

    @Test
    public void familyInkIsMeasuredOnTheSharedBrandOnly() {
        int width = 8;
        int height = 1;
        int[] brandOnly = new int[width];
        int[] brandAndNumber = new int[width];
        for (int x = 0; x < 6; x++) {
            brandOnly[x] = 0xFF000000;
            brandAndNumber[x] = 0xFF000000;
        }
        brandAndNumber[7] = 0xFF000000;               // el número solo cambia la parte derecha
        assertEquals(LogoFit.inkCoverage(brandOnly, width, height, 6),
                LogoFit.inkCoverage(brandAndNumber, width, height, 6), 0f);
        assertTrue(LogoFit.inkCoverage(brandAndNumber, width, height)
                > LogoFit.inkCoverage(brandOnly, width, height));
    }

    @Test
    public void invalidSizesDrawNothing() {
        assertArrayEquals(new float[] {0f, 0f}, LogoFit.opticalSize(0, 10, AREA, 105f, 32f), 0f);
        assertArrayEquals(new float[] {0f, 0f}, LogoFit.opticalSize(10, 10, 0f, 105f, 32f), 0f);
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
    }

    @Test
    public void fullyTransparentOrInvalidImagesHaveNoBounds() {
        assertNull(LogoFit.opaqueBounds(new int[12], 4, 3));
        assertNull(LogoFit.opaqueBounds(new int[2], 4, 3));
        assertNull(LogoFit.opaqueBounds(null, 4, 3));
    }

    @Test
    public void opaqueImageKeepsItsFullBounds() {
        int[] pixels = new int[9];
        java.util.Arrays.fill(pixels, 0xFFFFFFFF);
        int[] bounds = LogoFit.opaqueBounds(pixels, 3, 3);
        assertTrue(bounds != null);
        assertArrayEquals(new int[] {0, 0, 3, 3}, bounds);
    }
    @Test
    public void autoScaleMovesHalfwayTowardsTheMedianInk() {
        assertEquals(1f, LogoFit.autoScale(LogoFit.INK_MEDIAN_FRACTION), 0.001f);
        // Un logo de trazos finos crece y uno sólido se achica, dentro de los topes.
        assertEquals(LogoFit.AUTO_SCALE_MAX, LogoFit.autoScale(0.05f), 0.001f);
        assertEquals((float) Math.pow(LogoFit.INK_MEDIAN_FRACTION, 0.25), LogoFit.autoScale(1f), 0.001f);
        assertTrue(LogoFit.autoScale(1f) >= LogoFit.AUTO_SCALE_MIN);
        assertTrue(LogoFit.autoScale(0.30f) > 1f);
        assertTrue(LogoFit.autoScale(0.60f) < 1f);
    }

    @Test
    public void inkCoverageAveragesAlpha() {
        int[] half = {0xFF000000, 0x00000000, 0xFF000000, 0x00000000};
        assertEquals(0.5f, LogoFit.inkCoverage(half, 2, 2), 0.001f);
        assertEquals(-1f, LogoFit.inkCoverage(null, 2, 2), 0f);
    }

    @Test
    public void scaledSizeKeepsAspectAndScalesLimitsTogether() {
        float[] base = LogoFit.scaledSize(400, 100, AREA, 105f, 32f, 1f, -1f, 1f);
        float[] bigger = LogoFit.scaledSize(400, 100, AREA, 105f, 32f, 1f, -1f, 1.2f);
        assertEquals(base[0] * 1.2f, bigger[0], 0.01f);
        assertEquals(base[1] * 1.2f, bigger[1], 0.01f);
        // Con tinta en la mediana no cambia nada.
        float[] median = LogoFit.scaledSize(400, 100, AREA, 105f, 32f, 1f,
                LogoFit.INK_MEDIAN_FRACTION, 1f);
        assertArrayEquals(base, median, 0.01f);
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
    public void espn8UsesTheEspn7CanvasAndAnApartBelowFile() {
        // ESPN 8 ya no es un bitmap apilado: sus letras son la familia exacta y «THE OCHO»
        // va en un archivo aparte, alineado a la izquierda bajo la fila.
        assertNull(LogoFit.STACKED.get("espn-8"));
        assertEquals("espn", LogoFit.exactFamily(java.net.URI.create(
                "https://x/logos/espn-8.png")));
        LogoFit.Below below = LogoFit.BELOW.get("espn-8");
        assertEquals("espn-8-abajo.png", below.fileName);
        assertEquals(28, below.gap);
        assertEquals(LogoFit.BelowAlign.LEFT, below.align);
        assertEquals(0, below.centerColumn);
    }

    @Test
    public void guideStacksTheBelowTextAsInTheApprovedMockup() {
        // ESPN 8 a 1080p: fila de 153×29 px y «THE OCHO» de 92×8, centrado y a 2 px.
        int[] row = new int[153 * 29];
        int[] below = new int[512 * 50];
        java.util.Arrays.fill(row, 0xFFFF0000);
        java.util.Arrays.fill(below, 0xFFFFFFFF);
        LogoFit.BelowComposite logo =
                LogoFit.composeGuideBelow(row, 153, 29, below, 512, 50, 2);
        assertEquals(153, logo.width);
        assertEquals(29 + 2 + 8, logo.height);
        assertEquals(0xFFFF0000, logo.pixels[28 * 153]);
        assertEquals(0, logo.pixels[29 * 153 + 76]);
        assertEquals(0, logo.pixels[31 * 153 + 29]);
        assertEquals(0xFFFFFFFF, logo.pixels[31 * 153 + 30]);
        assertEquals(0xFFFFFFFF, logo.pixels[31 * 153 + 121]);
        assertEquals(0, logo.pixels[31 * 153 + 122]);
    }

    @Test
    public void belowUriKeepsTheLogoExtension() {
        assertEquals(java.net.URI.create("https://x/logos/espn-8-abajo.svg"),
                LogoFit.belowUri(java.net.URI.create("https://x/logos/espn-8.svg")));
        assertEquals(java.net.URI.create("https://x/logos/espn-8-abajo.png"),
                LogoFit.belowUri(java.net.URI.create("https://x/logos/espn-8.png")));
        assertEquals(java.net.URI.create("https://x/logos/espn-premium-abajo.svg"),
                LogoFit.belowUri(java.net.URI.create("https://x/logos/espn-premium.svg")));
        assertEquals(java.net.URI.create("https://x/logos/espn-premium-abajo.png"),
                LogoFit.belowUri(java.net.URI.create("https://x/logos/espn-premium.png")));
    }

    @Test
    public void familySvgsRasterizeAtFileSize() {
        String base = "https://raw.githubusercontent.com/SPxMM3R1/lista-m3u/main/logos/";
        assertTrue("espn-7.svg",
                LogoFit.rasterizesAtFileSize(java.net.URI.create(base + "espn-7.svg")));
        assertTrue("hbo-pop.svg",
                LogoFit.rasterizesAtFileSize(java.net.URI.create(base + "hbo-familia/hbo-pop.svg")));
        assertTrue("golden.svg",
                LogoFit.rasterizesAtFileSize(java.net.URI.create(
                        base + "golden-familia/golden.svg")));
        assertTrue("tnt-sports-3.svg",
                LogoFit.rasterizesAtFileSize(java.net.URI.create(base + "tnt-sports-3.svg")));
        assertTrue("eurosport-2.svg",
                LogoFit.rasterizesAtFileSize(java.net.URI.create(base + "eurosport-2.svg")));
        assertTrue("espn-8-abajo.svg",
                LogoFit.rasterizesAtFileSize(java.net.URI.create(base + "espn-8-abajo.svg")));
        assertFalse("cnn.svg",
                LogoFit.rasterizesAtFileSize(java.net.URI.create(base + "cnn.svg")));
        assertFalse("france24.svg",
                LogoFit.rasterizesAtFileSize(java.net.URI.create(base + "france24.svg")));
        assertFalse(LogoFit.rasterizesAtFileSize((java.net.URI) null));
    }

    @Test
    public void anchorRowsFollowTheFraction() {
        assertEquals(97, LogoFit.anchorRowsFor(175, 97f / 175f));
        assertEquals(49, LogoFit.anchorRowsFor(88, 97f / 175f));
        assertEquals(0, LogoFit.anchorRowsFor(1, 0.5f));
        assertEquals(0, LogoFit.anchorRowsFor(175, 1f));
    }

    @Test
    public void textBelowShrinksToTheFreeSpaceAndNeverGrows() {
        assertEquals(0.5f, LogoFit.belowScale(20f, 10f), 0.0001f);
        assertEquals(1f, LogoFit.belowScale(8f, 10f), 0.0001f);
        assertEquals(0f, LogoFit.belowScale(8f, 0f), 0.0001f);
        // 78 filas de abajo a la mitad: 39.
        assertEquals(39, LogoFit.belowRows(175, 97, 0.5f));
        assertEquals(0, LogoFit.belowRows(97, 97, 0.5f));
    }

    @Test
    public void stackedHboTextKeepsItsOfficialSize() {
        // Los HBO apilados no se achican aunque el hueco sea chico; el resto, sí.
        assertEquals(1f, LogoFit.stackedBelowScale(true, 40f, 5f), 0.0001f);
        assertEquals(0.125f, LogoFit.stackedBelowScale(false, 40f, 5f), 0.0001f);
    }

    @Test
    public void osdEyebrowStaysAtTheSameGapFromTheVisibleLogo() {
        // Logo que llena el cuadro: solo el aire.
        assertEquals(20, LogoFit.osdEyebrowMargin(84, 84, 0, 84, 20));
        // Logo bajo centrado en el cuadro (21 px libres abajo): la línea sube.
        assertEquals(-1, LogoFit.osdEyebrowMargin(84, 42, 0, 42, 20));
        // Apilado: el texto de abajo sale 16 px del cuadro y la línea baja lo mismo.
        assertEquals(36, LogoFit.osdEyebrowMargin(84, 60, 0, 88, 20));
    }

    @Test
    public void baseNameIgnoresFolderAndExtension() {
        assertEquals("espn-8", LogoFit.baseName(java.net.URI.create("https://x/logos/ESPN-8.png")));
        assertEquals("espn-7", LogoFit.baseName(java.net.URI.create("logos/espn-7.png")));
    }

    @Test
    public void hboFamilyIsRecognisedByFolderAndFileName() {
        String base = "https://raw.githubusercontent.com/x/lista-m3u/main/logos/hbo-familia/";
        for (String name : LogoFit.HBO_FILES.keySet()) {
            assertTrue(name, LogoFit.isHboFamily(java.net.URI.create(base + name + ".png")));
        }
        assertTrue(!LogoFit.isHboFamily(java.net.URI.create(
                "https://x/logos/otra/hbo-2.png")));
        assertTrue(!LogoFit.isHboFamily(java.net.URI.create(base + "hbo-max.png")));
        assertTrue(!LogoFit.isHboFamily(null));
    }

    @Test
    public void everyHboMeasuresInkOnlyOnTheLetters() {
        String base = "https://raw.githubusercontent.com/x/lista-m3u/main/logos/hbo-familia/";
        float height = -1f;
        float k = -1f;
        for (java.util.Map.Entry<String, int[]> entry : LogoFit.HBO_FILES.entrySet()) {
            int[] file = entry.getValue();
            java.net.URI uri = java.net.URI.create(base + entry.getKey() + ".png");
            LogoFit.Stacked stacked = LogoFit.STACKED.get(entry.getKey());
            int[] region = LogoFit.inkRegion(file[0], file[1], uri, stacked);
            assertArrayEquals(entry.getKey(), new int[] {266, 110}, region);

            // Las letras son las mismas en los seis; el sufijo y el texto de abajo no cuentan.
            int[] pixels = new int[file[0] * region[1]];
            for (int y = 0; y < region[1]; y++) {
                for (int x = 0; x < file[0]; x++) {
                    pixels[y * file[0] + x] = x < region[0] && (x + y) % 2 == 0
                            ? 0xFF000000 : 0x00000000;
                }
            }
            float coverage = LogoFit.inkCoverage(pixels, file[0], region[1], region[0]);
            float[] row = LogoFit.hboRowSize(AREA, 105f, 32f, 1f, coverage, 1f);
            if (height < 0f) {
                height = row[1];
                k = row[1] / LogoFit.HBO_CANVAS_HEIGHT;
            } else {
                assertEquals(entry.getKey(), height, row[1], 0.5f);
                assertEquals(entry.getKey(), k, row[1] / LogoFit.HBO_CANVAS_HEIGHT, 0.001f);
            }
            float width = file[0] * k;
            if (entry.getKey().equals("hbo")) {
                assertEquals(266f * k, width, 0.01f);
            } else if (entry.getKey().equals("hbo-2") || entry.getKey().equals("hbo-plus")) {
                assertTrue(entry.getKey(), width > 266f * k);
            }
        }
    }

    @Test
    public void hboPlusLettersAreIdenticalToHboAndStartAtZero() {
        int fileHeight = LogoFit.HBO_CANVAS_HEIGHT;
        int lettersWidth = LogoFit.HBO_CANVAS_WIDTH;
        int plusWidth = 345;
        int suffixColumns = plusWidth - lettersWidth;
        int[] letters = new int[lettersWidth * fileHeight];
        for (int y = 0; y < fileHeight; y++) {
            for (int x = 0; x < lettersWidth; x++) {
                letters[y * lettersWidth + x] = (x + y) % 3 == 0
                        ? 0xFFFFFFFF : 0xFF102030;
            }
        }
        int[] hbo = letters.clone();
        int[] hboPlus = new int[plusWidth * fileHeight];
        for (int y = 0; y < fileHeight; y++) {
            System.arraycopy(letters, y * lettersWidth, hboPlus, y * plusWidth, lettersWidth);
            for (int x = 0; x < suffixColumns; x++) {
                hboPlus[y * plusWidth + lettersWidth + x] = 0xFFFF0000;
            }
        }

        for (float k : new float[] {0.22f, 0.27f, 0.35f, 0.55f}) {
            int letterWidth = Math.round(lettersWidth * k);
            int letterHeight = Math.round(fileHeight * k);
            int suffixWidth = Math.round(suffixColumns * k);
            LogoFit.BelowComposite only = LogoFit.composeHboRow(
                    hbo, lettersWidth, fileHeight,
                    letterWidth, letterHeight, 0, letterHeight);
            LogoFit.BelowComposite withSuffix = LogoFit.composeHboRow(
                    hboPlus, plusWidth, fileHeight,
                    letterWidth, letterHeight, suffixWidth, letterHeight);

            assertEquals(letterWidth, only.width);
            assertEquals(letterHeight, only.height);
            assertEquals(letterWidth + suffixWidth, withSuffix.width);
            for (int y = 0; y < letterHeight; y++) {
                for (int x = 0; x < letterWidth; x++) {
                    assertEquals("k=" + k + " x=" + x + " y=" + y,
                            only.pixels[y * only.width + x],
                            withSuffix.pixels[y * withSuffix.width + x]);
                }
            }
            // Las letras empiezan en x = 0; el sufijo queda a la derecha sin moverlas.
            for (int y = 0; y < letterHeight; y++) {
                assertEquals(only.pixels[y * only.width],
                        withSuffix.pixels[y * withSuffix.width]);
            }
        }
    }

    @Test
    public void hboWithoutStoredFactorOrCoverageKeepsTheCanvasLetterHeight() {
        // opticalSize usa 1f y -1f cuando el logo HBO no tiene factor ni cobertura guardados:
        // ese camino no debe lanzar y mide las letras como el lienzo de hbo.png.
        float[] row = LogoFit.hboRowSize(AREA, 105f, 32f, 1f, -1f, 1f);
        float[] hbo = LogoFit.opticalSize(LogoFit.HBO_CANVAS_WIDTH, LogoFit.HBO_CANVAS_HEIGHT,
                AREA, 105f, 32f);
        assertArrayEquals(hbo, row, 0.001f);
    }

    @Test
    public void espnPremiumUsesTheEspn7CanvasAndAnApartBelowFile() {
        // Premium comparte el lienzo y la tinta de ESPN 7; la caja PREMIUM va aparte y se
        // centra en la columna 196 del lienzo de 512.
        assertNull(LogoFit.STACKED.get("espn-premium"));
        assertEquals("espn", LogoFit.exactFamily(
                java.net.URI.create("https://x/logos/espn-premium.png")));
        LogoFit.Below below = LogoFit.BELOW.get("espn-premium");
        assertEquals("espn-premium-abajo.png", below.fileName);
        assertEquals(28, below.gap);
        assertEquals(LogoFit.BelowAlign.CENTER, below.align);
        assertEquals(196, below.centerColumn);
    }

    @Test
    public void hboAndEspnShareOneHandScalePerFamily() {
        String hbo = "https://x/logos/hbo-familia/";
        java.net.URI hbo2 = java.net.URI.create(hbo + "hbo-2.png");
        java.net.URI hboPop = java.net.URI.create(hbo + "hbo-pop.png");
        assertEquals("family:hbo", LogoFit.logoKey(hbo2));
        assertEquals(LogoFit.logoKey(hbo2), LogoFit.logoKey(hboPop));

        java.net.URI espn = java.net.URI.create("https://x/logos/espn.svg");
        java.net.URI espnPremium = java.net.URI.create("https://x/logos/espn-premium.png");
        assertEquals("family:espn", LogoFit.logoKey(espn));
        assertEquals(LogoFit.logoKey(espn), LogoFit.logoKey(espnPremium));

        assertEquals("family:hbo", LogoFit.logoKey(java.net.URI.create(hbo + "hbo.png")));
        assertTrue(!LogoFit.logoKey(java.net.URI.create(
                "https://x/logos/otra/hbo-2.png")).startsWith("family:"));
    }

    @Test
    public void guideBelowKeepsTheRowPixelsAndPutsTheTextAtTheGuideGap() {
        int[] widths = {120, 180, 240};
        for (int width : widths) {
            int rowHeight = 30;
            int belowWidth = 512;
            int belowHeight = 75;
            int[] row = new int[width * rowHeight];
            java.util.Arrays.fill(row, 0xFF112233);
            int[] below = new int[belowWidth * belowHeight];
            java.util.Arrays.fill(below, 0xFFFF0000);

            LogoFit.Below spec = LogoFit.BELOW.get("espn-8");
            int gap = Math.round(spec.gap * width / 512f);
            // En la Guía el presupuesto es el espacio libre bajo la fila; aquí sobra.
            LogoFit.BelowComposite composite = LogoFit.composeBelow(
                    row, width, rowHeight, below, belowWidth, belowHeight,
                    spec.gap, spec.centerColumn, spec.align, belowHeight + gap);

            // Las letras quedan exactamente como la fila sola (mismo tamaño que ESPN 7).
            for (int y = 0; y < rowHeight; y++) {
                for (int x = 0; x < width; x++) {
                    assertEquals("fila " + width + " y=" + y,
                            row[y * width + x], composite.pixels[y * composite.width + x]);
                }
            }
            // El texto empieza en height + round(28*width/512), sin hueco extra.
            for (int x = 0; x < width; x++) {
                assertEquals("texto " + width + " x=" + x, 0xFFFF0000,
                        composite.pixels[(rowHeight + gap) * composite.width + x]);
            }
        }
    }

    @Test
    public void guideUsesItsOwnSixPixelGapAndTheTextKeepsTwelvePixels() {
        int rowWidth = 137;
        int rowHeight = 26;
        int belowWidth = 512;
        int belowHeight = 75;
        int[] row = new int[rowWidth * rowHeight];
        java.util.Arrays.fill(row, 0xFF112233);
        int[] below = new int[belowWidth * belowHeight];
        java.util.Arrays.fill(below, 0xFFFF0000);

        LogoFit.Below spec = LogoFit.BELOW.get("espn-8");
        LogoFit.BelowComposite composite = LogoFit.composeBelow(
                row, rowWidth, rowHeight, below, belowWidth, belowHeight,
                6, spec.centerColumn, spec.align, 16);

        int gap = Math.round(6 * rowWidth / 512f);
        int textTop = rowHeight + gap;
        // La fila de letras no se mueve ni cambia de tamaño.
        for (int y = 0; y < rowHeight; y++) {
            for (int x = 0; x < rowWidth; x++) {
                assertEquals("fila y=" + y, row[y * rowWidth + x],
                        composite.pixels[y * composite.width + x]);
            }
        }
        // El texto empieza en la fila 26 + round(6*137/512), no en la del hueco del OSD.
        assertEquals(0, composite.pixels[rowHeight * composite.width]);
        assertEquals(0xFFFF0000, composite.pixels[textTop * composite.width]);
        // Y mide al menos 12 px de alto.
        assertTrue(composite.height - textTop >= 12);
    }

    @Test
    public void stackedBelowTextIsCenteredOnlyWhereTheLettersNeedIt() {
        LogoFit.Stacked family = LogoFit.STACKED.get("hbo-family");
        assertEquals(LogoFit.BelowAlign.CENTER, family.belowAlign);
        assertEquals(LogoFit.BelowAlign.CENTER, LogoFit.STACKED.get("hbo-pop").belowAlign);
        assertEquals(LogoFit.BelowAlign.CENTER, LogoFit.STACKED.get("hbo-xtreme").belowAlign);
        assertEquals(LogoFit.BelowAlign.LEFT, LogoFit.BELOW.get("espn-8").align);
        // El centro de las letras de HBO (266) y de ESPN Premium (196) en su archivo.
        assertEquals(133, family.contentLeft + family.contentWidth / 2);
        assertEquals(196, LogoFit.BELOW.get("espn-premium").centerColumn);
    }
}
