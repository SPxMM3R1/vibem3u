package cl.streambox.tv;

import android.graphics.Bitmap;

import java.net.URI;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tamaño óptico de logos: todos ocupan la misma superficie visual según su
 * proporción (un logo ancho queda más bajo, uno cuadrado más alto), con topes de
 * alto y ancho. Antes se recorta el borde transparente que traen algunos archivos,
 * para que ese margen no achique el logo.
 */
final class LogoFit {
    /**
     * Logo del OSD y del bloque de arriba de la Guía (dp). Desde la 0.5.59, 30 % más grande
     * que antes (75×23, tope 105×32): superficie 97,5×29,9 y tope 136,5×41,6.
     */
    static final float LOGO_SCALE = 1.3f;
    static final float OSD_LOGO_AREA_WIDTH_DP = 75f * LOGO_SCALE;
    static final float OSD_LOGO_AREA_HEIGHT_DP = 23f * LOGO_SCALE;
    static final float OSD_LOGO_MAX_WIDTH_DP = 105f * LOGO_SCALE;
    static final float OSD_LOGO_MAX_HEIGHT_DP = 32f * LOGO_SCALE;
    /** Alfa mínimo para considerar un píxel parte del logo. */
    private static final int ALPHA_THRESHOLD = 16;
    /**
     * Logos «…-uhd» (2026-10-03): son su logo normal más la caja «UHD», ~30 % más anchos.
     * Deben verse igual de altos que su versión normal y solo más largos, así que su alto se
     * calcula como si no tuvieran esa caja.
     */
    static final float UHD_WIDTH_FACTOR = 1.30f;
    private static final Map<Bitmap, Float> WIDTH_FACTORS =
            Collections.synchronizedMap(new WeakHashMap<>());
    /**
     * Logos con texto debajo (HBO, 0.6.93): la fila de arriba es el logo de la familia y solo
     * ella cuenta para el tamaño y para la medida del OSD; lo de abajo se dibuja en el hueco
     * libre bajo el logo (achicado si no cabe), sin mover nada.
     */
    static final Map<String, Stacked> STACKED = Map.of(
            // HBO (0.6.93): las letras ocupan el lienzo de hbo.png (266×110) y el texto de
            // abajo va centrado bajo ellas.
            "hbo-family", new Stacked(0, 266, 206, 110, 116, 266, 110, BelowAlign.CENTER),
            "hbo-pop", new Stacked(0, 266, 194, 110, 120, 266, 110, BelowAlign.CENTER),
            "hbo-xtreme", new Stacked(0, 266, 181, 110, 120, 266, 110, BelowAlign.CENTER));
    private static final Map<Bitmap, Stacked> STACKED_BITMAPS =
            Collections.synchronizedMap(new WeakHashMap<>());

    /**
     * Texto que va en un archivo aparte, bajo la fila de la familia exacta (ESPN 8 The Ocho y
     * ESPN Premium). La fila es literalmente la de ESPN 7; lo de abajo solo se agrega al
     * dibujar, sin volver a escalar ni recortar la fila.
     */
    static final class Below {
        /** Archivo del texto, en el mismo directorio que el logo. */
        final String fileName;
        /** Hueco entre la fila de letras y el texto, en píxeles del archivo. */
        final int gap;
        final BelowAlign align;
        /** Columna del lienzo (512) sobre la que se centra si {@link #align} es CENTER. */
        final int centerColumn;

        Below(String fileName, int gap, BelowAlign align, int centerColumn) {
            this.fileName = fileName;
            this.gap = gap;
            this.align = align;
            this.centerColumn = centerColumn;
        }
    }

    /** Archivos de abajo, por nombre base del logo. */
    static final Map<String, Below> BELOW = Map.of(
            "espn-8", new Below("espn-8-abajo.png", 28, BelowAlign.LEFT, 0),
            "espn-premium", new Below("espn-premium-abajo.png", 28, BelowAlign.CENTER, 196));

    /** Familia HBO: el lienzo de letras es el de hbo.png (266×110). */
    static final int HBO_CANVAS_WIDTH = 266;
    static final int HBO_CANVAS_HEIGHT = 110;
    /**
     * Medidas publicadas de los seis HBO: {ancho, alto} del archivo. Las letras siempre están
     * en las columnas 0–265 y las filas 0–109; el resto es el sufijo o el texto de abajo.
     */
    static final Map<String, int[]> HBO_FILES = Map.of(
            "hbo", new int[] {266, 110},
            "hbo-2", new int[] {370, 110},
            "hbo-plus", new int[] {345, 110},
            "hbo-family", new int[] {266, 206},
            "hbo-pop", new int[] {266, 194},
            "hbo-xtreme", new int[] {266, 181});
    private static final Map<Bitmap, int[]> HBO_BITMAPS =
            Collections.synchronizedMap(new WeakHashMap<>());

    /** Alineación del texto de abajo en un logo apilado. */
    enum BelowAlign { LEFT, CENTER }

    /** Medidas de un logo apilado, en filas/columnas del archivo publicado. */
    static final class Stacked {
        /** Primera columna con tinta del archivo (lo que se pierde a la izquierda al recortar). */
        final int contentLeft;
        /** Ancho con tinta del archivo (lo que queda tras recortar los bordes transparentes). */
        final int contentWidth;
        final int fileHeight;
        /** Filas de la fila de familia (las letras). */
        final int rowRows;
        /** Fila de corte, dentro del hueco transparente: arriba, la fila; abajo, el texto. */
        final int splitRow;
        /** Lienzo del logo de la familia (ESPN 7), con el que se calcula el tamaño. */
        final int familyWidth;
        final int familyHeight;
        /** Dónde va el texto de abajo: a la izquierda (ESPN 8) o centrado bajo las letras. */
        final BelowAlign belowAlign;

        Stacked(int contentLeft, int contentWidth, int fileHeight, int rowRows, int splitRow, int familyWidth,
                int familyHeight) {
            this(contentLeft, contentWidth, fileHeight, rowRows, splitRow, familyWidth, familyHeight,
                    BelowAlign.LEFT);
        }

        Stacked(int contentLeft, int contentWidth, int fileHeight, int rowRows, int splitRow, int familyWidth,
                int familyHeight, BelowAlign belowAlign) {
            this.contentLeft = contentLeft;
            this.contentWidth = contentWidth;
            this.fileHeight = fileHeight;
            this.rowRows = rowRows;
            this.splitRow = splitRow;
            this.familyWidth = familyWidth;
            this.familyHeight = familyHeight;
            this.belowAlign = belowAlign;
        }

        /**
         * Columnas del archivo donde se mide la tinta de las letras: las de HBO ocupan todo su
         * lienzo (266); las de ESPN, la marca común (0,75 del lienzo de ESPN 7, 384 columnas).
         */
        int inkColumns() {
            return familyWidth == contentWidth
                    ? contentWidth
                    : Math.round(brandFraction(null) * familyWidth);
        }

        /** Filas del bitmap (de {@code height} filas) que van sobre el corte. */
        int splitRows(int height) {
            return anchorRowsFor(height, splitRow / (float) fileHeight);
        }

