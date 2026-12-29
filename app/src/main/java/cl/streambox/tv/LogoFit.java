package cl.streambox.tv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;

import java.net.URI;
import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tamaño de logos por volumen visible (propuesta de logos 5, 2026-12-29).
 *
 * Cada logo completo —incluidas las segundas filas y los sufijos— ocupa hasta 1.000 dp² en la
 * Guía y 2.250 dp² en el OSD, dentro de una caja de 78×28 dp y 117×42 dp. Si al llegar al
 * volumen se sale del ancho o del alto, se achica entero sin deformar. Antes de medir se
 * recorta el aire transparente que traen algunos archivos; las familias que comparten lienzo
 * (ESPN, TNT Sports, Eurosport, HBO, Golden) se recortan solo en sus bordes vacíos para no
 * cambiar de proporción.
 */
final class LogoFit {
    /** Escala histórica que conserva la geometría de la celda de logos de la Guía. */
    static final float LOGO_SCALE = 1.3f;
    static final float GUIDE_LOGO_VOLUME_DP2 = 1000f;
    static final float GUIDE_LOGO_MAX_WIDTH_DP = 78f;
    static final float GUIDE_LOGO_MAX_HEIGHT_DP = 28f;
    static final float OSD_LOGO_VOLUME_DP2 = 2250f;
    static final float OSD_LOGO_MAX_WIDTH_DP = 117f;
    static final float OSD_LOGO_MAX_HEIGHT_DP = 42f;

    /** Alfa mínimo para considerar un píxel parte del logo. */
    private static final int ALPHA_THRESHOLD = 16;
    /**
     * Logos «…-uhd»: son su logo normal más la caja «UHD», ~30 % más anchos. Deben verse igual
     * de altos que su versión normal y solo más largos, así que su alto se calcula como si no
     * tuvieran esa caja.
     */
    static final float UHD_WIDTH_FACTOR = 1.30f;
    private static final Map<Bitmap, Float> WIDTH_FACTORS =
            Collections.synchronizedMap(new WeakHashMap<>());

    /** Familias que comparten canvas y marca; se recortan solo si no tienen nada de tinta. */
    static final Set<String> EXACT_FAMILIES = Set.of("espn", "tnt-sports", "eurosport");
    static final Set<String> GOLDEN_FILES = Set.of("golden", "golden-edge", "golden-premier");

    /**
     * Texto que va en un archivo aparte, bajo la fila de la familia exacta (ESPN 8 The Ocho y
     * ESPN Premium). La fila es la misma de ESPN 7; el logo se mide y se dibuja como un solo
     * lockup con la fila y el texto debajo, a la proporción de sus archivos.
     */
    static final class Below {
        /** Archivo del texto, en el mismo directorio que el logo. */
        final String fileName;
        /** Hueco entre la fila de letras y el texto, en píxeles del archivo. */
        final int gap;
        final BelowAlign align;
        /** Columna del lienzo (512) sobre la que se centra si {@link #align} es CENTER. */
        final int centerColumn;
        /** Medidas del archivo de abajo; el lockup completo usa su proporción y el hueco. */
        final int fileWidth;
        final int fileHeight;

        Below(String fileName, int gap, BelowAlign align, int centerColumn,
              int fileWidth, int fileHeight) {
            this.fileName = fileName;
            this.gap = gap;
            this.align = align;
            this.centerColumn = centerColumn;
            this.fileWidth = fileWidth;
            this.fileHeight = fileHeight;
        }
    }

    /** Archivos de abajo, por nombre base del logo. */
    static final Map<String, Below> BELOW = Map.of(
            "espn-8", new Below("espn-8-abajo.png", 28, BelowAlign.LEFT, 0, 512, 50),
            "espn-premium", new Below("espn-premium-abajo.png", 28, BelowAlign.CENTER, 196,
                    512, 75));
    private static final Map<Bitmap, Below> BELOW_BITMAPS =
            Collections.synchronizedMap(new WeakHashMap<>());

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

    /** Alineación del texto de abajo en un logo apilado. */
    enum BelowAlign { LEFT, CENTER }

    private static final Map<Bitmap, String> LOGO_KEYS =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Bitmap, Boolean> DARK_INK =
            Collections.synchronizedMap(new WeakHashMap<>());
    private static final Map<Bitmap, Bitmap> EXACT_RENDERS =
            Collections.synchronizedMap(new WeakHashMap<>());

