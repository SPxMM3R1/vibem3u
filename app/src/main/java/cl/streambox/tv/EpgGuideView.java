package cl.streambox.tv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RecordingCanvas;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Guía completa a pantalla completa, dibujada en un solo canvas, con la línea «Flotante
 * minimalista» (0.5.96, `DISENO.md`): todo es texto sobre una sola capa oscura que deja ver el
 * video arriba a la derecha. Arriba «GUÍA», los filtros como texto y la hora; luego el detalle
 * del programa enfocado; debajo el eje de horas y las filas: número y logo del canal a la
 * izquierda y los programas como texto alineados al eje de horas, sobre
 * {@link EpgGuideNavigator#WINDOW_MILLIS}. Sin cajas, rieles ni puntos: el foco es solo el título
 * blanco en negrita (y el número del canal apenas más grande) y lo que está al aire lleva su
 * horario en cian con el mismo formato que los demás.
 */
public final class EpgGuideView extends View implements GuideSurface {
    /** Datos que la guía lee por fila (canal). */
    interface Source {
        int rowCount();
        String number(int row);
        String name(int row);
        /** Categoría del canal (grupo de la lista); vacío si no tiene. */
        String category(int row);
        /** Logo del canal si ya está cargado; si no, la fuente lo pide y redibuja la guía. */
        Bitmap logo(int row);
        /** Texto de abajo del logo si ya está cargado; null si no lleva o aún no llega. */
        Bitmap logoBelow(int row);
        /** Texto que va aparte bajo la fila (ESPN 8/Premium); null si no lleva. */
        LogoFit.Below logoBelowSpec(int row);
        List<EpgProgramme> programmes(int row, long fromMillis, long toMillis);
        int playingRow();
        /** True si el programa tiene un recordatorio (se dibuja un anillo cian). */
        boolean hasReminder(int row, EpgProgramme programme);
        /** Filtros de categoría; el primero es «Todos». */
        List<String> filters();
        int selectedFilter();
        /** True mientras el foco está en la fila de filtros. */
        boolean filtersFocused();
    }

    private static final int CYAN = 0xFF00B8D9;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int BASE = 0xFF000000;
    // Blancos con alfa: normal, apagado, etiquetas.
    private static final int TEXT_ON_AIR = 0xDBFFFFFF;
    private static final int TEXT_FUTURE = 0x8CFFFFFF;
    private static final int TEXT_PAST = 0x66FFFFFF;
    private static final int TIME_FOCUSED = 0xC7FFFFFF;
    private static final int TIME_ON_AIR = 0x80FFFFFF;
    private static final int TIME_OTHER = 0x57FFFFFF;
    private static final int LABEL = 0x6BFFFFFF;
    private static final int EYEBROW = 0x9EFFFFFF;
    private static final int TAB = 0x80FFFFFF;
    private static final int DESCRIPTION = 0xB8FFFFFF;
    private static final int META = 0x9EFFFFFF;
    private static final int NEXT_LABEL = 0x73FFFFFF;
    private static final int NEXT_TITLE = 0xD9FFFFFF;
    private static final int TRACK = 0x2EFFFFFF;
    /** Opacidad de la fila que se asoma bajo la última completa. */
    private static final int PEEK_ALPHA = 89;
    /** Hueco del archivo entre las letras y el texto de abajo en la Guía (no el del OSD). */
    private static final int GUIDE_BELOW_GAP_FILE_PX = 6;

    private final TextPaint heroTitlePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint smallPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint labelPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint descriptionPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    // Degradados reutilizados (0.6.01): antes se creaban en cada cuadro de onDraw. Se rehacen
    // solo si cambia la medida que los define.
    private LinearGradient backgroundVertical;
    private LinearGradient backgroundHorizontal;
    private LinearGradient footerShade;
    private LinearGradient nowLineShade;
    private float shadeWidth = -1f;
    private float shadeHeight = -1f;
    /** Corrimiento del texto de los bloques vecinos al foco levantado (ver drawRow). */
    private float nowLineTop = Float.NaN;
    private float nowLineBottom = Float.NaN;
    private final Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    /** Wordmarks negros: se dibujan en blanco para que se vean sobre la Guía oscura. */
    private static final android.graphics.PorterDuffColorFilter WHITE_LOGO_FILTER =
            new android.graphics.PorterDuffColorFilter(0xFFFFFFFF,
                    android.graphics.PorterDuff.Mode.SRC_IN);
    private final Typeface bold;
    private final Typeface regular;
    private final Typeface medium;
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private final SimpleDateFormat dayFormat = new SimpleDateFormat("EEEE d", Locale.forLanguageTag("es-CL"));
    private final SimpleDateFormat dayKeyFormat = new SimpleDateFormat("yyyyMMdd", Locale.ROOT);
    /**
     * Etiquetas «HH:mm» por minuto. La guía dibuja decenas de horarios por cuadro (bloques, eje,
     * encabezado) y formatearlos con SimpleDateFormat en cada uno era el mayor costo de dibujo.
     */
    private final android.util.LongSparseArray<String> minuteLabels =
            new android.util.LongSparseArray<>();
    /** Listas de programas por fila para la ventana actual; se rehacen al cambiar la ventana. */
    private List<EpgProgramme>[] windowRows;
    private long windowRowsStart = Long.MIN_VALUE;
    private long windowRowsEnd = Long.MIN_VALUE;
    private int windowRowsCount = -1;
    /** Número de canal ya formateado por fila; se rehace al abrir la guía. */
    private String[] rowNumbers;
    private int rowNumbersCount = -1;
    /** Títulos recortados y tramos «HH:mm – HH:mm» por programa: no cambian entre cuadros. */
    private final java.util.IdentityHashMap<EpgProgramme, String[]> titleLabels =
            new java.util.IdentityHashMap<>();
    private final java.util.IdentityHashMap<EpgProgramme, float[]> titleLabelRooms =
            new java.util.IdentityHashMap<>();
    private final java.util.IdentityHashMap<EpgProgramme, String> staticRanges =
            new java.util.IdentityHashMap<>();
    private float titleLabelsGridWidth = Float.NaN;
    /** Compuesto fila + texto de abajo ya armado, por bitmap exacto de la fila. */
    private final java.util.IdentityHashMap<Bitmap, ComposedLogo> composedLogos =
            new java.util.IdentityHashMap<>();
    /** Anchos de los filtros del encabezado; solo cambian al cambiar de filtro. */
    private List<String> filterWidthsKey;
    private int filterWidthsSelected = -1;
    private float[] filterWidths;

    private Source source;
    private EpgGuideNavigator navigator;
    private long nowMillis;
    private int firstVisibleRow;

    public EpgGuideView(Context context) { this(context, null); }

    public EpgGuideView(Context context, AttributeSet attrs) {
        super(context, attrs);
        regular = AppFonts.regular(context);
        medium = AppFonts.medium(context);
        bold = AppFonts.bold(context);
        textPaint.setTypeface(regular);
        smallPaint.setTypeface(regular);
        descriptionPaint.setTypeface(regular);
        heroTitlePaint.setTypeface(bold);
        heroTitlePaint.setColor(WHITE);
        heroTitlePaint.setLetterSpacing(-0.015f);
        descriptionPaint.setColor(DESCRIPTION);
        labelPaint.setTypeface(medium);
        labelPaint.setLetterSpacing(0.2f);
        // Sombra suave para leer el texto sobre video claro.
        int shadow = 0x73000000;
        for (TextPaint paint : new TextPaint[] {heroTitlePaint, textPaint, smallPaint, labelPaint, descriptionPaint}) {
            paint.setShadowLayer(dpRaw(context, 5), 0f, dpRaw(context, 0.5f), shadow);
        }
        setWillNotDraw(false);
    }

    private static float dpRaw(Context context, float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                context.getResources().getDisplayMetrics());
    }

    @Override public void bind(Source source, EpgGuideNavigator navigator, long nowMillis) {
        this.source = source;
        this.navigator = navigator;
        this.nowMillis = nowMillis;
        this.firstVisibleRow = Math.max(0, navigator.getRow() - 2);
        // Otra fuente: las filas grabadas pueden ser de otros canales.
        sceneRevision++;
        rowNumbers = null;
        windowRows = null;
        sceneKey = Long.MIN_VALUE;
        titleLabels.clear();
        titleLabelRooms.clear();
        staticRanges.clear();
        filterWidths = null;
        titleLabelsGridWidth = Float.NaN;
        invalidate();
    }

    @Override public void refresh(long nowMillis) {
        this.nowMillis = nowMillis;
        invalidate();
    }

    /** «HH:mm» cacheado por minuto: el mismo horario se repite en bloques, eje y encabezado. */
    private String timeLabel(long millis) {
        long minute = millis / 60_000L;
        String cached = minuteLabels.get(minute);
        if (cached != null) return cached;
        String label = timeFormat.format(new Date(minute * 60_000L));
        minuteLabels.put(minute, label);
        return label;
    }

    /** Número de canal ya formateado por fila (antes se hacía String.format en cada cuadro). */
    private String rowNumber(int row) {
        int count = source.rowCount();
        if (rowNumbers == null || rowNumbersCount != count) {
            rowNumbers = new String[count];
            rowNumbersCount = count;
        }
        String cached = rowNumbers[row];
        if (cached == null) {
            cached = source.number(row);
            rowNumbers[row] = cached;
        }
        return cached;
    }

    /** Programas de una fila en la ventana visible; se calculan una vez por ventana, no por cuadro. */
    @SuppressWarnings("unchecked")
    private List<EpgProgramme> windowProgrammes(int row, long fromMillis, long toMillis) {
        int count = source.rowCount();
        if (windowRows == null || windowRowsCount != count
                || windowRowsStart != fromMillis || windowRowsEnd != toMillis) {
            windowRows = (List<EpgProgramme>[]) new List[count];
            windowRowsCount = count;
            windowRowsStart = fromMillis;
            windowRowsEnd = toMillis;
        }
        List<EpgProgramme> cached = windowRows[row];
        if (cached == null) {
            cached = source.programmes(row, fromMillis, toMillis);
            windowRows[row] = cached;
        }
        return cached;
    }

    /** Anchos de los filtros: se miden solo cuando cambia la lista o el filtro marcado. */
    private float[] filterWidths(List<String> filters, int selected) {
        if (filterWidths == null || filterWidthsKey != filters || filterWidthsSelected != selected
                || filterWidths.length != filters.size()) {
            filterWidths = new float[filters.size()];
            for (int index = 0; index < filters.size(); index++) {
                textPaint.setTypeface(index == selected ? bold : regular);
                filterWidths[index] = textPaint.measureText(filters.get(index));
            }
            filterWidthsKey = filters;
            filterWidthsSelected = selected;
        }
        return filterWidths;
    }

    /** Título ya recortado para el ancho del bloque: no se vuelve a medir en cada cuadro. */
    private String titleLabel(EpgProgramme programme, String title, float room, boolean bold,
                              float gridWidth) {
        if (titleLabelsGridWidth != gridWidth) {
            titleLabels.clear();
            titleLabelRooms.clear();
            titleLabelsGridWidth = gridWidth;
        }
        int slot = bold ? 1 : 0;
        String[] labels = titleLabels.get(programme);
        float[] rooms = titleLabelRooms.get(programme);
        if (labels == null) {
            labels = new String[2];
            titleLabels.put(programme, labels);
        }
        if (rooms == null) {
            rooms = new float[2];
            titleLabelRooms.put(programme, rooms);
        }
        String cached = labels[slot];
        if (cached != null && rooms[slot] == room) return cached;
        textPaint.setTypeface(bold ? this.bold : regular);
        cached = TextUtils.ellipsize(title, textPaint, room, TextUtils.TruncateAt.END).toString();
        labels[slot] = cached;
        rooms[slot] = room;
        return cached;
    }

    /** Tramo «HH:mm – HH:mm» de un programa (no depende de la hora actual). */
    private String staticRange(EpgProgramme programme) {
        String cached = staticRanges.get(programme);
        if (cached == null) {
            cached = timeLabel(programme.getStartMillis()) + " – "
                    + timeLabel(programme.getStopMillis());
            staticRanges.put(programme, cached);
        }
        return cached;
    }

    // ---- Apertura: las filas suben escalonadas y el detalle entra desde la izquierda ----
    private static final long OPEN_MS = 700L;
    private static final long ROW_STAGGER_MS = 45L;
    private static final long OPEN_TOTAL_MS = OPEN_MS + 12 * ROW_STAGGER_MS;
    private ValueAnimator openAnimator;
    private float openElapsedMs = OPEN_TOTAL_MS;
    // Programa con foco: sus textos se dibujan al final, fuera de la escena cacheada.
    private EpgProgramme liftedProgramme;
    private int liftedRow;
    private float liftedLeft, liftedRight, liftedTop;
    private long liftedWindowStart;
    private float liftedGridLeft, liftedGridWidth;

    /**
     * Escena estática (fondo, encabezado, eje y filas) grabada una vez en un {@link RenderNode}
     * (0.6.78): los cuadros de animación la reproducen en la GPU y solo dibujan en vivo el
     * detalle, el bloque con foco y el pie. En la 0.6.76 era un bitmap de 1920 × 1080 dibujado
     * por software: cada fila o cambio de hora lo rasterizaba en la CPU y subía 8 MB a la GPU
     * (medido: 24 % de cuadros tarde, mediana 32 ms al recorrer la Guía).
     */
    private final RenderNode sceneNode = new RenderNode("guide-scene");
    private boolean sceneRecorded;
    /**
     * Detalle (canal, título, descripción, horario, «Después»), también grabado (0.6.78): antes
     * se armaba en cada cuadro, incluido el párrafo de la descripción, mientras el marco del
     * foco se deslizaba. Se rehace solo cuando cambia el programa enfocado o el minuto.
     */
    private final RenderNode heroNode = new RenderNode("guide-hero");
    /*
     * Apertura (0.6.78): fondo+eje, encabezado y cada fila se graban una vez al empezar y en
     * cada cuadro solo cambia su desplazamiento vertical (propiedad del RenderNode, sin volver
     * a dibujar). Antes las ~400 operaciones de la escena se repetían en cada cuadro de 1,2 s.
     */
    private final RenderNode openBaseNode = new RenderNode("guide-open-base");
    private final RenderNode openHeaderNode = new RenderNode("guide-open-header");
    private final java.util.ArrayList<RenderNode> openRowNodes = new java.util.ArrayList<>();
    private long openKey = Long.MIN_VALUE;
    private long heroKey = Long.MIN_VALUE;
    private int sceneWidth;
    private int sceneHeight;
    private long sceneKey = Long.MIN_VALUE;
    private long sceneRevision;
    /** Filas visibles de la escena, cada una grabada aparte (ver {@link #rowNode}). */
    private final java.util.HashMap<Integer, RowNode> rowNodes = new java.util.HashMap<>();
    /** «Ahora» con que se graban las filas: cambia una vez por minuto (ver {@link #rowNode}). */
    private long rowClockMillis = Long.MIN_VALUE;

    /** Al abrir la Guía: las filas suben escalonadas y el detalle entra desde la izquierda. */
    public void playOpenAnimation() {
        if (openAnimator != null) openAnimator.cancel();
        openElapsedMs = 0f;
        openAnimator = ValueAnimator.ofFloat(0f, OPEN_TOTAL_MS);
        openAnimator.setDuration(OPEN_TOTAL_MS);
        openAnimator.setInterpolator(null);
        openAnimator.addUpdateListener(animation -> {
            openElapsedMs = (float) animation.getAnimatedValue();
            invalidate();
        });
        openAnimator.start();
        setAlpha(0f);
        animate().alpha(1f).setDuration(Motion.FADE_IN_MS).setInterpolator(Motion.EASE_OUT).start();
    }

    /** Avance con resorte (0 a 1, con rebote leve) de algo que empieza {@code delayMs} después. */
    private float springAt(float delayMs, float durationMs) {
        float t = (openElapsedMs - delayMs) / durationMs;
        if (t <= 0f) return 0f;
        if (t >= 1f) return 1f;
        return Motion.SPRING.getInterpolation(t);
    }

    private float rowOffset(int index) {
        return (1f - springAt(index * ROW_STAGGER_MS, OPEN_MS)) * dp(24);
    }

    @Override protected void onDetachedFromWindow() {
        if (openAnimator != null) openAnimator.cancel();
        releaseScene();
        super.onDetachedFromWindow();
    }

    private float dp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics());
    }

    private float sp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value,
                getResources().getDisplayMetrics());
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (source == null || navigator == null) return;
        float width = getWidth();
        float height = getHeight();
        float left = dp(32);
        float right = width - dp(36);
        if (right <= left) return;

        // Geometría: detalle arriba, eje y filas debajo.
        float axisBaseline = dp(262);
        float rowsTop = dp(278);
        float rowHeight = dp(30);
        // Bloques ajustados a sus dos líneas (0.6.13): menos aire entre filas, caben más canales.
        float rowPitch = dp(34);
        float gridLeft = dp(150);
        float gridWidth = right - gridLeft;
        long windowStart = navigator.getWindowStart();
        long windowEnd = navigator.getWindowEnd();

        int visibleRows = Math.max(1, (int) ((height - rowsTop - dp(12)) / rowPitch));
        int focusedRow = navigator.getRow();
        if (focusedRow < firstVisibleRow) firstVisibleRow = focusedRow;
        if (focusedRow >= firstVisibleRow + visibleRows) firstVisibleRow = focusedRow - visibleRows + 1;
        firstVisibleRow = Math.max(0, Math.min(firstVisibleRow, Math.max(0, source.rowCount() - visibleRows)));

        boolean animatingOpen = openElapsedMs < OPEN_TOTAL_MS;
        boolean useSceneCache = !animatingOpen && canvas.isHardwareAccelerated();
        if (useSceneCache) {
            if (!sceneRecorded || sceneWidth != (int) width || sceneHeight != (int) height) {
                sceneWidth = (int) width;
                sceneHeight = (int) height;
                sceneNode.setPosition(0, 0, sceneWidth, sceneHeight);
                // Capa propia en la GPU: mientras no cambian las filas la escena es una sola
                // textura en vez de ~400 textos por cuadro.
                sceneNode.setUseCompositingLayer(true, null);
                sceneKey = Long.MIN_VALUE;
            }
            long key = sceneKey(windowStart, visibleRows);
            if (key != sceneKey) {
                RecordingCanvas recording = sceneNode.beginRecording(sceneWidth, sceneHeight);
                try {
                    drawSceneContent(recording, width, height, left, right, axisBaseline, rowsTop,
                            rowHeight, rowPitch, gridLeft, gridWidth, windowStart, windowEnd,
                            visibleRows);
                } finally {
                    sceneNode.endRecording();
                }
                sceneRecorded = true;
                sceneKey = key;
            }
            // Mover el foco no rehace la escena: solo se regraban las filas cuyo rowKey cambió
            // (la enfocada y la anterior) y la escena recrea sus nodos hijos ya actualizados.
            // El detalle y el programa con foco se pintan encima en drawLiftedFocus.
            for (int index = 0; index <= visibleRows; index++) {
                int row = firstVisibleRow + index;
                if (row >= source.rowCount()) break;
                rowNode(row, width, rowHeight, rowPitch, left, right, gridLeft, gridWidth,
                        windowStart, windowEnd);
            }
            canvas.drawRenderNode(sceneNode);
        } else if (animatingOpen && canvas.isHardwareAccelerated()) {
            drawOpeningScene(canvas, width, height, left, right, axisBaseline, rowsTop, rowHeight,
                    rowPitch, gridLeft, gridWidth, windowStart, windowEnd, visibleRows);
        } else {
            drawSceneContent(canvas, width, height, left, right, axisBaseline, rowsTop, rowHeight,
                    rowPitch, gridLeft, gridWidth, windowStart, windowEnd, visibleRows);
        }

        int heroSave = canvas.save();
        canvas.translate(-(1f - springAt(150f, 600f)) * dp(14), 0f);
        if (canvas.isHardwareAccelerated()) {
            long key = heroKey(focusedRow, (int) width);
            if (key != heroKey) {
                heroNode.setPosition(0, 0, (int) width, (int) height);
                RecordingCanvas recording = heroNode.beginRecording((int) width, (int) height);
                try {
                    drawHero(recording, left, right, focusedRow);
                } finally {
                    heroNode.endRecording();
                }
                heroKey = key;
            }
            canvas.drawRenderNode(heroNode);
        } else {
            drawHero(canvas, left, right, focusedRow);
        }
        canvas.restoreToCount(heroSave);

        int shownRows = Math.max(0, Math.min(visibleRows, source.rowCount() - firstVisibleRow));
        updateLifted(focusedRow, rowsTop, rowPitch, gridLeft, gridWidth, windowStart);
        if (liftedProgramme != null) {
            // Al abrir, el programa con foco sube junto con su fila.
            int focusSave = canvas.save();
            canvas.translate(0f, rowOffset(focusedRow - firstVisibleRow));
            drawLiftedFocus(canvas);
            canvas.restoreToCount(focusSave);
        }

        if (nowMillis >= windowStart && nowMillis < windowEnd && shownRows > 0) {
            // Hora actual: marca cian corta en el eje; los horarios en cian ya marcan lo que se emite.
            float nowX = xFor(nowMillis, gridLeft, gridWidth, windowStart);
            float lineTop = axisBaseline + dp(3);
            float lineBottom = rowsTop - dp(1);
            if (nowLineShade == null || lineTop != nowLineTop || lineBottom != nowLineBottom) {
                nowLineShade = new LinearGradient(0f, lineTop, 0f, lineBottom,
                        CYAN, 0x5900B8D9, Shader.TileMode.CLAMP);
                nowLineTop = lineTop;
                nowLineBottom = lineBottom;
            }
            shaderPaint.setShader(nowLineShade);
            canvas.drawRect(nowX - dp(0.5f), lineTop, nowX + dp(0.5f), lineBottom, shaderPaint);
            shaderPaint.setShader(null);
        }

        // Pie: la última fila se funde con el fondo.
        float footerTop = height - dp(24);
        ensureShades(width, height);
        shaderPaint.setShader(footerShade);
        canvas.drawRect(0f, footerTop, width, height, shaderPaint);
        shaderPaint.setShader(null);
    }

    /** Fondo, encabezado, eje y filas (sin el detalle ni el programa con foco, que van en vivo). */
    private void drawSceneContent(Canvas target, float width, float height, float left, float right,
                                  float axisBaseline, float rowsTop, float rowHeight, float rowPitch,
                                  float gridLeft, float gridWidth, long windowStart, long windowEnd,
                                  int visibleRows) {
        drawBackground(target, width, height);
        int headerSave = target.save();
        target.translate(0f, -(1f - springAt(0f, 500f)) * dp(8));
        drawHeader(target, left, right);
        target.restoreToCount(headerSave);
        drawAxis(target, gridLeft, gridWidth, axisBaseline, windowStart, windowEnd);

        liftedProgramme = null;
        boolean reuseRows = target instanceof RecordingCanvas;
        for (int index = 0; index <= visibleRows; index++) {
            int row = firstVisibleRow + index;
            if (row >= source.rowCount()) break;
            float rowTop = rowsTop + index * rowPitch + rowOffset(index);
            if (rowTop >= height) break;
            boolean peek = index == visibleRows;
            int saved = peek ? target.saveLayerAlpha(0, rowTop, width, height, PEEK_ALPHA) : -1;
            // Todos los programas se dibujan normales; el del foco se pinta encima, en vivo.
            if (reuseRows) {
                RenderNode node = rowNode(row, width, rowHeight, rowPitch, left, right, gridLeft,
                        gridWidth, windowStart, windowEnd);
                int moved = target.save();
                target.translate(0f, rowTop);
                ((RecordingCanvas) target).drawRenderNode(node);
                target.restoreToCount(moved);
            } else {
                drawRow(target, row, rowTop, rowHeight, left, right, gridLeft, gridWidth,
                        windowStart, windowEnd);
            }
            if (saved >= 0) target.restoreToCount(saved);
        }
        if (reuseRows) keepRowNodes(firstVisibleRow, firstVisibleRow + visibleRows);
    }

    /**
     * Fila grabada en su propio {@link RenderNode} (0.6.85): al bajar una fila la escena se
     * rehace reutilizando las filas que siguen visibles y solo graba la que entra. Antes se
     * volvían a medir y armar los ~400 textos y bloques de todas las filas en cada paso.
     */
    private RenderNode rowNode(int row, float width, float rowHeight, float rowPitch, float left,
                               float right, float gridLeft, float gridWidth, long windowStart,
                               long windowEnd) {
        // Las filas usan una hora fija por minuto: la Guía llama a refresh() en cada paso y con
        // la hora exacta en la clave se volvían a grabar todas. Así todas las filas de un mismo
        // minuto marcan el mismo «ahora» aunque se hayan grabado en momentos distintos.
        if (rowClockMillis / 60_000L != nowMillis / 60_000L) rowClockMillis = nowMillis;
        long key = rowKey(row, width, windowStart, windowEnd);
        RowNode cached = rowNodes.get(row);
        if (cached != null && cached.key == key) return cached.node;
        if (cached == null) {
            cached = new RowNode(new RenderNode("guide-row"));
            rowNodes.put(row, cached);
        }
        int w = (int) Math.ceil(width);
        int h = (int) Math.ceil(rowPitch);
        cached.node.setPosition(0, 0, w, h);
        // Sombras de texto y bloques pueden salir apenas del alto de la fila.
        cached.node.setClipToBounds(false);
        RecordingCanvas recording = cached.node.beginRecording(w, h);
        long liveNow = nowMillis;
        nowMillis = rowClockMillis;
        try {
            drawRow(recording, row, 0f, rowHeight, left, right, gridLeft, gridWidth,
                    windowStart, windowEnd);
        } finally {
            nowMillis = liveNow;
            cached.node.endRecording();
        }
        cached.key = key;
        return cached.node;
    }

    /** Todo lo que cambia lo que dibuja {@link #drawRow}. */
    private long rowKey(int row, float width, long windowStart, long windowEnd) {
        long key = 7L;
        key = 31 * key + row;
        key = 31 * key + (long) width;
        key = 31 * key + windowStart;
        key = 31 * key + windowEnd;
        key = 31 * key + rowClockMillis;
        key = 31 * key + sceneRevision;
        key = 31 * key + source.rowCount();
        key = 31 * key + source.selectedFilter();
        key = 31 * key + (row == source.playingRow() ? 1 : 0);
        boolean focusedRow = !source.filtersFocused() && row == navigator.getRow();
        key = 31 * key + (focusedRow ? 1 : 0);
        key = 31 * key + (focusedRow ? navigator.getFocusMillis() : 0L);
        return key;
    }

    /** Suelta las filas que ya no se ven (la escena solo guarda las visibles). */
    private void keepRowNodes(int firstRow, int lastRow) {
        java.util.Iterator<java.util.Map.Entry<Integer, RowNode>> iterator =
                rowNodes.entrySet().iterator();
        while (iterator.hasNext()) {
            java.util.Map.Entry<Integer, RowNode> entry = iterator.next();
            int row = entry.getKey();
            if (row < firstRow || row > lastRow) {
                entry.getValue().node.discardDisplayList();
                iterator.remove();
            }
        }
    }

    private void releaseRowNodes() {
        for (RowNode cached : rowNodes.values()) cached.node.discardDisplayList();
        rowNodes.clear();
    }

    private static final class RowNode {
        final RenderNode node;
        long key = Long.MIN_VALUE;

        RowNode(RenderNode node) {
            this.node = node;
        }
    }

    /** Escena de la apertura: piezas grabadas una vez y movidas por propiedades en cada cuadro. */
    private void drawOpeningScene(Canvas canvas, float width, float height, float left, float right,
                                  float axisBaseline, float rowsTop, float rowHeight, float rowPitch,
                                  float gridLeft, float gridWidth, long windowStart, long windowEnd,
                                  int visibleRows) {
        int w = (int) width;
        int h = (int) height;
        long key = sceneKey(windowStart, visibleRows) * 31 + w * 7L + h;
        if (key != openKey) {
            openBaseNode.setPosition(0, 0, w, h);
            RecordingCanvas base = openBaseNode.beginRecording(w, h);
            try {
                drawBackground(base, width, height);
                drawAxis(base, gridLeft, gridWidth, axisBaseline, windowStart, windowEnd);
            } finally {
                openBaseNode.endRecording();
            }
            openHeaderNode.setPosition(0, 0, w, h);
            RecordingCanvas header = openHeaderNode.beginRecording(w, h);
            try {
                drawHeader(header, left, right);
            } finally {
                openHeaderNode.endRecording();
            }
            for (RenderNode node : openRowNodes) node.discardDisplayList();
            openRowNodes.clear();
            liftedProgramme = null;
            for (int index = 0; index <= visibleRows; index++) {
                int row = firstVisibleRow + index;
                if (row >= source.rowCount()) break;
                float rowTop = rowsTop + index * rowPitch;
                if (rowTop >= height) break;
                RenderNode node = new RenderNode("guide-open-row");
                node.setPosition(0, 0, w, h);
                boolean peek = index == visibleRows;
                if (peek) {
                    // La fila que asoma va tenue: la opacidad la aplica el nodo (antes saveLayer).
                    node.setAlpha(PEEK_ALPHA / 255f);
                    node.setClipRect(new android.graphics.Rect(0, (int) rowTop, w, h));
                }
                RecordingCanvas recording = node.beginRecording(w, h);
                try {
                    drawRow(recording, row, rowTop, rowHeight, left, right, gridLeft, gridWidth,
                            windowStart, windowEnd);
                } finally {
                    node.endRecording();
                }
                openRowNodes.add(node);
            }
            openKey = key;
        }
        canvas.drawRenderNode(openBaseNode);
        openHeaderNode.setTranslationY(-(1f - springAt(0f, 500f)) * dp(8));
        canvas.drawRenderNode(openHeaderNode);
        for (int index = 0; index < openRowNodes.size(); index++) {
            RenderNode node = openRowNodes.get(index);
            node.setTranslationY(rowOffset(index));
            canvas.drawRenderNode(node);
        }
    }

    private void releaseOpeningScene() {
        openBaseNode.discardDisplayList();
        openHeaderNode.discardDisplayList();
        for (RenderNode node : openRowNodes) node.discardDisplayList();
        openRowNodes.clear();
        openKey = Long.MIN_VALUE;
    }

    /**
     * Clave de la escena cacheada: no depende del foco (las filas se actualizan por su rowKey y
     * el detalle y el programa con foco se dibujan en vivo); cambia con la ventana, el filtro,
     * el día del foco, el minuto o el contenido marcado con {@link #invalidateScene()}.
     */
    private long sceneKey(long windowStart, int visibleRows) {
        long key = 1125899906842597L;
        key = 31 * key + sceneWidth;
        key = 31 * key + windowStart;
        key = 31 * key + firstVisibleRow;
        key = 31 * key + visibleRows;
        key = 31 * key + source.rowCount();
        key = 31 * key + source.selectedFilter();
        key = 31 * key + source.playingRow();
        key = 31 * key + nowMillis / 60_000L;
        key = 31 * key + (source.filtersFocused() ? 1 : 0);
        key = 31 * key + sceneRevision;
        // El encabezado muestra el día del foco: cruzar la medianoche rehace la escena.
        long focusMillis = navigator.getFocusMillis();
        key = 31 * key + (focusMillis + java.util.TimeZone.getDefault().getOffset(focusMillis))
                / 86_400_000L;
        return key;
    }

    /** Clave del detalle grabado: programa enfocado, minuto, recordatorios y canal en curso. */
    private long heroKey(int row, int width) {
        long key = 1469598103934665603L;
        key = 31 * key + width;
        key = 31 * key + row;
        key = 31 * key + sceneRevision;
        key = 31 * key + source.playingRow();
        key = 31 * key + nowMillis / 60_000L;
        if (row >= 0 && row < source.rowCount()) {
            EpgProgramme programme = EpgGuideNavigator.programmeAt(
                    windowProgrammes(row, navigator.getWindowStart(), navigator.getWindowEnd()),
                    navigator.getFocusMillis());
            key = 31 * key + (programme == null ? 0L : programme.getStartMillis());
            key = 31 * key + (programme == null ? 0 : System.identityHashCode(programme));
            key = 31 * key + (programme != null && source.hasReminder(row, programme) ? 1 : 0);
        }
        return key;
    }

    /** Programa con foco: se dibuja en vivo sobre la escena cacheada (no la rehace). */
    private void updateLifted(int focusedRow, float rowsTop, float rowPitch,
                              float gridLeft, float gridWidth, long windowStart) {
        liftedProgramme = null;
        if (source.filtersFocused() || focusedRow < 0 || focusedRow >= source.rowCount()) return;
        int index = focusedRow - firstVisibleRow;
        if (index < 0) return;
        float rowTop = rowsTop + index * rowPitch + rowOffset(index);
        List<EpgProgramme> programmes = windowProgrammes(focusedRow, windowStart,
                navigator.getWindowEnd());
        EpgProgramme focused = EpgGuideNavigator.programmeAt(programmes, navigator.getFocusMillis());
        if (focused == null) return;
        float blockLeft = Math.max(gridLeft,
                xFor(focused.getStartMillis(), gridLeft, gridWidth, windowStart));
        float blockRight = Math.min(gridLeft + gridWidth,
                xFor(focused.getStopMillis(), gridLeft, gridWidth, windowStart));
        if (blockRight - blockLeft < dp(6)) return;
        liftedProgramme = focused;
        liftedRow = focusedRow;
        liftedLeft = blockLeft + dp(1);
        liftedRight = blockRight - dp(1);
        liftedTop = rowTop;
        liftedWindowStart = windowStart;
        liftedGridLeft = gridLeft;
        liftedGridWidth = gridWidth;
    }

    private void releaseScene() {
        releaseOpeningScene();
        sceneNode.discardDisplayList();
        releaseRowNodes();
        heroNode.discardDisplayList();
        heroKey = Long.MIN_VALUE;
        sceneRecorded = false;
        sceneWidth = 0;
        sceneHeight = 0;
        sceneKey = Long.MIN_VALUE;
        composedLogos.clear();
    }

    /** Rehace la escena cacheada (llegó un logo, cambió un recordatorio o los datos). */
    public void invalidateScene() {
        sceneRevision++;
        openKey = Long.MIN_VALUE;
        sceneKey = Long.MIN_VALUE;
        heroKey = Long.MIN_VALUE;
        invalidate();
    }

    /**
     * Cambiaron los programas de las filas (RWND en vivo, #86): la caché por fila de la ventana
     * ya no sirve, así que además de la escena se sueltan los programas y sus etiquetas medidas.
     */
    public void invalidateProgrammes() {
        windowRows = null;
        windowRowsStart = Long.MIN_VALUE;
        windowRowsEnd = Long.MIN_VALUE;
        titleLabels.clear();
        titleLabelRooms.clear();
        staticRanges.clear();
        invalidateScene();
    }

    /** Libera la escena grabada al cerrar la Guía. */
    public void releaseSceneCache() {
        releaseScene();
    }

    /**
     * Una sola capa: el video se apaga hacia abajo (grilla) y hacia la izquierda (detalle).
     * 0.6.00: la parte de arriba (filtros, hora y detalle) más oscura; con video claro la
     * lectura no era buena (foto del usuario). Sin desenfoque: no se puede sobre el video.
     */
    private void drawBackground(Canvas canvas, float width, float height) {
        ensureShades(width, height);
        shaderPaint.setShader(backgroundVertical);
        canvas.drawRect(0f, 0f, width, height, shaderPaint);
        shaderPaint.setShader(backgroundHorizontal);
        canvas.drawRect(0f, 0f, width, height, shaderPaint);
        shaderPaint.setShader(null);
    }

    /** Fondo y pie dependen solo del tamaño de la vista. */
    private void ensureShades(float width, float height) {
        if (width == shadeWidth && height == shadeHeight && footerShade != null) return;
        shadeWidth = width;
        shadeHeight = height;
        backgroundVertical = new LinearGradient(0f, 0f, 0f, height,
                new int[] {0xE6000000, 0xD1000000, 0xB3000000, 0xE8000000, 0xFA000000, 0xFC000000},
                new float[] {0f, 0.12f, 0.30f, 0.46f, 0.58f, 1f}, Shader.TileMode.CLAMP);
        backgroundHorizontal = new LinearGradient(0f, 0f, width, 0f,
                new int[] {0xB8000000, 0x73000000, 0x00000000},
                new float[] {0f, 0.45f, 0.72f}, Shader.TileMode.CLAMP);
        float footerTop = height - dp(24);
        footerShade = new LinearGradient(0f, footerTop, 0f, height,
                new int[] {BASE & 0x00FFFFFF, 0xF5000000, 0xF5000000}, new float[] {0f, 0.7f, 1f},
                Shader.TileMode.CLAMP);
    }

    private void drawHeader(Canvas canvas, float left, float right) {
        float baseline = dp(36);

        // «GUÍA» como etiqueta.
        labelPaint.setTextSize(sp(7.5f));
        labelPaint.setColor(EYEBROW);
        String title = getContext().getString(R.string.guide_title).toUpperCase(Locale.forLanguageTag("es-CL"));
        canvas.drawText(title, left, baseline, labelPaint);
        float tabsLeft = left + labelPaint.measureText(title) + dp(23);

        // Fecha del foco y hora actual, arriba a la derecha, como texto.
        textPaint.setTextSize(sp(10.5f));
        textPaint.setTypeface(medium);
        String time = timeLabel(nowMillis);
        float timeWidth = textPaint.measureText(time);
        textPaint.setTypeface(regular);
        String day = capitalize(dayFormat.format(new Date(navigator.getFocusMillis()))) + " · ";
        float dayWidth = textPaint.measureText(day);
        textPaint.setColor(0xB8FFFFFF);
        canvas.drawText(day, right - timeWidth - dayWidth, baseline, textPaint);
        textPaint.setTypeface(medium);
        textPaint.setColor(WHITE);
        canvas.drawText(time, right - timeWidth, baseline, textPaint);
        textPaint.setTypeface(regular);
        float tabsRight = right - timeWidth - dayWidth - dp(24);

        // Filtros como texto: el elegido en negrita blanca con línea fina debajo; la línea es
        // plena con el foco en los filtros y tenue con el foco en la grilla.
        List<String> filters = source.filters();
        if (filters == null || filters.isEmpty()) return;
        int selected = Math.max(0, Math.min(source.selectedFilter(), filters.size() - 1));
        textPaint.setTextSize(sp(10.5f));
        float gap = dp(19);
        float[] widths = filterWidths(filters, selected);
        int first = 0;
        while (first < selected && span(widths, first, selected, gap) > tabsRight - tabsLeft) first++;
        float x = tabsLeft;
        for (int i = first; i < filters.size(); i++) {
            if (x + widths[i] > tabsRight) break;
            boolean on = i == selected;
            textPaint.setTypeface(on ? bold : regular);
            textPaint.setColor(on ? WHITE : TAB);
            canvas.drawText(filters.get(i), x, baseline, textPaint);
            if (on) {
                fillPaint.setColor(source.filtersFocused() ? WHITE : 0x8CFFFFFF);
                canvas.drawRect(x, baseline + dp(5), x + widths[i], baseline + dp(6.5f), fillPaint);
            }
            x += widths[i] + gap;
        }
        textPaint.setTypeface(regular);
    }

    private void drawHero(Canvas canvas, float left, float right, int row) {
        if (row < 0 || row >= source.rowCount()) return;
        List<EpgProgramme> programmes = windowProgrammes(row,
                navigator.getWindowStart(), navigator.getWindowEnd());
        EpgProgramme programme = EpgGuideNavigator.programmeAt(programmes, navigator.getFocusMillis());
        float heroWidth = Math.min(dp(500), (right - left) * 0.56f);

        // «TVN · 001 · NACIONALES».
        float eyebrowBaseline = dp(89);
        String meta = source.name(row) + " · " + rowNumber(row);
        String category = source.category(row);
        if (!TextUtils.isEmpty(category)) meta += " · " + category;
        labelPaint.setTextSize(sp(7.5f));
        labelPaint.setColor(EYEBROW);
        canvas.drawText(TextUtils.ellipsize(meta.toUpperCase(Locale.forLanguageTag("es-CL")), labelPaint,
                heroWidth, TextUtils.TruncateAt.END).toString(), left, eyebrowBaseline, labelPaint);

        // Título grande.
        heroTitlePaint.setTextSize(sp(30));
        float titleBaseline = eyebrowBaseline + dp(32);
        String title = programme != null ? programme.getTitle()
                : getContext().getString(R.string.epg_no_information);
        canvas.drawText(TextUtils.ellipsize(title, heroTitlePaint, heroWidth,
                TextUtils.TruncateAt.END).toString(), left, titleBaseline, heroTitlePaint);
        if (programme == null) return;

        // Descripción: hasta dos líneas.
        float y = titleBaseline + dp(10);
        String description = programme.getDescription();
        if (!description.isEmpty()) {
            descriptionPaint.setTextSize(sp(11));
            StaticLayout layout = StaticLayout.Builder
                    .obtain(description, 0, description.length(), descriptionPaint, (int) (heroWidth * 0.9f))
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(0f, 1.35f)
                    .setMaxLines(2)
                    .setEllipsize(TextUtils.TruncateAt.END)
                    .build();
            canvas.save();
            canvas.translate(left, y);
            layout.draw(canvas);
            canvas.restore();
            y += layout.getHeight();
        }

        // Avance (si está al aire), recordatorio y horario.
        float lineCenter = y + dp(13);
        float textLeft = left;
        boolean onAir = programme.getStartMillis() <= nowMillis && nowMillis < programme.getStopMillis();
        if (onAir) {
            float barWidth = dp(150);
            float barHeight = dp(1);
            fillPaint.setColor(TRACK);
            canvas.drawRect(left, lineCenter - barHeight / 2f, left + barWidth, lineCenter + barHeight / 2f, fillPaint);
            float fraction = (nowMillis - programme.getStartMillis())
                    / (float) Math.max(1L, programme.getStopMillis() - programme.getStartMillis());
            fillPaint.setColor(CYAN);
            canvas.drawRect(left, lineCenter - barHeight / 2f,
                    left + barWidth * Math.max(0f, Math.min(1f, fraction)), lineCenter + barHeight / 2f, fillPaint);
            textLeft = left + barWidth + dp(10);
        }
        smallPaint.setTypeface(regular);
        smallPaint.setTextSize(sp(9));
        float lineBaseline = lineCenter + sp(3.2f);
        boolean reminded = source.hasReminder(row, programme);
        if (reminded) {
            drawReminderRing(canvas, textLeft + dp(3), lineBaseline - sp(3.2f));
            textLeft += dp(11);
        }
        smallPaint.setColor(META);
        canvas.drawText(TextUtils.ellipsize(scheduleText(programme), smallPaint, right - textLeft,
                TextUtils.TruncateAt.END).toString(), textLeft, lineBaseline, smallPaint);

        float nextBaseline = lineBaseline + dp(21);
        if (programme.getStartMillis() > nowMillis) {
            // Programa futuro: lo que hacen OK y OK mantenido, como texto.
            drawKeyHints(canvas, left, nextBaseline, row, reminded);
            return;
        }

        // Después: el programa siguiente del mismo canal.
        EpgProgramme next = null;
        for (EpgProgramme candidate : programmes) {
            if (candidate.getStartMillis() >= programme.getStopMillis()) { next = candidate; break; }
        }
        if (next == null) return;
        float nextLeft = left;
        if (source.hasReminder(row, next)) {
            drawReminderRing(canvas, nextLeft + dp(3), nextBaseline - sp(2.6f));
            nextLeft += dp(11);
        }
        String prefix = getContext().getString(R.string.guide_next,
                timeLabel(next.getStartMillis())).toUpperCase(Locale.forLanguageTag("es-CL"));
        labelPaint.setTextSize(sp(7.5f));
        labelPaint.setColor(NEXT_LABEL);
        canvas.drawText(prefix, nextLeft, nextBaseline, labelPaint);
        nextLeft += labelPaint.measureText(prefix) + dp(7);
        smallPaint.setColor(NEXT_TITLE);
        canvas.drawText(TextUtils.ellipsize(next.getTitle(), smallPaint, Math.max(0f, left + heroWidth - nextLeft),
                TextUtils.TruncateAt.END).toString(), nextLeft, nextBaseline, smallPaint);
    }

    /** «OK Ver ahora en TVN   Mantener OK Avisarme al comenzar». */
    private void drawKeyHints(Canvas canvas, float left, float baseline, int row, boolean reminded) {
        String[][] hints = {
                {getContext().getString(R.string.guide_key_ok),
                        getContext().getString(R.string.guide_hint_watch, source.name(row))},
                {getContext().getString(R.string.guide_key_hold),
                        getContext().getString(reminded ? R.string.guide_hint_unremind : R.string.guide_hint_remind)},
        };
        float x = left;
        smallPaint.setTextSize(sp(9.5f));
        for (String[] hint : hints) {
            smallPaint.setTypeface(medium);
            smallPaint.setColor(0xDBFFFFFF);
            canvas.drawText(hint[0], x, baseline, smallPaint);
            x += smallPaint.measureText(hint[0]) + dp(6);
            smallPaint.setTypeface(regular);
            smallPaint.setColor(META);
            canvas.drawText(hint[1], x, baseline, smallPaint);
            x += smallPaint.measureText(hint[1]) + dp(20);
        }
    }

    private void drawAxis(Canvas canvas, float gridLeft, float gridWidth, float baseline,
                          long windowStart, long windowEnd) {
        smallPaint.setTypeface(regular);
        smallPaint.setTextSize(sp(7.5f));
        smallPaint.setLetterSpacing(0.06f);
        int slots = (int) (EpgGuideNavigator.WINDOW_MILLIS / EpgGuideNavigator.SLOT_MILLIS);
        for (int slot = 0; slot < slots; slot++) {
            long time = windowStart + slot * EpgGuideNavigator.SLOT_MILLIS;
            smallPaint.setColor(LABEL);
            canvas.drawText(timeLabel(time), xFor(time, gridLeft, gridWidth, windowStart),
                    baseline, smallPaint);
        }
        if (nowMillis >= windowStart && nowMillis < windowEnd) {
            // Hora actual: en cian sobre el eje, centrada en su línea.
            String nowLabel = timeLabel(nowMillis);
            float nowX = xFor(nowMillis, gridLeft, gridWidth, windowStart);
            smallPaint.setTypeface(medium);
            smallPaint.setColor(CYAN);
            canvas.drawText(nowLabel, nowX - smallPaint.measureText(nowLabel) / 2f, baseline - dp(13), smallPaint);
            smallPaint.setTypeface(regular);
        }
        smallPaint.setLetterSpacing(0f);
    }

    private void drawRow(Canvas canvas, int row, float rowTop, float rowHeight, float left, float right,
                         float gridLeft, float gridWidth, long windowStart, long windowEnd) {
        // Canal: el número crece un poco en la fila enfocada; sin puntos ni cajas.
        boolean playing = row == source.playingRow();
        boolean focusedRow = !source.filtersFocused() && row == navigator.getRow();
        float numberSize = focusedRow ? sp(10) : sp(9);
        textPaint.setTypeface(regular);
        textPaint.setTextSize(numberSize);
        textPaint.setLetterSpacing(0.04f);
        textPaint.setColor(focusedRow || playing ? WHITE : LABEL);
        float centerBaseline = rowTop + rowHeight / 2f + numberSize * 0.36f;
        String number = rowNumber(row);
        canvas.drawText(number, left, centerBaseline, textPaint);
        textPaint.setLetterSpacing(0f);
        float logoLeft = left + dp(33);
        float logoWidth = dp(60 * LogoFit.LOGO_SCALE);
        Bitmap logo = source.logo(row);
        if (logo != null) {
            LogoFit.Below belowSpec = source.logoBelowSpec(row);
            Bitmap below = belowSpec == null ? null : source.logoBelow(row);
            drawBitmapFit(canvas, logo, below, belowSpec, logoLeft, rowTop, rowHeight,
                    dp(44 * LogoFit.LOGO_SCALE) * dp(15 * LogoFit.LOGO_SCALE), logoWidth,
                    dp(22 * LogoFit.LOGO_SCALE), true);
        } else {
            textPaint.setColor(focusedRow ? WHITE : TEXT_FUTURE);
            canvas.drawText(TextUtils.ellipsize(source.name(row), textPaint, gridLeft - logoLeft - dp(8),
                    TextUtils.TruncateAt.END).toString(), logoLeft, centerBaseline, textPaint);
        }

        List<EpgProgramme> programmes = windowProgrammes(row, windowStart, windowEnd);
        EpgProgramme focusedProgramme = focusedRow
                ? EpgGuideNavigator.programmeAt(programmes, navigator.getFocusMillis())
                : null;
        if (programmes.isEmpty()) {
            textPaint.setTextSize(sp(10));
            textPaint.setColor(TEXT_PAST);
            canvas.drawText(getContext().getString(R.string.epg_no_information),
                    gridLeft + dp(2), centerBaseline, textPaint);
            return;
        }
        for (EpgProgramme programme : programmes) {
            float startX = xFor(programme.getStartMillis(), gridLeft, gridWidth, windowStart);
            float blockLeft = Math.max(gridLeft, startX);
            float blockRight = Math.min(right, xFor(programme.getStopMillis(), gridLeft, gridWidth, windowStart));
            if (blockRight - blockLeft < dp(6)) continue;
            if (programme == focusedProgramme) continue;
            float tileLeft = blockLeft + dp(1);
            float tileRight = blockRight - dp(1);
            drawProgram(canvas, row, programme, tileLeft, tileRight, rowTop, false, gridWidth);
        }
    }

    /**
     * Un programa: título y horario, sin fondo, caja ni riel. El texto entra 2 dp desde el inicio
     * de su tramo (coincide con el eje) y el horario va en cian cuando está al aire, siempre con
     * el mismo formato «HH:mm – HH:mm».
     */
    private void drawProgram(Canvas canvas, int row, EpgProgramme programme, float tileLeft, float tileRight,
                             float rowTop, boolean focused, float gridWidth) {
        boolean past = programme.getStopMillis() <= nowMillis;
        boolean onAir = programme.getStartMillis() <= nowMillis && !past;
        float textLeft = tileLeft + dp(1);
        float textWidth = tileRight - textLeft - dp(11);
        if (textWidth < dp(34)) return;
        String title = programme.getTitle();
        boolean reminded = source.hasReminder(row, programme);
        textPaint.setTextSize(sp(10));
        textPaint.setTypeface(focused ? bold : regular);
        textPaint.setColor(focused ? WHITE : onAir ? TEXT_ON_AIR : past ? TEXT_PAST : TEXT_FUTURE);
        float titleRoom = reminded ? textWidth - dp(10) : textWidth;
        String shownTitle = titleLabel(programme, title, Math.max(0f, titleRoom), focused,
                gridWidth);
        float titleBaseline = rowTop + dp(11.5f);
        canvas.drawText(shownTitle, textLeft, titleBaseline, textPaint);
        float titleWidth = textPaint.measureText(shownTitle);
        if (reminded && titleRoom > dp(14)) {
            drawReminderRing(canvas, textLeft + titleWidth + dp(6), titleBaseline - sp(3.3f));
        }
        textPaint.setTypeface(regular);
        smallPaint.setTypeface(regular);
        smallPaint.setTextSize(sp(7));
        smallPaint.setColor(onAir ? CYAN : focused ? TIME_FOCUSED : past ? 0x52FFFFFF : TIME_OTHER);
        String range = TextUtils.ellipsize(range(programme), smallPaint, textWidth,
                TextUtils.TruncateAt.END).toString();
        canvas.drawText(range, textLeft, rowTop + dp(25f), smallPaint);
    }

    /** Programa con foco: el mismo texto, en negrita blanca, sin subrayado ni riel. */
    private void drawLiftedFocus(Canvas canvas) {
        if (liftedProgramme == null) return;
        drawProgram(canvas, liftedRow, liftedProgramme, liftedLeft, liftedRight, liftedTop,
                true, liftedGridWidth);
    }

    /** Recordatorio: anillo cian sin relleno, centrado en ({@code cx}, {@code cy}). */
    private void drawReminderRing(Canvas canvas, float cx, float cy) {
        fillPaint.setStyle(Paint.Style.STROKE);
        fillPaint.setStrokeWidth(dp(0.75f));
        fillPaint.setColor(CYAN);
        canvas.drawCircle(cx, cy, dp(2.4f), fillPaint);
        fillPaint.setStyle(Paint.Style.FILL);
    }

    /**
     * Dibuja el logo con tamaño óptico ({@link LogoFit}): la misma superficie visual para
     * todos, sin pasar {@code maxWidth}×{@code maxHeight}. Queda centrado en vertical dentro
     * de la franja {@code y}..{@code y + bandHeight}; devuelve el ancho dibujado. La fila se
     * dibuja igual que la de ESPN 7; si hay texto aparte, se compone debajo sin tocarla.
     */
    private float drawBitmapFit(Canvas canvas, Bitmap bitmap, Bitmap below,
                                LogoFit.Below belowSpec, float x, float y, float bandHeight,
                                float area, float maxWidth, float maxHeight, boolean center) {
        if (bitmap.getWidth() <= 0 || bitmap.getHeight() <= 0) return 0f;
        float[] size = LogoFit.opticalSize(bitmap, area, maxWidth, maxHeight);
        float drawWidth = size[0];
        float drawHeight = size[1];
        // Un logo agrandado a mano (o por tinta) no puede salirse de su franja ni de su celda.
        float fit = Math.min(1f, Math.min(bandHeight / drawHeight, maxWidth * 1.2f / drawWidth));
        drawWidth *= fit;
        drawHeight *= fit;
        int[] hboFile = LogoFit.hboRowFile(bitmap);
        if (hboFile != null) {
            // HBO, HBO 2 y HBO Plus: letras idénticas y el sufijo aparte, centrados en la celda
            // como un logo del ancho de las letras; el sufijo («2» o «+») sale a la derecha.
            float k = LogoFit.hboRowScale(bitmap, area, maxWidth, maxHeight);
            float hboFit = Math.min(1f, Math.min(bandHeight / (LogoFit.HBO_CANVAS_HEIGHT * k),
                    maxWidth * 1.2f / (LogoFit.HBO_CANVAS_WIDTH * k)));
            k *= hboFit;
            int letterWidth = Math.max(1, Math.round(LogoFit.HBO_CANVAS_WIDTH * k));
            int letterHeight = Math.max(1, Math.round(LogoFit.HBO_CANVAS_HEIGHT * k));
            int suffixWidth = Math.max(0,
                    Math.round((hboFile[0] - LogoFit.HBO_CANVAS_WIDTH) * k));
            Bitmap shown = LogoFit.hboRowForDisplay(bitmap, letterWidth, letterHeight,
                    suffixWidth, letterHeight);
            int left = Math.round(x + (maxWidth - letterWidth) / 2f);
            int top = Math.round(y + (bandHeight - shown.getHeight()) / 2f);
            boolean hboDark = LogoFit.isDarkMonochrome(bitmap);
            if (hboDark) bitmapPaint.setColorFilter(WHITE_LOGO_FILTER);
            canvas.drawBitmap(shown, left, top, bitmapPaint);
            if (hboDark) bitmapPaint.setColorFilter(null);
            return shown.getWidth();
        }
        if (LogoFit.stacked(bitmap) != null && LogoFit.isHboBitmap(bitmap)) {
            // HBO Family, Pop y Xtreme: el texto va siempre a su tamaño natural, con el mismo
            // k que las letras; si «letras + hueco + texto» no entra en la franja, se achica k
            // (letras y texto juntos) hasta que entre.
            float k = LogoFit.hboRowScale(bitmap, area, maxWidth, maxHeight);
            float hboFit = Math.min(1f, Math.min(bandHeight / (LogoFit.HBO_CANVAS_HEIGHT * k),
                    maxWidth * 1.2f / (LogoFit.HBO_CANVAS_WIDTH * k)));
            k *= hboFit;
            LogoFit.Stacked spec = LogoFit.stacked(bitmap);
            int[] file = LogoFit.hboFileSize(bitmap);
            float stackRows = LogoFit.HBO_CANVAS_HEIGHT + LogoFit.HBO_STACKED_GAP_FILE_PX
                    + (file[1] - spec.splitRow);
            float available = bandHeight - 2f * dp(0.5f);
            k = Math.min(k, available / stackRows);
            int letterWidth = Math.max(1, Math.round(LogoFit.HBO_CANVAS_WIDTH * k));
            int letterHeight = Math.max(1, Math.round(LogoFit.HBO_CANVAS_HEIGHT * k));
            int left = Math.round(x + (maxWidth - letterWidth) / 2f);
            float gapPx = Math.round(LogoFit.HBO_STACKED_GAP_FILE_PX * k);
            float belowNatural = (file[1] - spec.splitRow) * k;
            float total = letterHeight + gapPx + belowNatural;
            int top = Math.round(y + (bandHeight - total) / 2f);
            int budget = Math.round((y + bandHeight) - (top + letterHeight) - dp(0.5f));
            // El redondeo no debe quitarle al texto ni un píxel de su tamaño natural.
            if (budget < gapPx + belowNatural) budget++;
            Bitmap shown = LogoFit.hboStackedForDisplay(bitmap, letterWidth, letterHeight, budget);
            boolean hboDark = LogoFit.isDarkMonochrome(bitmap);
            if (hboDark) bitmapPaint.setColorFilter(WHITE_LOGO_FILTER);
            canvas.drawBitmap(shown, left, top, bitmapPaint);
            if (hboDark) bitmapPaint.setColorFilter(null);
            return letterWidth;
        }
        float drawLeft = center ? x + (maxWidth - drawWidth) / 2f : x;
        float drawTop = y + (bandHeight - drawHeight) / 2f;
        int width = Math.max(1, Math.round(drawWidth));
        int height = Math.max(1, Math.round(drawHeight));
        int left = Math.round(drawLeft);
        int top = Math.round(drawTop);
        Bitmap exact = LogoFit.exactForDisplay(bitmap, width, height);
        Bitmap shown = exact;
        if (belowSpec != null && below != null && !below.isRecycled()) {
            // Del borde de abajo de las letras al borde de la franja, menos medio dp de aire.
            int budget = Math.round((y + bandHeight) - (top + height) - dp(0.5f));
            Bitmap composite = guideComposite(exact, below, belowSpec, budget);
            if (composite != null) shown = composite;
        }
        boolean darkWordmark = LogoFit.isDarkMonochrome(bitmap);
        if (darkWordmark) bitmapPaint.setColorFilter(WHITE_LOGO_FILTER);
        canvas.drawBitmap(shown, left, top, bitmapPaint);
        if (darkWordmark) bitmapPaint.setColorFilter(null);
        return width;
    }

    /**
     * Compone la fila exacta (sin remuestrearla) con el texto de abajo, como el OSD. Se guarda
     * por bitmap de fila para no rearmarlo en cada cuadro; la fila queda en el mismo lugar.
     */
    private Bitmap guideComposite(Bitmap row, Bitmap below, LogoFit.Below spec, int budgetPx) {
        ComposedLogo cached = composedLogos.get(row);
        if (cached != null && cached.below == below && cached.spec == spec
                && cached.budgetPx == budgetPx && !cached.bitmap.isRecycled()) {
            return cached.bitmap;
        }
        int rowWidth = row.getWidth();
        int rowHeight = row.getHeight();
        int[] rowPixels = new int[rowWidth * rowHeight];
        row.getPixels(rowPixels, 0, rowWidth, 0, 0, rowWidth, rowHeight);
        int belowWidth = below.getWidth();
        int belowHeight = below.getHeight();
        int[] belowPixels = new int[belowWidth * belowHeight];
        below.getPixels(belowPixels, 0, belowWidth, 0, 0, belowWidth, belowHeight);
        LogoFit.BelowComposite composite = LogoFit.composeBelow(
                rowPixels, rowWidth, rowHeight, belowPixels, belowWidth, belowHeight,
                GUIDE_BELOW_GAP_FILE_PX, spec.centerColumn, spec.align, budgetPx);
        if (composite.width <= 0 || composite.height <= rowHeight) return null;
        Bitmap result = Bitmap.createBitmap(composite.pixels, composite.width, composite.height,
                Bitmap.Config.ARGB_8888);
        result.prepareToDraw();
        composedLogos.put(row, new ComposedLogo(below, spec, budgetPx, result));
        return result;
    }

    private static final class ComposedLogo {
        final Bitmap below;
        final LogoFit.Below spec;
        final int budgetPx;
        final Bitmap bitmap;

        ComposedLogo(Bitmap below, LogoFit.Below spec, int budgetPx, Bitmap bitmap) {
            this.below = below;
            this.spec = spec;
            this.budgetPx = budgetPx;
            this.bitmap = bitmap;
        }
    }

    private String scheduleText(EpgProgramme programme) {
        String text = range(programme);
        if (!sameDay(programme.getStartMillis(), nowMillis)) {
            text = capitalize(dayFormat.format(new Date(programme.getStartMillis()))) + " · " + text;
        }
        if (programme.getStartMillis() <= nowMillis && nowMillis < programme.getStopMillis()) {
            return text + " · " + getContext().getString(R.string.guide_remaining,
                    formatDuration(programme.getStopMillis() - nowMillis));
        }
        if (programme.getStartMillis() > nowMillis) {
            return text + " · " + getContext().getString(R.string.guide_starts_in,
                    formatDuration(programme.getStartMillis() - nowMillis));
        }
        return text;
    }

    /** Duración legible: «37 min», «2 h», «1 h 20 min». */
    static String formatDuration(long millis) {
        long minutes = Math.max(1L, (millis + 59_999L) / 60_000L);
        if (minutes < 60) return minutes + " min";
        long hours = minutes / 60;
        long rest = minutes % 60;
        return rest == 0 ? hours + " h" : hours + " h " + rest + " min";
    }

    private boolean sameDay(long a, long b) {
        return dayKeyFormat.format(new Date(a)).equals(dayKeyFormat.format(new Date(b)));
    }

    private String range(EpgProgramme programme) {
        return staticRange(programme);
    }

    private static float span(float[] widths, int from, int to, float gap) {
        float total = 0f;
        for (int i = from; i <= to; i++) total += widths[i] + (i > from ? gap : 0f);
        return total;
    }

    private static float xFor(long millis, float gridLeft, float gridWidth, long windowStart) {
        return gridLeft + gridWidth * (millis - windowStart) / (float) EpgGuideNavigator.WINDOW_MILLIS;
    }

    private static String capitalize(String value) {
        if (value == null || value.isEmpty()) return "";
        return value.substring(0, 1).toUpperCase(Locale.ROOT) + value.substring(1);
    }
}