        /** Filas del bitmap que ocupan las letras (con decimales). */
        float rowRows(int height) {
            return height * rowRows / (float) fileHeight;
        }

        /**
         * Tamaño en que el cargador entrega el logo de la familia (ESPN 7) al pedirlo en
         * {@code targetWidth}×{@code targetHeight}: lo reduce sin agrandar y redondea cada lado
         * (ChannelLogoCache.fitRasterToTarget). Sin destino, el lienzo tal cual.
         */
        int[] familyBitmapSize(int targetWidth, int targetHeight) {
            if (targetWidth <= 0 || targetHeight <= 0) return new int[] {familyWidth, familyHeight};
            float scale = Math.min(1f, Math.min(targetWidth / (float) familyWidth,
                    targetHeight / (float) familyHeight));
            return new int[] {Math.max(1, Math.round(familyWidth * scale)),
                    Math.max(1, Math.round(familyHeight * scale))};
        }
    }
    private static final Map<Bitmap, Bitmap> STACKED_COMPOSITES =
            Collections.synchronizedMap(new WeakHashMap<>());
    /** Fila HBO (letras + sufijo) ya compuesta y en el tamaño de pantalla, por bitmap recortado. */
    private static final Map<Bitmap, HboRender> HBO_RENDERS =
            Collections.synchronizedMap(new WeakHashMap<>());
    /**
     * HBO apilado (Family, Pop, Xtreme) de la Guía: letras idénticas a HBO y el texto de abajo
     * compuesto debajo, ya en el tamaño de pantalla.
     */
    private static final Map<Bitmap, HboStackedRender> HBO_STACKED_RENDERS =
            Collections.synchronizedMap(new WeakHashMap<>());
    /** Hueco del archivo entre las letras de HBO y su texto de abajo, en la Guía. */
    static final int HBO_STACKED_GAP_FILE_PX = 6;
    /** Dibujo ya achicado al tamaño exacto que se usará en pantalla, por bitmap recortado. */
    private static final Map<Bitmap, Bitmap> EXACT_RENDERS =
            Collections.synchronizedMap(new WeakHashMap<>());
    /**
     * Corrección por tinta (0.5.60): dos logos con el mismo rectángulo no pesan lo mismo si
     * uno es sólido y otro de trazos finos. Se mide qué fracción del área queda pintada y se
     * acerca a medias a la mediana del catálogo (0,44, medida en 108 logos el 2026-10-04),
     * entre {@link #AUTO_SCALE_MIN} y {@link #AUTO_SCALE_MAX}.
     */
    static final float INK_MEDIAN_FRACTION = 0.44f;
    /** Lienzo de la familia ESPN (512) sobre lo que ocupa ESPN 7 (509). */
    static final float ESPN_WIDTH_FACTOR = 512f / 509f;
    /** De la medida por tinta de la G (71,1 px de alto) a la de Golden en la hoja (81,2). */
    static final float GOLDEN_OSD_SCALE = 1.142f;
    /** Texto de abajo en la Guía: fracción del ancho y del alto de la fila de letras. */
    static final float GUIDE_BELOW_WIDTH = 0.6f;
    static final float GUIDE_BELOW_HEIGHT = 0.5f;
    static final float AUTO_SCALE_MIN = 0.8f;
    static final float AUTO_SCALE_MAX = 1.25f;
    /** Ajuste a mano por logo (Opciones › En reproducción › Tamaño del logo). */
    static final float USER_SCALE_MIN = 0.5f;
    static final float USER_SCALE_MAX = 1.6f;
    private static final Map<Bitmap, Float> COVERAGE =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Bitmap, String> LOGO_KEYS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<String, Float> USER_SCALES = new ConcurrentHashMap<>();
    /**
     * Logos monocromáticos oscuros (por ejemplo el wordmark negro de Discovery): sobre el video
     * y el OSD oscuro se ven negros sobre negro. Se detectan una vez y se dibujan en blanco.
     */
    private static final Map<Bitmap, Boolean> DARK_INK =
            Collections.synchronizedMap(new WeakHashMap<>());

    /** ¿El logo es casi todo tinta oscura y sin color (un wordmark negro)? */
    static boolean isDarkMonochrome(Bitmap bitmap) {
        if (bitmap == null || bitmap.getWidth() <= 0 || bitmap.getHeight() <= 0) return false;
        Boolean cached = DARK_INK.get(bitmap);
        if (cached != null) return cached;
        int ink = 0;
        int dark = 0;
        int chromaMax = 0;
        int stepX = Math.max(1, bitmap.getWidth() / 40);
        int stepY = Math.max(1, bitmap.getHeight() / 40);
        for (int y = 0; y < bitmap.getHeight(); y += stepY) {
            for (int x = 0; x < bitmap.getWidth(); x += stepX) {
                int pixel = bitmap.getPixel(x, y);
                if ((pixel >>> 24) < 48) continue;
                int red = (pixel >> 16) & 0xFF;
                int green = (pixel >> 8) & 0xFF;
                int blue = pixel & 0xFF;
                int chroma = Math.max(red, Math.max(green, blue))
                        - Math.min(red, Math.min(green, blue));
                if (chroma > chromaMax) chromaMax = chroma;
                int luminance = (red * 299 + green * 587 + blue * 114) / 1000;
                ink++;
                if (luminance < 72) dark++;
            }
        }
        boolean result = ink >= 8 && dark * 10 >= ink * 9 && chromaMax < 40;
        DARK_INK.put(bitmap, result);
        return result;
    }
    /**
     * Familias exactas (0.6.19): «espn.svg», «espn-2.png»… comparten lienzo y marca y solo
     * cambia el número. Se recortan al lienzo completo (las esquinas llevan un punto casi
     * transparente) y la tinta se mide solo en la marca común (la parte izquierda), así
     * todas quedan del mismo tamaño y en el mismo lugar al cambiar de canal.
     */
    static final Set<String> EXACT_FAMILIES = Set.of("espn", "tnt-sports", "eurosport");
    /**
     * Golden (0.7.1): los tres comparten lienzo 509×198 y la G ocupa las columnas 0–214; el
     * texto de la derecha cambia. Se recortan al lienzo completo y la tinta se mide solo en la G.
     */
    static final Set<String> GOLDEN_FILES = Set.of("golden", "golden-edge", "golden-premier");
    /** Fracción izquierda del lienzo que es igual en toda la familia (la marca, sin número). */
    static final float FAMILY_BRAND_FRACTION = 0.75f;
    /** Fracción del lienzo de Golden que es la G común (215 de 509 columnas). */
    static final float GOLDEN_BRAND_FRACTION = 215f / 509f;

    /** Fracción izquierda del lienzo que se mide para la tinta, según la familia. */
    static float brandFraction(String family) {
        return "golden".equals(family) ? GOLDEN_BRAND_FRACTION : FAMILY_BRAND_FRACTION;
    }

    private LogoFit() {}

    /**
     * Tamaño {ancho, alto} con superficie {@code area} para un logo de
     * {@code width}×{@code height}, limitado a {@code maxWidth}×{@code maxHeight}.
     */
    static float[] opticalSize(int width, int height, float area, float maxWidth, float maxHeight) {
        return opticalSize(width, height, area, maxWidth, maxHeight, 1f);
    }