    private static final Map<String, Float> USER_SCALES = new ConcurrentHashMap<>();
    static final float USER_SCALE_MIN = 0.5f;
    static final float USER_SCALE_MAX = 1.6f;

    /** Destino mínimo {ancho, alto} con que se decodifican las familias: 718×226 es el mayor. */
    static final int[] FILE_SIZE_TARGET = {720, 230};

    private LogoFit() {}

    // ---------------------------------------------------------------------------------------
    // Regla de volumen
    // ---------------------------------------------------------------------------------------

    /**
     * Tamaño {ancho, alto} con el volumen visible objetivo y la caja máxima, sin deformar.
     * Si al llegar al volumen se supera el alto o el ancho, el logo se achica entero hasta
     * entrar en la caja. {@code familyWidthFactor} conserva la regla de los logos UHD (mismo
     * alto que su versión normal, más anchos).
     */
    static float[] volumeSize(int width, int height, float volume,
                              float maxWidth, float maxHeight) {
        return volumeSize(width, height, volume, maxWidth, maxHeight, 1f);
    }

    static float[] volumeSize(int width, int height, float volume,
                              float maxWidth, float maxHeight, float familyWidthFactor) {
        if (width <= 0 || height <= 0 || volume <= 0f
                || maxWidth <= 0f || maxHeight <= 0f) {
            return new float[] {0f, 0f};
        }
        return volumeSizeForAspect(width / (float) height, volume, maxWidth, maxHeight,
                familyWidthFactor);
    }

    private static float[] volumeSizeForAspect(float aspect, float volume,
                                               float maxWidth, float maxHeight,
                                               float familyWidthFactor) {
        if (!(aspect > 0f) || !(volume > 0f) || !(maxWidth > 0f) || !(maxHeight > 0f)) {
            return new float[] {0f, 0f};
        }
        float factor = familyWidthFactor >= 1f ? familyWidthFactor : 1f;
        float h = (float) Math.sqrt(volume * factor / aspect);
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

    /**
     * Tamaño en pantalla de un logo con la regla de volumen: usa el bitmap completo (marca
     * visible), el factor UHD guardado en {@link #WIDTH_FACTORS} y el ajuste a mano del logo.
     * No hay corrección por tinta: el área visible manda.
     */
    static float[] logoSize(Bitmap bitmap, float volume, float maxWidth, float maxHeight) {
        if (bitmap == null || bitmap.isRecycled() || bitmap.getWidth() <= 0
                || bitmap.getHeight() <= 0) {
            return new float[] {0f, 0f};
        }
        float scale = userScale(LOGO_KEYS.get(bitmap));
        Float factor = WIDTH_FACTORS.get(bitmap);
        return volumeSize(bitmap.getWidth(), bitmap.getHeight(),
                volume * scale * scale, maxWidth * scale, maxHeight * scale,
                factor == null ? 1f : factor);
    }

    /** Medidas finales de un lockup (fila + texto de abajo), en píxeles de pantalla. */
    static final class FittedLockup {
        final int width;
        final int height;
        final int rowHeight;
        final int belowHeight;
        final int gap;

        FittedLockup(int width, int height, int rowHeight, int belowHeight, int gap) {
            this.width = width;
            this.height = height;
            this.rowHeight = rowHeight;
            this.belowHeight = belowHeight;
            this.gap = gap;
        }
    }

    /**
     * Proporción del lockup completo: fila + hueco del archivo + texto. Los dos archivos de
     * ESPN comparten el lienzo de 512 columnas; el hueco se mide como fracción de ese ancho.
     */
    static float lockupAspect(int rowWidth, int rowHeight, Below spec) {
        if (rowWidth <= 0 || rowHeight <= 0 || spec == null
                || spec.fileWidth <= 0 || spec.fileHeight <= 0) {
            return 0f;
        }
        float rowAspect = rowWidth / (float) rowHeight;
        float belowAspect = spec.fileWidth / (float) spec.fileHeight;
        float gapFraction = spec.gap / (float) spec.fileWidth;
        return 1f / (1f / rowAspect + gapFraction + 1f / belowAspect);
    }

    /** Tamaño del lockup completo (sin ajuste a mano) para probar la geometría pura. */
    static float[] lockupSize(int rowWidth, int rowHeight, Below spec,
                              float volume, float maxWidth, float maxHeight) {
        return volumeSizeForAspect(lockupAspect(rowWidth, rowHeight, spec),
                volume, maxWidth, maxHeight, 1f);
    }

    /**
     * Ajusta un logo con segunda fila (ESPN 8 The Ocho, ESPN Premium) como un solo lockup:
     * fila + hueco del archivo + texto, todo escalado con la misma proporción. El tope de
     * volumen y la caja se aplican al conjunto.
     */
    static FittedLockup fitLockup(Bitmap row, Below spec,
                                  float volume, float maxWidth, float maxHeight) {
        if (row == null || row.isRecycled() || spec == null || row.getWidth() <= 0
                || row.getHeight() <= 0 || spec.fileWidth <= 0 || spec.fileHeight <= 0) {
            return null;
        }
        float rowAspect = row.getWidth() / (float) row.getHeight();
        float belowAspect = spec.fileWidth / (float) spec.fileHeight;
        float gapFraction = spec.gap / (float) spec.fileWidth;
        float totalAspect = lockupAspect(row.getWidth(), row.getHeight(), spec);
        float scale = userScale(LOGO_KEYS.get(row));
        Float factor = WIDTH_FACTORS.get(row);
        float[] total = volumeSizeForAspect(totalAspect,
                volume * scale * scale, maxWidth * scale, maxHeight * scale,
                factor == null ? 1f : factor);
        if (!(total[0] > 0f) || !(total[1] > 0f)) return null;
        int width = Math.max(1, Math.round(total[0]));
        int rowHeight = Math.max(1, Math.round(width / rowAspect));
        int belowHeight = Math.max(1, Math.round(width / belowAspect));
        int gap = Math.max(0, Math.round(width * gapFraction));
        return new FittedLockup(width, rowHeight + gap + belowHeight, rowHeight, belowHeight, gap);
    }

    /**
     * Compone en un solo bitmap la fila y el texto de abajo a las medidas del lockup. Si el
     * texto todavía no llegó, deja la fila en su tamaño final y el hueco de abajo vacío.
     */
    static Bitmap composeLockup(Bitmap row, Bitmap below, FittedLockup lockup) {
        if (row == null || row.isRecycled() || lockup == null
                || lockup.width <= 0 || lockup.height <= 0) {
            return null;
        }
        Bitmap output = Bitmap.createBitmap(lockup.width, lockup.height,
                Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(output);
        Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        Bitmap scaledRow = LogoScaler.toSize(row, lockup.width, lockup.rowHeight);
        if (scaledRow != null) canvas.drawBitmap(scaledRow, 0f, 0f, paint);
        if (below != null && !below.isRecycled()) {
            Bitmap scaledBelow = LogoScaler.toSize(below, lockup.width, lockup.belowHeight);
            if (scaledBelow != null) {
                canvas.drawBitmap(scaledBelow, 0f, lockup.rowHeight + lockup.gap, paint);
            }
        }
        output.prepareToDraw();
        return output;
    }

    // ---------------------------------------------------------------------------------------
    // Nombres, familias y archivos
    // ---------------------------------------------------------------------------------------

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

    /** ¿Es uno de los seis logos de la familia HBO publicados en {@code hbo-familia/}? */
    static boolean isHboFamily(URI logoUri) {
        if (logoUri == null || logoUri.getPath() == null) return false;
        String path = logoUri.getPath().toLowerCase(Locale.ROOT);
        return path.contains("hbo-familia/") && HBO_FILES.containsKey(baseName(logoUri));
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

    /**
     * Clave con la que se guarda el ajuste de un logo. HBO y ESPN usan una clave por familia:
     * un ajuste vale para todos sus logos. Golden también; TNT Sports y Eurosport usan su URI.
     */
    static String logoKey(URI logoUri) {
        if (logoUri == null) return null;
        if (isHboFamily(logoUri)) return "family:hbo";
        String family = exactFamily(logoUri);
        if ("espn".equals(family)) return "family:espn";
        if ("golden".equals(family)) return "family:golden";
        return logoUri.toString();
    }

    /** Texto de abajo de un logo, o null si no lleva. */
    static Below below(URI logoUri) {
        return logoUri == null ? null : BELOW.get(baseName(logoUri));
    }

    /** Texto de abajo que corresponde a un bitmap de fila ya recortado, o null. */
    static Below belowFor(Bitmap bitmap) {
        return bitmap == null ? null : BELOW_BITMAPS.get(bitmap);
    }

    /**
     * En la Guía, CHV se muestra horizontal: su logo vertical del catálogo se gira 90° horario.
     * Es el único logo con esta orientación y solo aplica a la Guía; el OSD lo sigue usando
     * vertical.
     */
    static boolean rotatesInGuide(URI logoUri) {
        return "chv".equals(baseName(logoUri));
    }

    /**
     * Deja listo un logo para la Guía: si es CHV, lo gira 90° horario y conserva los metadatos
     * de tamaño (ajuste a mano, factor UHD) y de texto de abajo.
     */
    static Bitmap forGuideDisplay(Bitmap trimmed, URI logoUri) {
        if (trimmed == null || trimmed.isRecycled() || !rotatesInGuide(logoUri)) return trimmed;
        Matrix matrix = new Matrix();
        matrix.postRotate(90f);
        Bitmap rotated = Bitmap.createBitmap(trimmed, 0, 0, trimmed.getWidth(),
                trimmed.getHeight(), matrix, true);
        if (rotated == null || rotated.isRecycled()) return trimmed;
        Float widthFactor = WIDTH_FACTORS.get(trimmed);
        if (widthFactor != null) WIDTH_FACTORS.put(rotated, widthFactor);
        String key = LOGO_KEYS.get(trimmed);
        if (key != null) LOGO_KEYS.put(rotated, key);
        Below belowSpec = BELOW_BITMAPS.get(trimmed);
        if (belowSpec != null) BELOW_BITMAPS.put(rotated, belowSpec);
        rotated.prepareToDraw();
        return rotated;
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

    /** Como {@link #rasterizesAtFileSize(URI)}, pero desde la dirección del logo como texto. */
    static boolean rasterizesAtFileSize(String url) {
        if (url == null) return false;
        try {
            return rasterizesAtFileSize(URI.create(url));
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    // ---------------------------------------------------------------------------------------
    // Recorte y render
    // ---------------------------------------------------------------------------------------

    /** Recorte {izquierda, arriba, derecha, abajo} (exclusivo) sin bordes transparentes, o null. */
    static int[] opaqueBounds(int[] argb, int width, int height) {
        return opaqueBounds(argb, width, height, ALPHA_THRESHOLD);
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

    /**
     * Recorta como {@link #trim(Bitmap, URI)} y deja pedida la subida a la GPU (0.6.82): se
     * llama en el hilo de fondo y así el cuadro que muestra el logo no espera esa subida.
     */
    static Bitmap trimForDisplay(Bitmap bitmap, URI logoUri) {
        Bitmap trimmed = trim(bitmap, logoUri);
        if (trimmed != null && !trimmed.isRecycled()) trimmed.prepareToDraw();
        return trimmed;
    }

    /** Recorta y recuerda el factor de familia del logo (por su nombre de archivo). */
    static Bitmap trim(Bitmap bitmap, URI logoUri) {
        boolean family = exactFamily(logoUri) != null;
        boolean hbo = isHboFamily(logoUri);
        Bitmap trimmed = (family || hbo) ? trim(bitmap, 0) : trim(bitmap);
        float factor = familyWidthFactor(logoUri);
        if (trimmed != null && factor > 1f) WIDTH_FACTORS.put(trimmed, factor);
        if (trimmed != null && !trimmed.isRecycled()) {
            Below belowSpec = below(logoUri);
            if (belowSpec != null) BELOW_BITMAPS.put(trimmed, belowSpec);
            String key = logoKey(logoUri);
            if (key != null) LOGO_KEYS.put(trimmed, key);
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

    /**
     * Bitmap de exactamente {@code w}×{@code h} para dibujar 1:1 sobre la pantalla, hecho con
     * {@link LogoScaler#toSize} y memorizado por bitmap recortado.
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
     * Margen de la línea «027 · …» del OSD para que quede a {@code gap} del pie visible del
     * logo. La vista del logo va centrada en su cuadro y el dibujo puede salirse de ella.
     */
    static int osdEyebrowMargin(int frameHeight, int viewHeight, int drawnTop, int drawnHeight,
                                int gap) {
        int viewTop = (frameHeight - viewHeight) / 2;
        return viewTop + drawnTop + drawnHeight + gap - frameHeight;
    }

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
}