    /**
     * Como {@link #opticalSize(int, int, float, float, float)}, pero el alto se calcula con el
     * ancho dividido por {@code familyWidthFactor}: un logo que es «su versión normal más algo
     * a la derecha» queda igual de alto que esa versión y solo más largo.
     */
    static float[] opticalSize(int width, int height, float area, float maxWidth, float maxHeight,
                               float familyWidthFactor) {
        if (width <= 0 || height <= 0 || area <= 0f) return new float[] {0f, 0f};
        float aspect = width / (float) height;
        float factor = familyWidthFactor >= 1f ? familyWidthFactor : 1f;
        float h = (float) Math.sqrt(area / (aspect / factor));
        float w = aspect * h;
        if (h > maxHeight) {
            h = maxHeight;
            w = aspect * h;
        }
        if (w > maxWidth) {
            w = maxWidth;
            h = w / aspect;
        }
        return new float[] {w, h};
    }

    /** Recorte {izquierda, arriba, derecha, abajo} (exclusivo) sin bordes transparentes, o null. */
    static int[] opaqueBounds(int[] argb, int width, int height) {        return opaqueBounds(argb, width, height, ALPHA_THRESHOLD);
    }

    static int[] opaqueBounds(int[] argb, int width, int height, int alphaThreshold) {
        if (argb == null || width <= 0 || height <= 0 || argb.length < width * height) return null;
        int left = width;
        int top = height;
        int right = -1;
        int bottom = -1;
        for (int y = 0; y < height; y++) {
            int row = y * width;
            for (int x = 0; x < width; x++) {
                if ((argb[row + x] >>> 24) > alphaThreshold) {
                    if (x < left) left = x;
                    if (x > right) right = x;
                    if (y < top) top = y;
                    bottom = y;
                }
            }
        }
        if (right < 0) return null;
        return new int[] {left, top, right + 1, bottom + 1};
    }

    /**
     * Tamaño óptico de un logo ya recortado: respeta si es la versión UHD de otro, la
     * corrección por tinta y el ajuste a mano guardado para ese logo.
     */
    static float[] opticalSize(Bitmap bitmap, float area, float maxWidth, float maxHeight) {
        return opticalSize(bitmap, area, maxWidth, maxHeight, COVERAGE.get(bitmap));
    }

    /**
     * Tamaño en la Guía: la superficie del mockup aprobado, sin la corrección por tinta del OSD
     * (con ella ESPN medía 137×26 px en vez de 153×29). El ajuste a mano sí cuenta.
     */
    static float[] guideSize(Bitmap bitmap, float area, float maxWidth, float maxHeight) {
        return opticalSize(bitmap, area, maxWidth, maxHeight, null);
    }

    private static float[] opticalSize(Bitmap bitmap, float area, float maxWidth, float maxHeight,
                                       Float coverage) {
        if (bitmap == null) return new float[] {0f, 0f};
        Float factor = WIDTH_FACTORS.get(bitmap);
        String key = LOGO_KEYS.get(bitmap);
        if (coverage != null && "family:espn".equals(key)) {
            // En el OSD las hojas aprobadas miden la familia con las 509 columnas de ESPN 7.
            factor = (factor == null ? 1f : factor) * ESPN_WIDTH_FACTOR;
        }
        if (coverage != null && "family:golden".equals(key)) {
            // La G de los tres mide igual, al tamaño que tiene Golden en la hoja aprobada.
            area *= GOLDEN_OSD_SCALE * GOLDEN_OSD_SCALE;
            maxWidth *= GOLDEN_OSD_SCALE;
            maxHeight *= GOLDEN_OSD_SCALE;
        }
        int[] hboFile = HBO_BITMAPS.get(bitmap);
        if (hboFile != null) {
            // Toda la familia se mide con el lienzo de hbo.png: el sufijo «2»/«+» solo alarga
            // a la derecha y el texto de abajo no cambia el alto de las letras.
            float[] row = hboRowSize(area, maxWidth, maxHeight,
                    factor == null ? 1f : factor, coverage == null ? -1f : coverage, userScale(key));
            float k = row[1] / HBO_CANVAS_HEIGHT;
            return new float[] {hboFile[0] * k, hboFile[1] * k};
        }
        Stacked stacked = STACKED_BITMAPS.get(bitmap);
        if (stacked != null) {
            // Como la familia: la fila de letras mide lo que mide el logo de la familia y el
            // resto del logo se escala con ese mismo factor.
            float[] row = familyRowSize(bitmap, area, maxWidth, maxHeight);
            float k = row[1] / stacked.rowRows(bitmap.getHeight());
            return new float[] {bitmap.getWidth() * k, bitmap.getHeight() * k};
        }
        return scaledSize(bitmap.getWidth(), bitmap.getHeight(), area, maxWidth, maxHeight,
                factor == null ? 1f : factor, coverage == null ? -1f : coverage, userScale(key));
    }

    /**
     * Tamaño base, luego corregido por tinta ({@code coverage} menor que 0: sin medir) y por
     * el ajuste a mano. Superficie y topes crecen o se achican juntos, sin deformar.
     */
    static float[] scaledSize(int width, int height, float area, float maxWidth, float maxHeight,
                              float familyWidthFactor, float coverage, float userScale) {
        float[] base = opticalSize(width, height, area, maxWidth, maxHeight, familyWidthFactor);
        float scale = userScale;
        if (coverage >= 0f && area > 0f) {
            scale *= autoScale(coverage * base[0] * base[1] / area);
        }
        if (Math.abs(scale - 1f) < 0.001f) return base;
        return opticalSize(width, height, area * scale * scale, maxWidth * scale,
                maxHeight * scale, familyWidthFactor);
    }

    /**
     * Tamaño {ancho, alto} del lienzo de letras de HBO (266×110), con la misma corrección de
     * tinta y ajuste a mano que el resto. Es igual para los seis logos de la familia.
     */
    static float[] hboRowSize(float area, float maxWidth, float maxHeight, float familyWidthFactor,
                              float coverage, float userScale) {
        return scaledSize(HBO_CANVAS_WIDTH, HBO_CANVAS_HEIGHT, area, maxWidth, maxHeight,
                familyWidthFactor, coverage, userScale);
    }

    /** Medidas de apilado del logo, o null si no tiene texto debajo. */
    static Stacked stacked(Bitmap bitmap) {
        return bitmap == null ? null : STACKED_BITMAPS.get(bitmap);
    }

    /**
     * Tamaño {ancho, alto} del lienzo de la familia (ESPN 7: 512×97) para un logo apilado: el
     * mismo cálculo que recibe ESPN 7, con la tinta medida solo en la fila de letras. Así el
     * cuadro del OSD mide lo mismo en toda la familia.
     */
    static float[] familyRowSize(Bitmap bitmap, float area, float maxWidth, float maxHeight) {
        return familyRowSize(bitmap, area, maxWidth, maxHeight, 0, 0);
    }

    /** Como el anterior, con el bitmap de la familia tal como lo entrega el cargador. */
    static float[] familyRowSize(Bitmap bitmap, float area, float maxWidth, float maxHeight,
                                 int targetWidth, int targetHeight) {
        Float factor = WIDTH_FACTORS.get(bitmap);
        Float coverage = COVERAGE.get(bitmap);
        float userScale = userScale(LOGO_KEYS.get(bitmap));
        Stacked stacked = stacked(bitmap);
        if (HBO_BITMAPS.containsKey(bitmap)) {
            // HBO 2/Plus conservan el alto de las letras y solo son más anchos; los apilados
            // devuelven la fila de letras, que es lo que mide el cuadro del OSD.
            return stacked == null
                    ? opticalSize(bitmap, area, maxWidth, maxHeight)
                    : hboRowSize(area, maxWidth, maxHeight, factor == null ? 1f : factor,
                            coverage == null ? -1f : coverage, userScale);
        }
        if (stacked == null) return opticalSize(bitmap, area, maxWidth, maxHeight);
        int[] family = stacked.familyBitmapSize(targetWidth, targetHeight);
        return scaledSize(family[0], family[1], area, maxWidth, maxHeight,
                factor == null ? 1f : factor, coverage == null ? -1f : coverage, userScale);
    }

    /** Filas de la fila de familia para un bitmap de {@code height} filas. */
    static int anchorRowsFor(int height, float fraction) {
        if (height <= 1 || !(fraction > 0f) || fraction >= 1f) return 0;
        return Math.max(1, Math.min(height - 1, Math.round(height * fraction)));
    }

    /**
     * Cuánto se achica lo de abajo para que quepa en {@code budget} (las mismas unidades que
     * {@code natural}): nunca se agranda.
     */
    static float belowScale(float natural, float budget) {
        if (!(natural > 0f)) return 1f;
        if (!(budget > 0f)) return 0f;
        return Math.min(1f, budget / natural);
    }

    /**
     * Escala de lo de abajo de un logo apilado: los HBO apilados (Family, Pop, Xtreme) van a
     * tamaño oficial (1); el resto se achica si no cabe.
     */
    static float stackedBelowScale(boolean hboStacked, float natural, float budget) {
        return hboStacked ? 1f : belowScale(natural, budget);
    }

    /**
     * Margen de la línea «027 · …» del OSD para que quede a {@code gap} del pie visible del logo.
     * La vista del logo va centrada en su cuadro y el dibujo puede salirse de ella por abajo.
     */
    static int osdEyebrowMargin(int frameHeight, int viewHeight, int drawnTop, int drawnHeight,
                                int gap) {
        int viewTop = (frameHeight - viewHeight) / 2;
        return viewTop + drawnTop + drawnHeight + gap - frameHeight;
    }

    /** Filas de lo de abajo ya achicado; al menos 1 si queda algo. */
    static int belowRows(int height, int anchorRows, float scale) {
        if (anchorRows <= 0 || anchorRows >= height || !(scale > 0f)) return 0;
        return Math.max(1, Math.round((height - anchorRows) * scale));
    }

    /**
     * Logo con la fila de familia intacta y lo de abajo achicado a {@code scale}. El texto va
     * centrado bajo las letras en HBO y ESPN Premium y a la izquierda en ESPN 8. Se guarda uno
     * por logo y escala; con escala 1 es el mismo bitmap.
     */
    static Bitmap stackedComposite(Bitmap bitmap, int anchorRows, float scale) {
        if (bitmap == null || bitmap.isRecycled() || anchorRows <= 0
                || anchorRows >= bitmap.getHeight()) return bitmap;
        int below = belowRows(bitmap.getHeight(), anchorRows, scale);
        if (below == bitmap.getHeight() - anchorRows) return bitmap;
        Bitmap cached = STACKED_COMPOSITES.get(bitmap);
        if (cached != null && !cached.isRecycled()
                && cached.getHeight() == anchorRows + below) return cached;
        int width = bitmap.getWidth();
        Bitmap result = Bitmap.createBitmap(width, anchorRows + Math.max(0, below),
                Bitmap.Config.ARGB_8888);
        android.graphics.Canvas canvas = new android.graphics.Canvas(result);
        android.graphics.Paint paint = new android.graphics.Paint(
                android.graphics.Paint.FILTER_BITMAP_FLAG | android.graphics.Paint.ANTI_ALIAS_FLAG);
        canvas.drawBitmap(bitmap, new android.graphics.Rect(0, 0, width, anchorRows),
                new android.graphics.Rect(0, 0, width, anchorRows), paint);
        if (below > 0) {
            int belowWidth = Math.max(1, Math.round(width * (below
                    / (float) (bitmap.getHeight() - anchorRows))));
            Stacked spec = stacked(bitmap);
            int left = 0;
            if (spec != null && spec.belowAlign == BelowAlign.CENTER) {
                // Centro de las letras en píxeles del bitmap, no del lienzo familiar: el
                // cargador puede haberlo achicado y recortado.
                float sourceScale = bitmap.getHeight() / (float) spec.fileHeight;
                float center = (spec.contentLeft + spec.contentWidth / 2) * sourceScale;
                left = Math.round(center - belowWidth / 2f);
            }
            canvas.drawBitmap(bitmap,
                    new android.graphics.Rect(0, anchorRows, width, bitmap.getHeight()),
                    new android.graphics.Rect(left, anchorRows, left + belowWidth,
                            anchorRows + below), paint);
        }
        result.prepareToDraw();
        STACKED_COMPOSITES.put(bitmap, result);
        return result;
    }

    /** Escala automática para un logo que pinta {@code inkFraction} de su superficie. */
    static float autoScale(float inkFraction) {
        if (!(inkFraction > 0f)) return AUTO_SCALE_MAX;
        float value = (float) Math.pow(INK_MEDIAN_FRACTION / inkFraction, 0.25);
        return Math.max(AUTO_SCALE_MIN, Math.min(AUTO_SCALE_MAX, value));
    }

    /** Fracción pintada (alfa promedio) de un logo ya recortado; muestrea a lo más ~40 000 px. */
    static float inkCoverage(int[] argb, int width, int height) {
        return inkCoverage(argb, width, height, width);
    }

    /** Como {@link #inkCoverage(int[], int, int)}, pero solo en las primeras {@code columns}. */
    static float inkCoverage(int[] argb, int width, int height, int columns) {
        if (argb == null || width <= 0 || height <= 0 || argb.length < width * height) return -1f;
        int step = Math.max(1, (int) Math.sqrt((width * (long) height) / 40_000.0));
        double ink = 0;
        long samples = 0;
        for (int y = 0; y < height; y += step) {
            int row = y * width;
            for (int x = 0; x < Math.min(columns, width); x += step) {
                ink += (argb[row + x] >>> 24) / 255.0;
                samples++;
            }
        }
        return samples == 0 ? -1f : (float) (ink / samples);
    }

    /** Ajuste a mano de un logo (1 = sin ajuste). */
    static float userScale(String logoKey) {
        if (logoKey == null) return 1f;
        Float value = USER_SCALES.get(logoKey);
        return value == null ? 1f : value;
    }

    /** Cambia el ajuste en memoria (en vivo); 1 lo quita. Lo guarda LogoScales. */
    static void setUserScale(String logoKey, float scale) {
        if (logoKey == null) return;
        float clamped = Math.max(USER_SCALE_MIN, Math.min(USER_SCALE_MAX, scale));
        if (Math.abs(clamped - 1f) < 0.001f) USER_SCALES.remove(logoKey);
        else USER_SCALES.put(logoKey, clamped);
    }

    static void replaceUserScales(Map<String, Float> scales) {
        USER_SCALES.clear();
        if (scales == null) return;
        for (Map.Entry<String, Float> entry : scales.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null) {
                setUserScale(entry.getKey(), entry.getValue());
            }
        }
    }

    /**
     * Clave con la que se guarda el ajuste de un logo. HBO y ESPN usan una clave por familia:
     * un ajuste vale para todos sus logos y no quedan de distinto tamaño.
     */
    static String logoKey(URI logoUri) {
        if (logoUri == null) return null;
        if (isHboFamily(logoUri)) return "family:hbo";
        String family = exactFamily(logoUri);
        if ("espn".equals(family)) return "family:espn";
        if ("golden".equals(family)) return "family:golden";
        return logoUri.toString();
    }

    /** ¿Es uno de los seis logos de la familia HBO publicados en {@code hbo-familia/}? */
    static boolean isHboFamily(URI logoUri) {
        if (logoUri == null || logoUri.getPath() == null) return false;
        String path = logoUri.getPath().toLowerCase(Locale.ROOT);
        return path.contains("hbo-familia/") && HBO_FILES.containsKey(baseName(logoUri));
    }

    /** Familia exacta del logo («espn-7.png» → «espn»), o null si no es de una familia exacta. */
    static String exactFamily(URI logoUri) {
        String path = logoUri == null || logoUri.getPath() == null
                ? "" : logoUri.getPath().toLowerCase(Locale.ROOT);
        int slash = path.lastIndexOf('/');
        String name = slash >= 0 ? path.substring(slash + 1) : path;
        int dot = name.lastIndexOf('.');
        String base = (dot > 0 ? name.substring(0, dot) : name).replaceFirst("-[0-9]+$", "");
        // Golden, Golden Edge y Golden Premiere comparten lienzo y la G.
        if (path.contains("golden-familia/") && GOLDEN_FILES.contains(base)) return "golden";
        // ESPN Premium comparte las letras y el lienzo de ESPN 7.
        if ("espn-premium".equals(base)) return "espn";
        // TNT Sports Premium se mide como sus hermanos y a tamaño de archivo (718×226).
        if ("tnt-sports-premium".equals(base)) return "tnt-sports";
        return EXACT_FAMILIES.contains(base) ? base : null;
    }

    /** Nombre del archivo sin extensión en minúsculas («…/espn-8.png» → «espn-8»). */
    static String baseName(URI logoUri) {
        String path = logoUri == null || logoUri.getPath() == null
                ? "" : logoUri.getPath().toLowerCase(Locale.ROOT);
        int slash = path.lastIndexOf('/');
        String name = slash >= 0 ? path.substring(slash + 1) : path;
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    /** Texto de abajo de un logo, o null si no lleva. */
    static Below below(URI logoUri) {
        return logoUri == null ? null : BELOW.get(baseName(logoUri));
    }

    /**
     * ¿El logo es de familia (HBO, familia exacta o texto de abajo «-abajo») y su SVG debe
     * rasterizarse a tamaño de archivo? Sus medidas fijas están en píxeles del archivo,
     * igual que en el PNG.
     */
    static boolean rasterizesAtFileSize(URI logoUri) {
        if (logoUri == null) return false;
        return isHboFamily(logoUri)
                || exactFamily(logoUri) != null
                || baseName(logoUri).endsWith("-abajo");
    }

    /**
     * Destino mínimo {ancho, alto} con que se decodifican esos logos: cabe el archivo más grande
     * (718×226) y ninguno se achica antes de medirlo, que le cambiaría la proporción.
     */
    static final int[] FILE_SIZE_TARGET = {720, 230};

    /** Como {@link #rasterizesAtFileSize(URI)}, pero desde la dirección del logo como texto. */
    static boolean rasterizesAtFileSize(String url) {
        if (url == null) return false;
        try {
            return rasterizesAtFileSize(URI.create(url));
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    /** Dirección del archivo de abajo, relativa a la del logo (mismo directorio), o null. */
    static URI belowUri(URI logoUri) {
        Below spec = below(logoUri);
        if (spec == null) return null;
        String fileName = spec.fileName;
        String path = logoUri.getPath() == null
                ? "" : logoUri.getPath().toLowerCase(Locale.ROOT);
        if (path.endsWith(".svg")) {
            int dot = fileName.lastIndexOf('.');
            if (dot > 0) fileName = fileName.substring(0, dot) + ".svg";
        }
        return logoUri.resolve(fileName);
    }

    /**
     * Quita solo el margen transparente que agrega el cargador al centrar la imagen en su
     * destino. No es {@link #trim(Bitmap)}: aquí SÍ cuentan los puntos de esquina alfa 12, así
     * que se conserva entero el lienzo del archivo de abajo (alineación incluida).
     */
    static Bitmap canvasForDisplay(Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled() || !bitmap.hasAlpha()) return bitmap;
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        int[] bounds = opaqueBounds(pixels, width, height, 0);
        if (bounds == null || (bounds[0] == 0 && bounds[1] == 0
                && bounds[2] == width && bounds[3] == height)) {
            return bitmap;
        }
        return Bitmap.createBitmap(bitmap, bounds[0], bounds[1],
                bounds[2] - bounds[0], bounds[3] - bounds[1]);
    }

    /** Resultado del compuesto fila + texto de abajo, ya en píxeles de pantalla. */
    static final class BelowComposite {
        final int[] pixels;
        final int width;
        final int height;

        BelowComposite(int[] pixels, int width, int height) {
            this.pixels = pixels;
            this.width = width;
            this.height = height;
        }
    }

    /**
     * Arma el dibujo de un logo con texto aparte: copia la fila exacta sin remuestrearla y
     * agrega lo de abajo escalado con el mismo factor de pantalla por píxel de archivo
     * ({@code rowWidth / 512}), achicado si no cabe en {@code budgetPx}. El hueco no se achica.
     * Para HBO el lienzo es de 266 columnas (ver la sobrecarga con {@code canvasColumns}).
     */
    static BelowComposite composeBelow(
            int[] row, int rowWidth, int rowHeight,
            int[] below, int belowWidth, int belowHeight,
            int gapFilePx, int centerColumn, BelowAlign align, int budgetPx) {
        // ESPN usa un lienzo de 512 columnas; HBO, uno de 266.
        return composeBelow(row, rowWidth, rowHeight, below, belowWidth, belowHeight,
                gapFilePx, centerColumn, align, 512, budgetPx);
    }

    /**
     * Como el anterior, con el ancho del lienzo del archivo ({@code canvasColumns}) para pasar
     * de sus píxeles a los de pantalla. Con 512 da exactamente lo mismo que ESPN.
     */
    static BelowComposite composeBelow(
            int[] row, int rowWidth, int rowHeight,
            int[] below, int belowWidth, int belowHeight,
            int gapFilePx, int centerColumn, BelowAlign align, int canvasColumns, int budgetPx) {
        if (row == null || rowWidth <= 0 || rowHeight <= 0 || row.length < rowWidth * rowHeight) {
            return new BelowComposite(new int[0], 0, 0);
        }
        if (below == null || belowWidth <= 0 || belowHeight <= 0
                || below.length < belowWidth * belowHeight || budgetPx <= 0) {
            return new BelowComposite(row.clone(), rowWidth, rowHeight);
        }
        float k = canvasColumns > 0 ? rowWidth / (float) canvasColumns : rowWidth / 512f;
        float sourceToTarget = rowWidth / (float) belowWidth;
        float natural = belowHeight * sourceToTarget;
        int gapPx = Math.max(0, Math.round(gapFilePx * k));
        float scale = belowScale(natural, budgetPx - gapPx);
        if (!(scale > 0f)) return new BelowComposite(row.clone(), rowWidth, rowHeight);
        int belowW = Math.max(1, Math.round(belowWidth * sourceToTarget * scale));
        int belowH = Math.max(1, Math.round(belowHeight * sourceToTarget * scale));
        int left = align == BelowAlign.CENTER
                ? Math.round(centerColumn * k * (1f - scale))
                : 0;
        return stackBelow(row, rowWidth, rowHeight, below, belowWidth, belowHeight,
                belowW, belowH, left, gapPx);
    }

    /**
     * Las dos filas de la Guía como en el mockup aprobado: lo de abajo ocupa el 60 % del ancho
     * de la fila (sin pasar de la mitad de su alto), centrado y a {@code gapPx}.
     */
    static BelowComposite composeGuideBelow(int[] row, int rowWidth, int rowHeight,
                                            int[] below, int belowWidth, int belowHeight,
                                            int gapPx) {
        float scale = Math.min(rowWidth * GUIDE_BELOW_WIDTH / belowWidth,
                rowHeight * GUIDE_BELOW_HEIGHT / belowHeight);
        // A 1080p da los 92×8 px («THE OCHO») y 92×13 (PREMIUM) del mockup.
        int belowW = Math.max(1, Math.round(belowWidth * scale));
        int belowH = Math.max(1, (int) (belowHeight * scale));
        return stackBelow(row, rowWidth, rowHeight, below, belowWidth, belowHeight,
                belowW, belowH, (rowWidth - belowW) / 2, gapPx);
    }

    /** Copia la fila sin remuestrearla y pone debajo lo de abajo a {@code belowW}×{@code belowH}. */
    private static BelowComposite stackBelow(int[] row, int rowWidth, int rowHeight,
                                             int[] below, int belowWidth, int belowHeight,
                                             int belowW, int belowH, int left, int gapPx) {
        int width = Math.max(rowWidth, left + belowW);
        int height = rowHeight + gapPx + belowH;
        int[] output = new int[width * height];
        for (int y = 0; y < rowHeight; y++) {
            System.arraycopy(row, y * rowWidth, output, y * width, rowWidth);
        }
        int[] scaled = LogoScaler.areaDownscale(below, belowWidth, belowHeight, belowW, belowH);
        int top = rowHeight + gapPx;
        for (int y = 0; y < belowH; y++) {
            int source = y * belowW;
            int destination = (top + y) * width + left;
            for (int x = 0; x < belowW; x++) {
                output[destination + x] = scaled[source + x];
            }
        }
        return new BelowComposite(output, width, height);
    }

    /**
     * Medidas {ancho, alto} del archivo de un HBO sin texto debajo (hbo, hbo-2, hbo-plus), o
     * null si no es de la fila o si es apilado (familia, pop, xtreme).
     */
    static int[] hboRowFile(Bitmap bitmap) {
        if (bitmap == null || STACKED_BITMAPS.get(bitmap) != null) return null;
        return HBO_BITMAPS.get(bitmap);
    }

    /** ¿El bitmap recortado es de la familia HBO (con o sin texto de abajo)? */
    static boolean isHboBitmap(Bitmap bitmap) {
        return bitmap != null && HBO_BITMAPS.containsKey(bitmap);
    }

    /** Medidas {ancho, alto} del archivo de cualquier HBO, o null si no es de la familia. */
    static int[] hboFileSize(Bitmap bitmap) {
        return bitmap == null ? null : HBO_BITMAPS.get(bitmap);
    }

    /**
     * Escala de pantalla por píxel del archivo para la fila HBO: alto de las letras dividido
     * por el lienzo de hbo.png (110). Es la misma para hbo, hbo-2 y hbo-plus. Solo la usa la
     * Guía, que no corrige por tinta (ver {@link #guideSize}).
     */
    static float guideHboRowScale(Bitmap bitmap, float area, float maxWidth, float maxHeight) {
        Float factor = WIDTH_FACTORS.get(bitmap);
        String key = LOGO_KEYS.get(bitmap);
        return hboRowSize(area, maxWidth, maxHeight,
                factor == null ? 1f : factor, -1f, userScale(key))[1] / HBO_CANVAS_HEIGHT;
    }

    private static final class HboRender {
        final int letterWidth;
        final int letterHeight;
        final int suffixWidth;
        final int suffixHeight;
        final Bitmap bitmap;

        HboRender(int letterWidth, int letterHeight, int suffixWidth, int suffixHeight,
                Bitmap bitmap) {
            this.letterWidth = letterWidth;
            this.letterHeight = letterHeight;
            this.suffixWidth = suffixWidth;
            this.suffixHeight = suffixHeight;
            this.bitmap = bitmap;
        }
    }

    private static final class HboStackedRender {
        final int letterWidth;
        final int letterHeight;
        final int budgetPx;
        final Bitmap bitmap;

        HboStackedRender(int letterWidth, int letterHeight, int budgetPx, Bitmap bitmap) {
            this.letterWidth = letterWidth;
            this.letterHeight = letterHeight;
            this.budgetPx = budgetPx;
            this.bitmap = bitmap;
        }
    }

    /**
     * Fila HBO lista para dibujar 1:1: letras comunes (columnas 0–265 del archivo) escaladas
     * a {@code letterWidth}×{@code letterHeight} y, si hay, el sufijo («2» o «+») pegado a la
     * derecha sin espacio. Se guarda por bitmap y tamaño.
     */
    static Bitmap hboRowForDisplay(Bitmap bitmap, int letterWidth, int letterHeight,
            int suffixWidth, int suffixHeight) {
        if (bitmap == null || bitmap.isRecycled()) return bitmap;
        synchronized (HBO_RENDERS) {
            HboRender cached = HBO_RENDERS.get(bitmap);
            if (cached != null && !cached.bitmap.isRecycled()
                    && cached.letterWidth == letterWidth && cached.letterHeight == letterHeight
                    && cached.suffixWidth == suffixWidth && cached.suffixHeight == suffixHeight) {
                return cached.bitmap;
            }
        }
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        BelowComposite composite = composeHboRow(pixels, width, height,
                letterWidth, letterHeight, suffixWidth, suffixHeight);
        if (composite.width <= 0 || composite.height <= 0) return bitmap;
        Bitmap result = Bitmap.createBitmap(composite.pixels, composite.width, composite.height,
                Bitmap.Config.ARGB_8888);
        result.prepareToDraw();
        synchronized (HBO_RENDERS) {
            HBO_RENDERS.put(bitmap, new HboRender(letterWidth, letterHeight, suffixWidth,
                    suffixHeight, result));
        }
        return result;
    }

    /**
     * HBO apilado de la Guía listo para dibujar 1:1: las letras salen exactamente iguales a
     * las de HBO (misma escala y lugar) y el texto de abajo se agrega debajo, achicado si no
     * cabe. Se guarda por bitmap y tamaño.
     */
    static Bitmap hboStackedForDisplay(Bitmap bitmap, int letterWidth, int letterHeight,
            int budgetPx) {
        if (bitmap == null || bitmap.isRecycled()) return bitmap;
        Stacked spec = STACKED_BITMAPS.get(bitmap);
        int[] file = HBO_BITMAPS.get(bitmap);
        if (spec == null || file == null || letterWidth <= 0 || letterHeight <= 0) return bitmap;
        synchronized (HBO_STACKED_RENDERS) {
            HboStackedRender cached = HBO_STACKED_RENDERS.get(bitmap);
            if (cached != null && !cached.bitmap.isRecycled()
                    && cached.letterWidth == letterWidth && cached.letterHeight == letterHeight
                    && cached.budgetPx == budgetPx) {
                return cached.bitmap;
            }
        }
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        BelowComposite composite = composeHboStacked(pixels, width, height, file[1],
                spec.rowRows, spec.splitRow, letterWidth, letterHeight,
                HBO_STACKED_GAP_FILE_PX, HBO_CANVAS_WIDTH / 2, budgetPx);
        if (composite.width <= 0 || composite.height <= 0) return bitmap;
        Bitmap result = Bitmap.createBitmap(composite.pixels, composite.width, composite.height,
                Bitmap.Config.ARGB_8888);
        result.prepareToDraw();
        synchronized (HBO_STACKED_RENDERS) {
            HBO_STACKED_RENDERS.put(bitmap,
                    new HboStackedRender(letterWidth, letterHeight, budgetPx, result));
        }
        return result;
    }

    /**
     * Compone la fila HBO desde los píxeles del archivo ya recortado: las letras son las
     * columnas 0–265 y el sufijo las siguientes. Ambas partes se reescalan por separado con
     * el mismo factor de pantalla, así las letras de HBO, HBO 2 y HBO Plus quedan idénticas.
     */
    static BelowComposite composeHboRow(
            int[] source, int sourceWidth, int sourceHeight,
            int letterWidth, int letterHeight, int suffixWidth, int suffixHeight) {
        if (source == null || sourceWidth <= 0 || sourceHeight <= 0
                || source.length < sourceWidth * sourceHeight
                || letterWidth <= 0 || letterHeight <= 0) {
            return new BelowComposite(new int[0], 0, 0);
        }
        int letterColumns = Math.max(1, Math.min(sourceWidth,
                Math.round(HBO_CANVAS_WIDTH * sourceHeight / (float) HBO_CANVAS_HEIGHT)));
        int[] letters = new int[letterColumns * sourceHeight];
        for (int y = 0; y < sourceHeight; y++) {
            System.arraycopy(source, y * sourceWidth, letters, y * letterColumns, letterColumns);
        }
        int[] scaledLetters = LogoScaler.areaDownscale(
                letters, letterColumns, sourceHeight, letterWidth, letterHeight);
        int suffixColumns = Math.max(0, sourceWidth - letterColumns);
        int scaledSuffixWidth = suffixColumns > 0 ? Math.max(0, suffixWidth) : 0;
        int[] scaledSuffix = null;
        if (scaledSuffixWidth > 0 && suffixHeight > 0) {
            int[] suffix = new int[suffixColumns * sourceHeight];
            for (int y = 0; y < sourceHeight; y++) {
                System.arraycopy(source, y * sourceWidth + letterColumns, suffix,
                        y * suffixColumns, suffixColumns);
            }
            scaledSuffix = LogoScaler.areaDownscale(
                    suffix, suffixColumns, sourceHeight, scaledSuffixWidth, suffixHeight);
        }
        int width = letterWidth + (scaledSuffix == null ? 0 : scaledSuffixWidth);
        int height = Math.max(letterHeight, scaledSuffix == null ? 0 : suffixHeight);
        int[] output = new int[width * height];
        int letterTop = (height - letterHeight) / 2;
        for (int y = 0; y < letterHeight; y++) {
            System.arraycopy(scaledLetters, y * letterWidth, output,
                    (letterTop + y) * width, letterWidth);
        }
        if (scaledSuffix != null) {
            int suffixTop = (height - suffixHeight) / 2;
            for (int y = 0; y < suffixHeight; y++) {
                System.arraycopy(scaledSuffix, y * scaledSuffixWidth, output,
                        (suffixTop + y) * width + letterWidth, scaledSuffixWidth);
            }
        }
        return new BelowComposite(output, width, height);
    }

    /**
     * Compone un HBO apilado (Family, Pop, Xtreme). Las letras salen de las filas 0..rowRows y
     * las columnas del lienzo (266), es decir, lo mismo que HBO: por eso quedan idénticas. El
     * texto de abajo va desde {@code splitRow} hasta el final, con el mismo factor por píxel
     * del archivo, centrado bajo las letras y achicado solo si no cabe en {@code budgetPx}.
     */
    static BelowComposite composeHboStacked(
            int[] source, int sourceWidth, int sourceHeight, int fileHeight,
            int rowRows, int splitRow, int letterWidth, int letterHeight,
            int gapFilePx, int centerColumn, int budgetPx) {
        if (source == null || sourceWidth <= 0 || sourceHeight <= 0 || fileHeight <= 0
                || source.length < sourceWidth * sourceHeight
                || letterWidth <= 0 || letterHeight <= 0) {
            return new BelowComposite(new int[0], 0, 0);
        }
        int letterRows = Math.max(1, Math.min(sourceHeight,
                Math.round(rowRows * sourceHeight / (float) fileHeight)));
        int letterColumns = Math.max(1, Math.round(
                HBO_CANVAS_WIDTH * letterRows / (float) HBO_CANVAS_HEIGHT));
        int[] letters = new int[letterColumns * letterRows];
        int copyColumns = Math.min(sourceWidth, letterColumns);
        for (int y = 0; y < letterRows; y++) {
            System.arraycopy(source, y * sourceWidth, letters, y * letterColumns, copyColumns);
        }
        BelowComposite row = composeHboRow(letters, letterColumns, letterRows,
                letterWidth, letterHeight, 0, 0);
        if (row.width <= 0) return new BelowComposite(new int[0], 0, 0);
        int splitRows = Math.max(0, Math.min(sourceHeight,
                Math.round(splitRow * sourceHeight / (float) fileHeight)));
        int belowHeight = sourceHeight - splitRows;
        if (belowHeight <= 0) {
            return new BelowComposite(row.pixels.clone(), row.width, row.height);
        }
        int[] below = new int[sourceWidth * belowHeight];
        for (int y = 0; y < belowHeight; y++) {
            System.arraycopy(source, (splitRows + y) * sourceWidth, below,
                    y * sourceWidth, sourceWidth);
        }
        return composeBelow(row.pixels, row.width, row.height,
                below, sourceWidth, belowHeight, gapFilePx, centerColumn, BelowAlign.CENTER,
                HBO_CANVAS_WIDTH, budgetPx);
    }

    /** Factor de ancho de familia según el archivo: «…-uhd.png» → {@link #UHD_WIDTH_FACTOR}. */
    static float familyWidthFactor(URI logoUri) {
        String path = logoUri == null || logoUri.getPath() == null
                ? "" : logoUri.getPath().toLowerCase(Locale.ROOT);
        int slash = path.lastIndexOf('/');
        String name = slash >= 0 ? path.substring(slash + 1) : path;
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        return base.endsWith("-uhd") ? UHD_WIDTH_FACTOR : 1f;
    }

    /**
     * Recorta como {@link #trim(Bitmap, URI)} y deja pedida la subida a la GPU (0.6.82): se
     * llama en el hilo de fondo y así el cuadro que muestra el logo no espera esa subida (en
     * la Hisense era lo más pesado al zapear). Sin mipmaps: el achicado va en la CPU.
     */
    static Bitmap trimForDisplay(Bitmap bitmap, URI logoUri) {
        Bitmap trimmed = trim(bitmap, logoUri);
        if (trimmed != null && !trimmed.isRecycled()) trimmed.prepareToDraw();
        return trimmed;
    }

    /**
     * Bitmap de exactamente {@code w}×{@code h} para dibujar 1:1 sobre la pantalla, hecho con
     * {@link LogoScaler#toSize} y memorizado por bitmap recortado. Si el guardado no mide el
     * tamaño pedido (por ejemplo, cambió el ajuste a mano), se rehace.
     */
    static Bitmap exactForDisplay(Bitmap trimmed, int w, int h) {
        if (trimmed == null || trimmed.isRecycled() || w <= 0 || h <= 0) return trimmed;
        synchronized (EXACT_RENDERS) {
            Bitmap cached = EXACT_RENDERS.get(trimmed);
            if (cached != null && !cached.isRecycled()
                    && cached.getWidth() == w && cached.getHeight() == h) {
                return cached;
            }
            Bitmap exact = LogoScaler.toSize(trimmed, w, h);
            if (exact != null && !exact.isRecycled()) exact.prepareToDraw();
            if (exact == trimmed) EXACT_RENDERS.remove(trimmed);
            else EXACT_RENDERS.put(trimmed, exact);
            return exact;
        }
    }

    /**
     * Región de las letras que se mide para la tinta, en píxeles del bitmap ya recortado:
     * {columnas, filas}. HBO mide solo sus letras (0–265 × 0–109 del archivo); los apilados de
     * ESPN, la marca común (384 columnas) y su fila de letras; las familias exactas, su marca.
     */
    static int[] inkRegion(int width, int height, URI logoUri, Stacked stackedSpec) {
        if (width <= 0 || height <= 0) return new int[] {0, 0};
        int columns;
        int rows;
        if (isHboFamily(logoUri)) {
            int[] file = HBO_FILES.get(baseName(logoUri));
            // La escala sale del alto: al recortar pueden desaparecer columnas transparentes
            // de la derecha, pero las letras siguen empezando en la columna 0.
            rows = scaleDimension(HBO_CANVAS_HEIGHT, height, file[1]);
            columns = scaleDimension(HBO_CANVAS_WIDTH, height, file[1]);
        } else if (stackedSpec != null) {
            rows = Math.max(1, Math.round(stackedSpec.rowRows(height)));
            columns = scaleDimension(stackedSpec.inkColumns(), height, stackedSpec.fileHeight);
        } else {
            String family = exactFamily(logoUri);
            rows = height;
            columns = family != null
                    ? Math.max(1, Math.round(width * brandFraction(family)))
                    : width;
        }
        return new int[] {Math.max(1, Math.min(width, columns)),
                Math.max(1, Math.min(height, rows))};
    }

    private static int scaleDimension(int value, int actual, int file) {
        if (file <= 0) return actual;
        return Math.max(1, Math.round(value * actual / (float) file));
    }

    /** Recorta y recuerda el factor de familia del logo (por su nombre de archivo). */
    static Bitmap trim(Bitmap bitmap, URI logoUri) {
        boolean family = exactFamily(logoUri) != null;
        boolean hbo = isHboFamily(logoUri);
        Stacked stackedSpec = STACKED.get(baseName(logoUri));
        Bitmap trimmed = (family || hbo) ? trim(bitmap, 0) : trim(bitmap);
        float factor = familyWidthFactor(logoUri);
        if (trimmed != null && factor > 1f) WIDTH_FACTORS.put(trimmed, factor);
        int anchorRows = trimmed == null || stackedSpec == null
                ? 0 : stackedSpec.splitRows(trimmed.getHeight());
        if (anchorRows > 0) STACKED_BITMAPS.put(trimmed, stackedSpec);
        if (hbo && trimmed != null) HBO_BITMAPS.put(trimmed, HBO_FILES.get(baseName(logoUri)));
        if (trimmed != null && !trimmed.isRecycled()) {
            String key = logoKey(logoUri);
            if (key != null) LOGO_KEYS.put(trimmed, key);
            float coverage = 1f;
            if (trimmed.hasAlpha()) {
                int width = trimmed.getWidth();
                int[] region = inkRegion(width, trimmed.getHeight(), logoUri, stackedSpec);
                int[] pixels = new int[width * region[1]];
                trimmed.getPixels(pixels, 0, width, 0, 0, width, region[1]);
                coverage = inkCoverage(pixels, width, region[1], region[0]);
            }
            if (coverage >= 0f) COVERAGE.put(trimmed, coverage);
        }
        return trimmed;
    }

    /** Devuelve el logo sin borde transparente (el mismo bitmap si no hay nada que recortar). */
    static Bitmap trim(Bitmap bitmap) {
        return trim(bitmap, ALPHA_THRESHOLD);
    }

    private static Bitmap trim(Bitmap bitmap, int alphaThreshold) {
        if (bitmap == null || bitmap.isRecycled() || !bitmap.hasAlpha()) return bitmap;
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int[] pixels = new int[width * height];
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height);
        int[] bounds = opaqueBounds(pixels, width, height, alphaThreshold);
        if (bounds == null
                || (bounds[0] == 0 && bounds[1] == 0 && bounds[2] == width && bounds[3] == height)) {
            return bitmap;
        }
        return Bitmap.createBitmap(bitmap, bounds[0], bounds[1],
                bounds[2] - bounds[0], bounds[3] - bounds[1]);
    }
}
