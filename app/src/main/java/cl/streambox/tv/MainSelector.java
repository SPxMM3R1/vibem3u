package cl.streambox.tv;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Dialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.Log;
import android.util.TypedValue;
import android.view.KeyEvent;
import android.view.View;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

import androidx.media3.common.AudioAttributes;
import androidx.media3.common.C;
import androidx.media3.common.Format;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.Tracks;
import androidx.media3.common.VideoSize;
import androidx.media3.common.text.Cue;
import androidx.media3.common.text.CueGroup;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.okhttp.OkHttpDataSource;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.Renderer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer;
import androidx.media3.ui.PlayerView;

import okhttp3.OkHttpClient;

import java.net.URI;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Selector «Fuentes y calidades» y acciones del canal.
 * Capa de MainActivity (separada en la 0.6.03; el código se movió tal cual).
 */
@UnstableApi
abstract class MainSelector extends MainGuide {
    boolean isSourceSelectorVisible() {
        return sourceSelectorOverlay != null
                && sourceSelectorOverlay.getVisibility() == View.VISIBLE;
    }

    /** Opens the shared source/quality chooser without disturbing the current player. */
    void openPlaybackSourceSelector() {
        if (exiting || resourcesReleased || settingsOpen || player == null
                || !hasWindowFocus() || playbackChannel == null
                || playbackResolutionTask != null
                || streamResolverRegistry == null) return;
        Channel versionsChannel = TvVooBackup.hasTvVoo(playbackChannel)
                ? TvVooBackup.resolutionChannel(playbackChannel) : playbackChannel;
        if (versionsChannel == null) versionsChannel = playbackChannel;
        StreamResolver resolver = streamResolverRegistry.find(versionsChannel);
        if (isSourceSelectorVisible() || sourceCandidateTask != null) return;

        mainHandler.removeCallbacks(hideProgrammeDetailWithOverlay);
        hideProgrammeDetail.run();
        // Moderno: el selector flota a la derecha sin degradado inferior; la información del
        // canal abajo a la izquierda competiría con él, así que se oculta (0.5.95).
        mainHandler.removeCallbacks(hideOverlay);
        hideOverlay.run();
        sourceSelectorTitle.setText(getString(R.string.source_selector_title));
        // Moderno: «CALIDAD · 036 · TVN», con número y nombre como el OSD (0.6.22).
        minimalChannelLabel = String.format(Locale.ROOT, "%03d",
                publishedPlaybackCatalog.numberFor(playbackChannel, channelIndex + 1))
                + " · " + playbackChannel.getName();
        sourceSelectorChannel.setText(minimalChannelLabel);
        sourceSelectorOverlay.setVisibility(View.VISIBLE);
        updateDiagnosticsVisibility();
        // Animaciones B: la franja sube desde abajo con resorte.
        Motion.enter(findViewById(R.id.source_selector_panel), 0, dp(28f));
        // Moderno: «Cargando…» o «Buffer insuficiente» suben a la zona libre, sobre la franja
        // del selector, en vez de quedar debajo de su texto (0.6.22: antes iba a la izquierda).
        if (loadingPanel != null) {
            View panel = findViewById(R.id.source_selector_panel);
            int height = panel != null && panel.getHeight() > 0 ? panel.getHeight() : dp(170);
            loadingPanel.setTranslationY(-height / 2f);
        }
        sourceSelectorFixedHint = resolver instanceof TvVooStreamResolver;
        selectorBlocks = null;
        selectorBlocksRestore = null;
        selectorBlocksOpening = true;
        if (resolver != null && SelectorLabels.supportsSourceSelector(resolver)) {
            startSourceSelectorQuery(playbackChannel, versionsChannel, resolver);
            // Moderno (0.5.92): mientras consulta ya están las filas que tendrá al final
            // (versiones conocidas o una fila «Consultando…») y las acciones de «Este canal».
            // Antes reservaba 5 filas vacías y el panel se encogía al cargar.
            List<TvVooStreamResolver.PlannedVersion> planned = sourceSelectorFixedHint
                    ? ((TvVooStreamResolver) resolver).plannedVersions(versionsChannel) : null;
            if (sourceSelectorFixedHint) {
                renderProviderPlaceholders(planned);
            } else if (planned != null && !planned.isEmpty()) {
                renderSourcePlaceholders(planned);
            } else {
                renderLoadingPlaceholder(SelectorLabels.providerLabel(resolver));
            }
        } else {
            renderDirectQualitySelector(playbackChannel);
        }
    }

    /** TvVoo moderno: el subtítulo no cambia y las filas no se mueven mientras carga. */
    boolean sourceSelectorFixedHint;
    /** Acciones de «Este canal»: van después de las opciones en sourceCandidateViews. */
    final List<Runnable> sourceActionRunnables = new ArrayList<>();

    // ------------------------------------------------------------------------------------
    // Selector moderno minimalista (0.5.95; escenario abajo desde la 0.6.22): texto flotante
    // sobre un difuminado, sin paneles ni tarjetas. Paso 3: ◀ ▶ viaja entre bloques y da la
    // vuelta; OK entra o ejecuta; Atrás sale del bloque y otro Atrás cierra; ▲ ▼ rebota.
    // sourceCandidateViews conserva el orden de playbackOptions y después las acciones.

    // Paso 3 (mockup `07-navegacion-selector`): el movimiento va por bloques (`SelectorBlocks`,
    // clase pura). Por índice de sourceCandidateViews: bloque, id estable, si está en uso y
    // tipo de vista (segmento de texto, opción de texto o barra), para repintar todo desde el
    // modelo al cambiar el foco en vez de que cada vista se pinte sola.
    static final int SELECTOR_ITEM_SEGMENT = 1;
    static final int SELECTOR_ITEM_OPTION = 2;
    static final int SELECTOR_ITEM_BAR = 3;
    final List<SelectorBlocks.Block> selectorItemBlocks = new ArrayList<>();
    final List<String> selectorItemIds = new ArrayList<>();
    final List<Boolean> selectorItemInUse = new ArrayList<>();
    final List<Integer> selectorItemKinds = new ArrayList<>();
    /** Encabezados guardados para marcar el bloque actual (amarillo, SemiBold). */
    TextView calidadLabelView;
    TextView ladderLabelView;
    TextView inlineLabelView;
    SelectorBlocks.Block inlineLabelBlock = SelectorBlocks.Block.OPTIONS;
    /** Bloques del render actual y su restauración tras un redibujo en la misma apertura. */
    SelectorBlocks selectorBlocks;
    SelectorBlocks.Snapshot selectorBlocksRestore;
    boolean selectorBlocksOpening;


    void beginMinimalSelector() {
        selectorBlocksRestore = !selectorBlocksOpening && selectorBlocks != null
                ? selectorBlocks.snapshot() : null;
        detachSelectorItems();
        calidadLabelView = null;
        ladderLabelView = null;
        inlineLabelView = null;
        inlineLabelBlock = SelectorBlocks.Block.OPTIONS;
        sourceSelectorOptions.removeAllViews();
        sourceActionRunnables.clear();
        sourceSelectorCloseFocused = false;
        resetProviderStage();
        pulsePlayingVariant = "";
        minimalHeroFallbackTitle = "";
        pulseFitAttempts = 0;
        inlineFitAttempts = 0;
        alignSelectorHero();
    }

    /**
     * Vacía las opciones y sus datos a la vez. Primero les quita el aviso de foco: al sacarlas de
     * la pantalla Android pasa el foco de una a otra, y ese aviso leería datos ya borrados.
     */
    void detachSelectorItems() {
        for (View item : sourceCandidateViews) item.setOnFocusChangeListener(null);
        sourceCandidateViews.clear();
        selectorItemBlocks.clear();
        selectorItemIds.clear();
        selectorItemInUse.clear();
        selectorItemKinds.clear();
    }

    /** Etiqueta a 36 dp sobre la calidad grande y esta a 24 dp sobre los encabezados. */
    void alignSelectorHero() {
        View hero = findViewById(R.id.source_selector_hero);
        View stage = findViewById(R.id.source_selector_stage);
        TextView eyebrow = findViewById(R.id.source_selector_channel);
        if (hero == null || stage == null || eyebrow == null) return;
        setTopMargin(hero, baselineGap(eyebrow.getPaint(), sourceSelectorTitle.getPaint(),
                BASE_EYEBROW_DP - BASE_BIG_DP));
        setTopMargin(stage, baselineGap(sourceSelectorTitle.getPaint(),
                textPaint(AppFonts.medium(this), TYPE_LABEL_SP), BASE_BIG_DP - BASE_HEADER_DP));
    }

    private static void setTopMargin(View view, int topMargin) {
        ViewGroup.MarginLayoutParams params = (ViewGroup.MarginLayoutParams) view.getLayoutParams();
        if (params.topMargin == topMargin) return;
        params.topMargin = topMargin;
        view.setLayoutParams(params);
    }

    // Escenario (0.6.22, mockup «F2» aprobado) al rediseño aprobado (paso 1: posiciones, textos
    // y velo; paso 2: Señales y TvVoo como una sola pieza de barras finas; mockups
    // `07-navegacion-selector`/`07-nav-nav-senales`, medidas en `selector_pulsos.py`): el
    // selector moderno es una franja abajo con el lenguaje del OSD. Líneas base desde el borde
    // inferior: subtítulos, marcas y línea técnica a 24 dp; valores de Calidad a 37; acciones
    // a 48; encabezados de bloque a 61; calidad grande a 85; etiqueta superior a 121. Son
    // líneas base, no bordes: cada margen descuenta la bajada de la letra (descent ≈ 0,244 ×
    // tamaño, redondeado). Contenido a 32 dp de la izquierda y a 36 del borde derecho (ver
    // source_selector_overlay.xml). El paso 3 trae el movimiento por bloques: encabezado del
    // bloque actual amarillo SemiBold, foco blanco 100 % dentro del bloque y cian solo ahí.
    // La calidad grande (29 sp), su meta (12 sp) y el barrido (6,5 sp) van en el layout.
    static final float TYPE_OPTION_SP = 12f;     // valores de Calidad y versiones en línea
    static final float TYPE_ACTION_SP = 11f;     // «Ocultar en esta TV» y «Papelera»
    static final float TYPE_INLINE_SP = 11f;     // señal o versiones en línea
    static final float TYPE_DETAIL_SP = 7f;      // Mbps bajo cada valor
    static final float TYPE_LABEL_SP = 7.5f;     // etiqueta superior y «CALIDAD»/«SEÑALES · …»
    static final float TYPE_TECH_SP = 10f;       // línea técnica
    static final int SELECTOR_IN_USE = 0xFF00B8D9;
    /** Ancho máximo de un tramo de la escala (el texto manda: van a 19 dp entre opciones). */
    static final int STAGE_SEGMENT_DP = 112;
    /** La escala no pasa de esta fracción del ancho: a su derecha van las acciones. */
    static final float STAGE_LADDER_MAX_FRACTION = 0.6f;

    /** Líneas base del selector, en dp desde el borde inferior (mockup `07-navegacion-selector`). */
    static final float BASE_EYEBROW_DP = 121f;
    static final float BASE_BIG_DP = 85f;
    static final float BASE_HEADER_DP = 61f;
    static final float BASE_ACTIONS_DP = 48f;
    static final float BASE_VALUE_DP = 37f;
    static final float BASE_BOTTOM_DP = 24f;
    /** Margen inferior de `source_selector_panel`: el pie de las columnas. */
    static final float PANEL_BOTTOM_DP = 16f;
    /** Aire interno de cada columna para lo que sobresale (marcas, SemiBold); no la corre. */
    static final float COLUMN_BLEED_DP = 4f;

    /** Pintura con la letra y el tamaño de un texto que todavía no existe, para medirlo. */
    android.graphics.Paint textPaint(android.graphics.Typeface typeface, float sp) {
        android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(typeface);
        paint.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp,
                getResources().getDisplayMetrics()));
        return paint;
    }

    /**
     * Margen entre dos textos sin relleno de fuente para que sus líneas base queden a
     * {@code distanceDp}: sale de la bajada y la subida reales de cada letra, no de un promedio.
     */
    int baselineGap(android.graphics.Paint upper, android.graphics.Paint lower, float distanceDp) {
        return dp(distanceDp) - upper.getFontMetricsInt().descent + lower.getFontMetricsInt().ascent;
    }

    /** Relleno bajo el último texto de una columna para que su línea base quede a 24 dp. */
    int bottomPadding(android.graphics.Paint last) {
        return dp(BASE_BOTTOM_DP - PANEL_BOTTOM_DP) - last.getFontMetricsInt().descent;
    }

    TextView minimalSectionLabel(String text) {
        TextView label = new TextView(this);
        label.setText(text.toUpperCase(java.util.Locale.ROOT));
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, TYPE_LABEL_SP);
        label.setLetterSpacing(0.2f);
        label.setTypeface(AppFonts.medium(this));
        label.setTextColor(0x6BFFFFFF);
        label.setIncludeFontPadding(false);
        return label;
    }

    /**
     * Una opción de texto en línea: título (con su detalle tenue); en uso, en cian. Una acción
     * ({@code action}) con foco va amarilla en Medium (paso 3): su ancho se reserva ya en
     * Medium para que el cambio de grosor no mueva a la vecina. Sin línea de foco ni agrandado:
     * el modelo repinta todo al cambiar el foco ({@link #refreshSelectorVisuals}).
     */
    View minimalOption(CharSequence title, boolean inUse, boolean off, boolean danger,
                       float titleSp, boolean action) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setFocusable(true);
        box.setFocusableInTouchMode(true);
        LinearLayout titleLine = new LinearLayout(this);
        titleLine.setOrientation(LinearLayout.HORIZONTAL);
        titleLine.setGravity(Gravity.CENTER_VERTICAL);
        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, titleSp);
        titleView.setTypeface(AppFonts.regular(this));
        titleView.setIncludeFontPadding(false);
        titleView.setSingleLine(true);
        int restColor = danger ? 0xFFFF9A9A : inUse ? SELECTOR_IN_USE : 0x9EFFFFFF;
        titleView.setTextColor(restColor);
        titleView.setShadowLayer(dp(3), 0, dp(1), 0x73000000);
        int titleWidth = action
                ? measureTextPx(titleView, AppFonts.medium(this), title)
                : LinearLayout.LayoutParams.WRAP_CONTENT;
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                titleWidth > 0 ? titleWidth : LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        // La caja ocupa el ancho en Regular; lo que crece en Medium sobresale sin correr nada.
        if (titleWidth > 0) {
            titleParams.setMarginEnd(Math.min(0, measureTextPx(titleView,
                    AppFonts.regular(this), title) - titleWidth));
        }
        titleLine.addView(titleView, titleParams);
        box.setClipChildren(false);
        box.addView(titleLine, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        if (off) box.setAlpha(0.4f);
        box.setTag(R.id.source_selector_options, (View.OnFocusChangeListener) (view, focused) ->
                refreshSelectorVisuals());
        return box;
    }

    /** Ancho (px) de un texto con otro grosor, sin dibujarlo: reserva el ancho del foco. */
    int measureTextPx(TextView view, android.graphics.Typeface typeface, CharSequence text) {
        android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(typeface);
        paint.setTextSize(view.getTextSize());
        paint.setLetterSpacing(view.getLetterSpacing());
        return (int) Math.ceil(paint.measureText(text == null ? "" : text.toString()));
    }

    /**
     * Un valor de la escala con su subtítulo pegado debajo (Calidad: «720p» a 37 dp del borde
     * inferior y «3.4 Mbps» a 24). Siempre lleva línea de subtítulo, aunque vacía, para que las
     * opciones de una fila compartan línea base. En uso: valor en cian y subtítulo en cian al 80 %.
     */
    View minimalSegment(String title, String subtitle, boolean inUse, boolean off, int width) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setFocusable(true);
        box.setFocusableInTouchMode(true);
        LinearLayout text = new LinearLayout(this);
        text.setOrientation(LinearLayout.VERTICAL);
        TextView titleView = new TextView(this);
        titleView.setText(title);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, TYPE_OPTION_SP);
        titleView.setTypeface(AppFonts.regular(this));
        titleView.setIncludeFontPadding(false);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        if (width > 0) titleView.setMaxWidth(Math.max(1, width - dp(9)));
        int restColor = inUse ? SELECTOR_IN_USE : 0x9EFFFFFF;
        int restSubColor = inUse ? 0xCC00B8D9 : 0x6BFFFFFF;
        titleView.setTextColor(restColor);
        titleView.setShadowLayer(dp(3), 0, dp(1), 0x73000000);
        // Con foco el valor va en SemiBold (paso 3): el ancho se reserva ya en SemiBold para
        // que el cambio de grosor no mueva a las vecinas ni las líneas base.
        int reservedWidth = measureTextPx(titleView, AppFonts.semiBold(this), title);
        if (width > 0) reservedWidth = Math.min(reservedWidth, Math.max(1, width - dp(9)));
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                reservedWidth > 0 ? reservedWidth : LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        // La columna ocupa el ancho en Regular, como el mockup; el SemiBold sobresale 1 o 2 px.
        if (reservedWidth > 0) {
            titleParams.setMarginEnd(Math.min(0, measureTextPx(titleView,
                    AppFonts.regular(this), title) - reservedWidth));
        }
        text.addView(titleView, titleParams);
        box.setClipChildren(false);
        TextView subtitleView = new TextView(this);
        subtitleView.setText(subtitle == null ? "" : subtitle);
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, TYPE_DETAIL_SP);
        subtitleView.setTypeface(AppFonts.regular(this));
        subtitleView.setFontFeatureSettings("tnum");
        subtitleView.setIncludeFontPadding(false);
        subtitleView.setSingleLine(true);
        subtitleView.setEllipsize(TextUtils.TruncateAt.END);
        if (width > 0) subtitleView.setMaxWidth(Math.max(1, width - dp(9)));
        subtitleView.setTextColor(restSubColor);
        subtitleView.setShadowLayer(dp(3), 0, dp(1), 0x73000000);
        LinearLayout.LayoutParams subParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        subParams.topMargin = baselineGap(titleView.getPaint(), subtitleView.getPaint(),
                BASE_VALUE_DP - BASE_BOTTOM_DP);
        text.addView(subtitleView, subParams);
        box.setPadding(0, 0, 0, bottomPadding(subtitleView.getPaint()));
        box.addView(text, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        if (off) box.setAlpha(0.4f);
        box.setTag(R.id.source_selector_options, (View.OnFocusChangeListener) (view, focused) ->
                refreshSelectorVisuals());
        return box;
    }

    // Barras finas (rediseño aprobado, paso 2): Señales y TvVoo son la misma pieza, una barra
    // por versión de 1,5 dp cada 9 dp desde el borde izquierdo del encabezado, sin esquinas
    // redondeadas; la base va a 35 dp del borde inferior de la pantalla y la más alta mide
    // 18,5 dp (mockup `07-navegacion-selector`, `pulse()` de `selector_pulsos.py`, 1 px = 0,5 dp).
    // Señales: alto según bitrate medido, como siempre. TvVoo no entrega bitrate: alto según
    // resolución (`SelectorPulseModel.tvvooBarHeightDp`). Sin señal, 1×3 dp al 14 %; sin medir,
    // 5 dp. La marca va bajo la barra, centrada en ella, con su línea base a 24 dp, solo en la
    // que está en uso y en la que tiene el foco, y no puede ensanchar la barra ni correr a las
    // vecinas: vive en la misma caja fija de 9 dp, en capas sobre la barra.
    static final float PULSE_MARK_SP = 6.5f;
    /** De la base de la barra a la línea base de la marca: 35 − 24 dp. */
    static final float PULSE_BASE_TO_MARK_DP = 11f;
    /** De la línea base de la marca al borde de la caja (sobre los 6,5 dp de pie de columna). */
    static final float PULSE_MARK_DESCENT_DP = 1.5f;
    /** Pie de una columna de barras: con la bajada de la marca deja su línea base a 24 dp. */
    static final float PULSE_FOOT_DP = BASE_BOTTOM_DP - PANEL_BOTTOM_DP - PULSE_MARK_DESCENT_DP;
    static final int PULSE_COLOR_REST = 0x42FFFFFF;       // blanco 26 %
    static final int PULSE_COLOR_NONE = 0x24FFFFFF;       // blanco 14 % (sin señal / probando)
    static final int PULSE_COLOR_IN_USE_OTHER = 0xB3FFFFFF; // blanco 70 % (en uso, foco en otro bloque)
    static final int SELECTOR_FOCUS_YELLOW = 0xFFFFD54A;  // bloque actual / acción con foco (paso 3)

    /** Calidad diaria (backups.json) de cada señal directa, por su variantId. */
    final Map<String, PublishedDirectBackups.Quality> pulseQuality = new HashMap<>();
    /** Barras de TvVoo: la misma pieza que las directas, sin medición de bitrate. */
    final List<SelectorPulseModel.PulseBar> tvvooBars = new ArrayList<>();
    /** Título grande a restaurar al salir de las barras (lo que está sonando). */
    String minimalHeroFallbackTitle = "";
    android.widget.HorizontalScrollView signalsScroller;
    android.widget.HorizontalScrollView tvvooScroller;
    android.widget.HorizontalScrollView inlinePulseScroller;
    TextView signalsLabelView;
    /** TvVoo no cabe sin desplazar sus barras: el encabezado lleva la posición del foco. */
    boolean tvvooBarsScroll;
    int pulseFitAttempts;
    int inlineFitAttempts;

    /**
     * Selector «Pulso» liviano (2026-12-05, issue del usuario): al abrir se piden solo la lista
     * maestra y la de medios de cada señal (unos KB) y, al enfocar una barra, HEAD + Range corto
     * para el bitrate medido y el SPS. Un solo hilo cancelable al cerrar; lo medido se guarda
     * 10 minutos por canal + variante para no repetir pedidos al reabrir.
     */
    static final long PULSE_MIN_BUFFER_MS = 8_000L;

    final ExecutorService pulseExecutor = idlePool(1, "vibem3u-pulse", true);
    final Map<String, SelectorPulseModel.PulseEntry> pulseCache = new HashMap<>();
    final Set<String> pulsePending = new HashSet<>();
    final List<Future<?>> pulseJobs = new ArrayList<>();
    final List<SelectorPulseModel.PulseBar> pulseBars = new ArrayList<>();
    final java.util.concurrent.atomic.AtomicLong pulseSessionBytes =
            new java.util.concurrent.atomic.AtomicLong();
    String pulseLiveChannel = "";
    int pulseSession;

    /**
     * Señal que suena (0.6.60, pedido del usuario: «si está en reproducción, ¿no debería usar los
     * datos en tiempo real?»): se reconoce con la misma regla que la pinta de verde, no por su URL
     * (TVN y otros abren por su resolutor y la URL no calza), y nunca se vuelve a bajar.
     */
    String pulsePlayingVariant = "";

    /** Mientras el selector está abierto, la barra de la que suena sigue al reproductor. */
    final Runnable pulsePlayingTick = new Runnable() {
        @Override
        public void run() {
            if (!isSourceSelectorVisible() || pulsePlayingVariant.isEmpty()) return;
            for (SelectorPulseModel.PulseBar item : pulseBars) {
                if (!item.variant.equals(pulsePlayingVariant)) continue;
                item.quality = pulseQualityOf(item.variant);
                if (isVisuallyFocusedBar(item)) showFocusedBarHero(item);
            }
            refreshPulseBars();
            mainHandler.postDelayed(this, 1_000L);
        }
    };

    /**
     * Calidad a mostrar: la medida en vivo (HEAD/Range) si sigue fresca; si no, lo declarado en
     * la lista maestra; si falta algún dato, se completa con la diaria de backups.json. La que
     * suena usa lo que mide el reproductor.
     */
    PublishedDirectBackups.Quality pulseQualityOf(String variant) {
        if (variant.equals(pulsePlayingVariant)) {
            PublishedDirectBackups.Quality playing = playingQuality();
            if (playing != null && (playing.kbps > 0 || playing.height > 0)) return playing;
        }
        PublishedDirectBackups.Quality daily = pulseQuality.get(variant);
        SelectorPulseModel.PulseEntry entry = pulseEntry(variant);
        long now = SystemClock.elapsedRealtime();
        if (entry != null) {
            if (entry.measured != null && DirectPulse.isFresh(entry.measuredAt, now)) {
                return pulseMergeDaily(entry.measured, daily);
            }
            if (entry.probeQuality != null && DirectPulse.isFresh(entry.probedAt, now)) {
                return pulseMergeDaily(entry.probeQuality, daily);
            }
        }
        return daily;
    }

    /** Completa con la diaria lo que la medición o lo declarado no traigan. */
    static PublishedDirectBackups.Quality pulseMergeDaily(
            PublishedDirectBackups.Quality base,
            PublishedDirectBackups.Quality daily
    ) {
        if (base == null) return daily;
        if (daily == null) return base;
        boolean missingKbps = base.kbps < 64 && daily.kbps > 0;
        boolean missingHeight = base.height <= 0 && daily.height > 0;
        boolean missingFps = base.fps <= 0 && daily.fps > 0;
        if (!missingKbps && !missingHeight && !missingFps) return base;
        return new PublishedDirectBackups.Quality(
                base.height > 0 ? base.height : daily.height,
                missingKbps ? daily.kbps : base.kbps,
                base.fps > 0 ? base.fps : daily.fps,
                base.ok,
                base.live,
                base.height > 0 ? base.interlaced : daily.interlaced,
                base.height > 0 ? base.scanKnown : daily.scanKnown,
                base.declared,
                missingKbps,
                AppStrings.isBlank(base.codec) ? daily.codec : base.codec,
                base.ac3 || daily.ac3
        );
    }

    String pulseCacheKey(String variant) {
        return pulseLiveChannel + "\u0000" + variant;
    }

    SelectorPulseModel.PulseEntry pulseEntry(String variant) {
        return pulseCache.get(pulseCacheKey(variant));
    }

    void ensurePulseChannel(String channelKey) {
        if (channelKey.equals(pulseLiveChannel)) return;
        cancelPulseLiveMeasure();
        pulseLiveChannel = channelKey;
    }

    static PublishedDirectBackups.Quality pulseMeasuredQuality(
            HlsStreamValidator.PulseMeasurement measurement
    ) {
        VideoSampleInfo info = measurement.info;
        return new PublishedDirectBackups.Quality(
                info == null ? 0 : info.height,
                measurement.kbps,
                info == null ? 0 : info.fps,
                true,
                true,
                info != null && info.interlaced,
                info != null && "h264".equals(info.codec),
                false,
                false,
                info == null ? "" : info.codec
        );
    }

    /** Alto y color de las barras directas (el alto es relativo a la de más bitrate). */
    void refreshPulseBars() {
        refreshPulseColumn(pulseBars);
    }

    void refreshTvvooBars() {
        refreshPulseColumn(tvvooBars);
    }

    /**
     * Alto, ancho, color y marca de una columna de barras finas. Paso 3: con foco visual
     * (dentro de su bloque), blanco 100 % —también sin señal o en prueba, que sin foco siguen
     * al 14 %—; en uso, cian solo si el foco está entre bloques o dentro de esta columna, y
     * blanco 70 % si el foco está dentro de otro bloque (`inuse_cyan` del mockup); el resto,
     * blanco 26 %. La marca va del color de su barra y nunca ensancha la caja de 9 dp: si las
     * marcas de la en uso y del foco se pisarían, va solo la del foco
     * (`SelectorPulseModel.pulseMarkVisible`).
     */
    void refreshPulseColumn(List<SelectorPulseModel.PulseBar> items) {
        SelectorBlocks.Block columnBlock = !items.isEmpty() && items.get(0).tvvoo
                ? SelectorBlocks.Block.TVVOO : SelectorBlocks.Block.SIGNALS;
        boolean focusedHere = selectorBlocks != null
                && selectorBlocks.mode() == SelectorBlocks.Mode.INSIDE
                && selectorBlocks.isCurrent(columnBlock);
        String focusedId = focusedHere ? selectorBlocks.focusedItem() : null;
        boolean inUseCyan = selectorBlocks == null
                || selectorBlocks.mode() == SelectorBlocks.Mode.BETWEEN
                || selectorBlocks.isCurrent(columnBlock);
        int focusedPosition = -1;
        int inUsePosition = -1;
        int maxKbps = 1;
        for (SelectorPulseModel.PulseBar item : items) {
            if (focusedId != null && focusedId.equals(item.variant)) focusedPosition = item.position;
            else if (selectorBlocks == null && item.focused) focusedPosition = item.position;
            if (item.inUse) inUsePosition = item.position;
            if (!item.tvvoo && item.quality != null && item.quality.ok) {
                maxKbps = Math.max(maxKbps, item.quality.kbps);
            }
        }
        int maxBar = dp(SelectorPulseModel.PULSE_MAX_HEIGHT_DP);
        for (SelectorPulseModel.PulseBar item : items) {
            float widthDp;
            int height;
            int color;
            boolean dimNone = false;
            if (item.tvvoo) {
                boolean available = item.candidate != null && item.candidate.isAvailable();
                boolean pending = item.pending && !available;
                if (pending) {
                    height = dp(SelectorPulseModel.PULSE_UNMEASURED_HEIGHT_DP);
                    widthDp = SelectorPulseModel.PULSE_BAR_WIDTH_DP;
                    dimNone = true;
                } else if (!available) {
                    height = dp(SelectorPulseModel.PULSE_NO_SIGNAL_HEIGHT_DP);
                    widthDp = SelectorPulseModel.PULSE_NO_SIGNAL_WIDTH_DP;
                    dimNone = true;
                } else {
                    height = dp(SelectorPulseModel.tvvooBarHeightDp(
                            item.tvvooHeight, true, false));
                    widthDp = SelectorPulseModel.PULSE_BAR_WIDTH_DP;
                }
            } else {
                PublishedDirectBackups.Quality quality = item.quality;
                if (quality == null || (quality.ok && quality.kbps <= 0)) {
                    height = dp(SelectorPulseModel.PULSE_UNMEASURED_HEIGHT_DP);
                    widthDp = SelectorPulseModel.PULSE_BAR_WIDTH_DP;
                } else if (!quality.ok) {
                    height = dp(SelectorPulseModel.PULSE_NO_SIGNAL_HEIGHT_DP);
                    widthDp = SelectorPulseModel.PULSE_NO_SIGNAL_WIDTH_DP;
                    dimNone = true;
                } else {
                    height = Math.min(maxBar, Math.max(dp(4),
                            Math.round(maxBar * quality.kbps / (float) maxKbps)));
                    widthDp = SelectorPulseModel.PULSE_BAR_WIDTH_DP;
                }
            }
            boolean visuallyFocused = focusedId != null && focusedId.equals(item.variant)
                    || selectorBlocks == null && item.focused;
            color = visuallyFocused ? 0xFFFFFFFF
                    : dimNone ? PULSE_COLOR_NONE
                    : item.inUse ? (inUseCyan ? SELECTOR_IN_USE : PULSE_COLOR_IN_USE_OTHER)
                    : PULSE_COLOR_REST;
            ViewGroup.LayoutParams params = item.bar.getLayoutParams();
            int width = dp(widthDp);
            if (params != null && (params.width != width || params.height != height)) {
                params.width = width;
                params.height = height;
                item.bar.setLayoutParams(params);
            }
            item.shape.setColor(color);
            item.tag.setTextColor(color);
            boolean markVisible = !item.mark.isEmpty() && SelectorPulseModel.pulseMarkVisible(
                    item.position, inUsePosition, focusedPosition);
            item.tag.setVisibility(markVisible ? View.VISIBLE : View.INVISIBLE);
            // La marca centrada en su barra aunque esta mida 1 dp (sin señal): el centro de la
            // caja de 9 dp se corre a la izquierda hasta el centro real de la barra.
            if (item.tag.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams tagParams =
                        (FrameLayout.LayoutParams) item.tag.getLayoutParams();
                int offset = Math.round(
                        (dp(SelectorPulseModel.PULSE_PITCH_DP) - dp(widthDp)) / 2f);
                if (tagParams.leftMargin != -offset) {
                    tagParams.leftMargin = -offset;
                    item.tag.setLayoutParams(tagParams);
                }
            }
        }
    }

    /** Alto de la caja de una barra: base a 35 dp y la más alta a 18,5 dp (línea base a 24). */
    int pulseBoxHeight() {
        return dp(SelectorPulseModel.PULSE_MAX_HEIGHT_DP
                + PULSE_BASE_TO_MARK_DP + PULSE_MARK_DESCENT_DP);
    }

    /** Ancho total del contenido de barras, sin relleno a la izquierda (paso 3). */
    int pulseContentWidth(int bars) {
        if (bars <= 0) return dp(6);
        return bars * dp(SelectorPulseModel.PULSE_PITCH_DP) + dp(2);
    }

    /**
     * Fila de barras con base común; las marcas pueden salir de su caja sin correr a nadie.
     * Sin relleno a la izquierda: la primera barra empieza exactamente en el borde izquierdo
     * de su encabezado, y su marca puede salir hacia la izquierda sin cortarse (nadie recorta
     * a los hijos en esta cadena).
     */
    LinearLayout newPulseRow() {
        LinearLayout row = new LinearLayout(this);
        row.setBaselineAligned(false);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.BOTTOM);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        row.setPaddingRelative(0, 0, dp(2), 0);
        return row;
    }

    /** Scroller horizontal de una columna: sin indicadores, el foco se desplaza solo. */
    android.widget.HorizontalScrollView pulseScroller(LinearLayout row) {
        android.widget.HorizontalScrollView scroller =
                new android.widget.HorizontalScrollView(this);
        scroller.setHorizontalScrollBarEnabled(false);
        scroller.setFillViewport(false);
        scroller.setFocusable(false);
        scroller.setClipToPadding(false);
        scroller.setClipChildren(false);
        row.setClipChildren(false);
        scroller.addView(row, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.MATCH_PARENT));
        return scroller;
    }

    /** Deja la barra con foco a la vista dentro de su columna, si no cabe donde está. */
    void scrollPulseBarIntoView(SelectorPulseModel.PulseBar item) {
        if (item == null || item.scroller == null) return;
        android.widget.HorizontalScrollView scroller = item.scroller;
        scroller.post(() -> {
            if (!(item.bar.getParent() instanceof View)) return;
            View box = (View) item.bar.getParent();
            int visible = scroller.getWidth();
            if (visible <= 0) return;
            int left = box.getLeft();
            int right = left + box.getWidth();
            int x = scroller.getScrollX();
            int target = x;
            if (left < x) target = left;
            else if (right > x + visible) target = right - visible;
            target = Math.max(0, target);
            if (target != x) scroller.smoothScrollTo(target, 0);
        });
    }

    /**
     * Si las barras en línea no caben en el ancho del panel, el viewport se acorta a lo que
     * queda tras el rótulo y el foco se desplaza solo (15 barras deben caber sin desplazamiento).
     */
    void fitInlinePulseScroller() {
        android.widget.HorizontalScrollView scroller = inlinePulseScroller;
        if (scroller == null || stageInline == null) return;
        View panel = findViewById(R.id.source_selector_panel);
        int panelWidth = panel == null ? 0
                : panel.getWidth() - panel.getPaddingLeft() - panel.getPaddingRight();
        int labelWidth = 0;
        if (stageInline.getChildCount() > 0 && stageInline.getChildAt(0) instanceof TextView) {
            labelWidth = stageInline.getChildAt(0).getWidth() + dp(17);
        }
        if (panelWidth <= 0 || scroller.getWidth() <= 0) {
            if (++inlineFitAttempts < 8) stageInline.post(this::fitInlinePulseScroller);
            return;
        }
        inlineFitAttempts = 0;
        int available = panelWidth - labelWidth;
        int current = scroller.getLayoutParams().width;
        if (current > available && available > dp(27)) {
            ViewGroup.LayoutParams params = scroller.getLayoutParams();
            params.width = available;
            scroller.setLayoutParams(params);
            for (SelectorPulseModel.PulseBar item : pulseBars) {
                if (item.focused) scrollPulseBarIntoView(item);
            }
        }
    }

    /**
     * En pantallas, si las columnas de barras no caben antes de la línea técnica y las
     * acciones (que nunca se tapan), sus viewports se acortan —primero TvVoo, después Señales—
     * hasta el ancho de su encabezado, que no se corta; el foco queda a la vista. Sin
     * desplazamiento si caben (15 barras en una columna deben caber).
     */
    void fitPulseColumns() {
        if (stageLadder == null || stageRight == null) return;
        View panel = findViewById(R.id.source_selector_panel);
        int panelWidth = panel == null ? 0
                : panel.getWidth() - panel.getPaddingLeft() - panel.getPaddingRight();
        int ladderWidth = stageLadder.getWidth();
        int rightWidth = stageRight.getWidth();
        if (panelWidth <= 0 || ladderWidth <= 0 || rightWidth <= 0) {
            if (++pulseFitAttempts < 8) stageLadder.post(this::fitPulseColumns);
            return;
        }
        pulseFitAttempts = 0;
        int overflow = ladderWidth - (panelWidth - rightWidth);
        if (overflow > 0) {
            overflow -= shrinkPulseScroller(tvvooScroller, versionHeader, overflow);
            if (overflow > 0) {
                overflow -= shrinkPulseScroller(signalsScroller, signalsLabelView, overflow);
            }
        }
        tvvooBarsScroll = tvvooScroller != null
                && tvvooScroller.getLayoutParams().width > 0
                && pulseContentWidth(tvvooBars.size())
                        > tvvooScroller.getLayoutParams().width;
        refreshVersionHeader();
        for (SelectorPulseModel.PulseBar item : pulseBars) {
            if (item.focused) scrollPulseBarIntoView(item);
        }
        for (SelectorPulseModel.PulseBar item : tvvooBars) {
            if (item.focused) scrollPulseBarIntoView(item);
        }
    }

    /** Acorta un viewport hasta el encabezado de su columna; devuelve lo recortado. */
    int shrinkPulseScroller(android.widget.HorizontalScrollView scroller, TextView header,
                            int overflow) {
        if (scroller == null || overflow <= 0) return 0;
        int current = scroller.getLayoutParams().width;
        if (current <= 0) current = scroller.getWidth();
        if (current <= 0) return 0;
        int headerWidth = header == null ? 0 : header.getWidth();
        int target = Math.max(headerWidth, current - overflow);
        if (target >= current) return 0;
        ViewGroup.LayoutParams params = scroller.getLayoutParams();
        params.width = target;
        scroller.setLayoutParams(params);
        return current - target;
    }

    /** Pie de la columna y aire a los lados para la marca, que es más ancha que su barra. */
    void padPulseColumn(LinearLayout column) {
        column.setPadding(dp(COLUMN_BLEED_DP), 0, dp(COLUMN_BLEED_DP), dp(PULSE_FOOT_DP));
        column.setClipChildren(false);
        column.setClipToPadding(false);
    }

    /** Entre columnas hay 44 dp a la vista: se descuenta el aire interno de cada una. */
    int columnStart(boolean afterAnother) {
        return afterAnother ? dp(44) - 2 * dp(COLUMN_BLEED_DP) : -dp(COLUMN_BLEED_DP);
    }

    /**
     * El viewport de las barras. Para la columna cuenta solo de la primera a la última barra,
     * como en el mockup; el resto de la última caja sobresale.
     */
    LinearLayout.LayoutParams pulseScrollerParams(int bars) {
        int content = pulseContentWidth(bars);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(content, 0, 1f);
        if (bars > 0) {
            int visible = (bars - 1) * dp(SelectorPulseModel.PULSE_PITCH_DP)
                    + dp(SelectorPulseModel.PULSE_BAR_WIDTH_DP);
            params.setMarginEnd(visible - content);
        }
        return params;
    }

    /** Rótulo de columna de barras sobre la caja de 18,5 dp: línea base del encabezado a 61 dp. */
    LinearLayout.LayoutParams pulseLabelParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(BASE_HEADER_DP - PANEL_BOTTOM_DP) - dp(PULSE_FOOT_DP)
                - pulseBoxHeight()
                - textPaint(AppFonts.medium(this), TYPE_LABEL_SP).getFontMetricsInt().descent;
        return params;
    }

    /** La tiene el foco una barra de alguna columna (para no pisar el grande al cambiar). */
    boolean anyPulseBarFocused() {
        for (SelectorPulseModel.PulseBar item : pulseBars) if (item.focused) return true;
        for (SelectorPulseModel.PulseBar item : tvvooBars) if (item.focused) return true;
        return false;
    }

    /** La barra lleva el foco visual (dentro de su bloque), no solo el foco de Android. */
    boolean isVisuallyFocusedBar(SelectorPulseModel.PulseBar item) {
        return item != null && selectorBlocks != null && selectorBlocks.isFocused(
                item.tvvoo ? SelectorBlocks.Block.TVVOO : SelectorBlocks.Block.SIGNALS,
                item.variant);
    }

    void onPulseBarFocused(SelectorPulseModel.PulseBar item) {
        // Entre bloques el foco de Android queda aparcado en una barra sin pintarla: el grande
        // sigue mostrando lo que suena y no se pide ninguna medición.
        if (!isVisuallyFocusedBar(item)) return;
        showFocusedBarHero(item);
        if (item.tvvoo) {
            focusedVersion = item.position;
            refreshVersionHeader();
        } else {
            requestPulseMeasurement(item);
        }
        scrollPulseBarIntoView(item);
    }

    void onPulseBarUnfocused(SelectorPulseModel.PulseBar item) {
        if (item.tvvoo && !anyTvvooBarFocused()) {
            focusedVersion = -1;
            refreshVersionHeader();
        }
        // Dentro de un bloque de barras, quien recibe el foco pinta el grande; no restaurar
        // al soltar la anterior (parpadearía entre una barra y otra).
        if (selectorBlocks != null && selectorBlocks.mode() == SelectorBlocks.Mode.INSIDE
                && (selectorBlocks.isCurrent(SelectorBlocks.Block.SIGNALS)
                || selectorBlocks.isCurrent(SelectorBlocks.Block.TVVOO))) return;
        if (!anyPulseBarFocused()) restorePlayingHero();
    }

    boolean anyTvvooBarFocused() {
        for (SelectorPulseModel.PulseBar item : tvvooBars) if (item.focused) return true;
        return false;
    }

    /** Abre el menú: pide solo las listas (nada de segmentos) de las señales que no suenan. */
    void startPulseLiveMeasure(String channelKey) {
        ensurePulseChannel(channelKey);
        long now = SystemClock.elapsedRealtime();
        pulseCache.entrySet().removeIf(entry -> {
            SelectorPulseModel.PulseEntry value = entry.getValue();
            long last = Math.max(value.probedAt, value.measuredAt);
            return last > 0 && !DirectPulse.isFresh(last, now);
        });
        pulseSessionBytes.set(0);
        final int session = pulseSession;
        for (ResolvedPlaybackCandidate candidate : sourceCandidates) {
            if (!SelectorPulseModel.isDirectSignal(candidate) || candidate.getSource() == null) continue;
            String variant = candidate.getVariantId();
            URI uri = candidate.getSource().getPlaybackUri();
            String scheme = uri == null ? "" : String.valueOf(uri.getScheme()).toLowerCase(Locale.ROOT);
            if (!scheme.equals("http") && !scheme.equals("https")) continue;
            SelectorPulseModel.PulseEntry cached = pulseEntry(variant);
            if (cached != null && cached.probe != null && DirectPulse.isFresh(cached.probedAt, now)) {
                continue;
            }
            // La que suena no se vuelve a pedir: usa lo que mide el reproductor (OSD), al día.
            if (variant.equals(pulsePlayingVariant) || isCurrentSource(candidate.getSource())) continue;
            if (pulsePending.contains(variant)) continue;
            Map<String, String> headers = new LinkedHashMap<>(candidate.getSource().getRequestHeaders());
            // Conexión propia, sin reutilizar una que el servidor ya cerró.
            headers.put("Connection", "close");
            pulseCache.put(pulseCacheKey(variant), new SelectorPulseModel.PulseEntry(uri, headers));
            pulsePending.add(variant);
            pulseJobs.add(pulseExecutor.submit(() -> {
                HlsStreamValidator.PulseProbe probe = null;
                try {
                    try {
                        probe = new HlsStreamValidator(new TokenHttpClient(4_000, 10_000))
                                .probeLive(uri, headers, new ResolutionContext(15_000L));
                    } catch (java.net.ProtocolException closed) {
                        // Algunos servidores cortan la primera conexión: un reintento.
                        probe = new HlsStreamValidator(new TokenHttpClient(4_000, 10_000))
                                .probeLive(uri, headers, new ResolutionContext(15_000L));
                    }
                } catch (Exception failed) {
                    Log.i("VibeM3U-Pulse", variant + " sin lista: "
                            + failed.getClass().getSimpleName() + " "
                            + SafePlaybackText.detail(String.valueOf(failed.getMessage())));
                }
                final HlsStreamValidator.PulseProbe result = probe;
                mainHandler.post(() -> {
                    if (session != pulseSession) return;
                    pulsePending.remove(variant);
                    SelectorPulseModel.PulseEntry entry = pulseCache.get(pulseCacheKey(variant));
                    if (entry == null) return;
                    entry.probedAt = SystemClock.elapsedRealtime();
                    if (result != null) {
                        entry.probe = result;
                        entry.probeQuality = SelectorPulseModel.pulseProbeQuality(result);
                        entry.bytes += result.bytes;
                        pulseSessionBytes.addAndGet(result.bytes);
                        Log.i("VibeM3U-Pulse", variant + " lista · " + result.bytes
                                + " bytes · " + result.segmentCount + " segmentos");
                    } else {
                        entry.probeQuality = new PublishedDirectBackups.Quality(0, 0, 0f, false, true);
                    }
                    for (SelectorPulseModel.PulseBar item : pulseBars) {
                        if (!item.variant.equals(variant)) continue;
                        item.quality = pulseQualityOf(variant);
                        refreshPulseBars();
                        if (isVisuallyFocusedBar(item)) {
                            showFocusedBarHero(item);
                            requestPulseMeasurement(item);
                        }
                    }
                });
            }));
        }
        mainHandler.removeCallbacks(pulsePlayingTick);
        if (!pulsePlayingVariant.isEmpty()) mainHandler.postDelayed(pulsePlayingTick, 1_000L);
    }

    /**
     * Al enfocar una barra: HEAD al segmento para el bitrate y Range corto para el SPS. Con el
     * búfer por debajo de 8 s no se mide; se reintenta en el siguiente enfoque.
     */
    void requestPulseMeasurement(SelectorPulseModel.PulseBar item) {
        if (item == null || !isSourceSelectorVisible()) return;
        String variant = item.variant;
        if (variant.equals(pulsePlayingVariant) || item.inUse) return;
        if (player == null || player.getTotalBufferedDuration() < PULSE_MIN_BUFFER_MS) return;
        SelectorPulseModel.PulseEntry entry = pulseEntry(variant);
        if (entry == null || entry.probe == null) return;
        long now = SystemClock.elapsedRealtime();
        if (entry.measured != null && DirectPulse.isFresh(entry.measuredAt, now)) return;
        if (pulsePending.contains(variant)) return;
        final int session = pulseSession;
        final URI segment = entry.probe.segmentUri;
        final double seconds = entry.probe.segmentSeconds;
        final Map<String, String> headers = entry.headers;
        pulsePending.add(variant);
        pulseJobs.add(pulseExecutor.submit(() -> {
            HlsStreamValidator.PulseMeasurement measured = null;
            try {
                measured = new HlsStreamValidator(new TokenHttpClient(4_000, 10_000))
                        .measureLiveSegment(segment, seconds, headers, new ResolutionContext(15_000L));
                if (!measured.hasData()) measured = null;
            } catch (Exception failed) {
                Log.i("VibeM3U-Pulse", variant + " sin medición: "
                        + failed.getClass().getSimpleName() + " "
                        + SafePlaybackText.detail(String.valueOf(failed.getMessage())));
            }
            final HlsStreamValidator.PulseMeasurement result = measured;
            mainHandler.post(() -> {
                if (session != pulseSession) return;
                pulsePending.remove(variant);
                SelectorPulseModel.PulseEntry entryNow = pulseCache.get(pulseCacheKey(variant));
                if (entryNow == null || result == null) return;
                entryNow.measured = pulseMeasuredQuality(result);
                entryNow.measuredAt = SystemClock.elapsedRealtime();
                entryNow.bytes += result.bytes;
                pulseSessionBytes.addAndGet(result.bytes);
                Log.i("VibeM3U-Pulse", variant + " medido · " + result.kbps
                        + " kbps · " + result.bytes + " bytes");
                for (SelectorPulseModel.PulseBar bar : pulseBars) {
                    if (!bar.variant.equals(variant)) continue;
                    bar.quality = pulseQualityOf(variant);
                    refreshPulseBars();
                    if (isVisuallyFocusedBar(bar)) showFocusedBarHero(bar);
                }
            });
        }));
    }

    /** Calidad de la señal que suena, medida por el reproductor (lo mismo que muestra el OSD). */
    PublishedDirectBackups.Quality playingQuality() {
        Format video = player == null ? null : player.getVideoFormat();
        if (video == null || video.height <= 0) return null;
        PlaybackDiagnosticsWorker.Snapshot measurements = playbackBitrateMeter == null
                ? PlaybackDiagnosticsWorker.Snapshot.EMPTY : playbackBitrateMeter.snapshot();
        long bitrate = measurements.muxedStream ? measurements.streamBitrate : measurements.videoBitrate;
        return new PublishedDirectBackups.Quality(video.height, (int) Math.max(0L, bitrate / 1000L),
                shownFrameRate(measurements), true, true, playingInterlaced(), playingScanKnown(),
                false, false, video.sampleMimeType);
    }

    void cancelPulseLiveMeasure() {
        pulseSession++;
        mainHandler.removeCallbacks(pulsePlayingTick);
        for (Future<?> job : pulseJobs) job.cancel(true);
        pulseJobs.clear();
        pulsePending.clear();
    }

    /** Una barra directa de la pieza (paso 2) y su marca debajo de la base. */
    View pulseBar(int position, String variant, boolean inUse) {
        return pulseBarView(position, variant, inUse, false,
                SelectorPulseModel.pulseNumber(position), null, false, 0);
    }

    /** Una versión de TvVoo de la misma pieza: sin bitrate, alto por resolución. */
    View tvvooBar(int position, ResolvedPlaybackCandidate candidate, boolean inUse, boolean pending) {
        return pulseBarView(position, candidate.getVariantId(), inUse, true,
                SelectorPulseModel.pulseCountryMark(
                        TvVooStreamResolver.groupCode(candidate.getVariantId())),
                candidate, pending, tvvooHeightOf(candidate));
    }

    /** Alto medido de una versión; si no viene en el candidato, de su calidad («1080p · …»). */
    int tvvooHeightOf(ResolvedPlaybackCandidate candidate) {
        if (candidate == null) return 0;
        if (candidate.getQualityHeight() > 0) return candidate.getQualityHeight();
        return parseLeadingHeight(candidate.getQuality());
    }

    static int parseLeadingHeight(String quality) {
        if (quality == null) return 0;
        int index = 0;
        while (index < quality.length() && Character.isDigit(quality.charAt(index))) index++;
        if (index == 0 || index >= quality.length() || quality.charAt(index) != 'p') return 0;
        try {
            return Integer.parseInt(quality.substring(0, index));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    /**
     * Caja fija de 9 dp × alto de la pieza: la barra nace a 35 dp del borde (su base queda a
     * 12,5 dp del borde inferior de la caja) y la marca va en capas bajo la base, centrada en
     * la barra, con su línea base a 24 dp. Nada de lo que haga la marca corre a las vecinas.
     */
    View pulseBarView(int position, String variant, boolean inUse, boolean tvvoo, String mark,
                      ResolvedPlaybackCandidate candidate, boolean pending, int tvvooHeight) {
        View bar = new View(this);
        android.graphics.drawable.GradientDrawable shape =
                new android.graphics.drawable.GradientDrawable();
        shape.setCornerRadius(0);
        bar.setBackground(shape);
        TextView tag = new TextView(this);
        tag.setText(mark);
        tag.setTextSize(TypedValue.COMPLEX_UNIT_SP, PULSE_MARK_SP);
        tag.setTypeface(AppFonts.medium(this));
        tag.setLetterSpacing(0.04f);
        tag.setTextColor(0xFFFFFFFF);
        tag.setFontFeatureSettings("tnum");
        tag.setIncludeFontPadding(false);
        tag.setSingleLine(true);
        tag.setShadowLayer(dp(3), 0, dp(1), 0x73000000);
        tag.setVisibility(View.INVISIBLE);
        SelectorPulseModel.PulseBar item = tvvoo
                ? new SelectorPulseModel.PulseBar(position, variant, inUse, bar, tag, shape,
                        true, mark, candidate, pending)
                : new SelectorPulseModel.PulseBar(position, variant, inUse, bar, tag, shape);
        item.tvvooHeight = tvvooHeight;
        if (tvvoo) {
            tvvooBars.add(item);
        } else {
            item.quality = pulseQualityOf(variant);
            if (inUse) pulsePlayingVariant = variant;
            pulseBars.add(item);
        }
        FrameLayout box = new FrameLayout(this);
        box.setFocusable(true);
        box.setFocusableInTouchMode(true);
        box.setClipChildren(false);
        box.setClipToPadding(false);
        FrameLayout.LayoutParams barParams = new FrameLayout.LayoutParams(
                dp(SelectorPulseModel.PULSE_BAR_WIDTH_DP),
                dp(SelectorPulseModel.PULSE_UNMEASURED_HEIGHT_DP),
                Gravity.BOTTOM | Gravity.START);
        barParams.bottomMargin = dp(PULSE_BASE_TO_MARK_DP + PULSE_MARK_DESCENT_DP);
        box.addView(bar, barParams);
        FrameLayout.LayoutParams tagParams = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        // Centro de la caja (4,5 dp) corrido a la izquierda hasta el centro de la barra (0,75 dp).
        int markOffset = dp((SelectorPulseModel.PULSE_PITCH_DP
                - SelectorPulseModel.PULSE_BAR_WIDTH_DP) / 2f);
        tagParams.leftMargin = -markOffset;
        tagParams.bottomMargin = dp(PULSE_MARK_DESCENT_DP)
                - tag.getPaint().getFontMetricsInt().descent;
        box.addView(tag, tagParams);
        box.setTag(R.id.source_selector_options, (View.OnFocusChangeListener) (view, focused) -> {
            item.focused = focused;
            refreshSelectorVisuals();
            if (focused) onPulseBarFocused(item); else onPulseBarUnfocused(item);
        });
        return box;
    }

    /** El número grande pasa a la versión con foco: solo lo que se sabe de ella. */
    void showFocusedBarHero(SelectorPulseModel.PulseBar item) {
        if (item == null) return;
        if (item.tvvoo) {
            showTvvooBarHero(item);
            return;
        }
        PublishedDirectBackups.Quality quality = item.quality;
        if (quality != null && quality.ok) {
            if (quality.height > 0) {
                List<String> parts = new ArrayList<>();
                if (quality.kbps > 0) parts.add(formatBitrate(quality.kbps * 1000L));
                if (quality.fps > 0) {
                    parts.add(SelectorLabels.fpsText(quality.fps, quality.interlaced) + " fps");
                }
                Boolean scan = quality.scanKnown
                        ? Boolean.valueOf(quality.interlaced) : null;
                applyHeroMeta(parts, scan);
                sourceSelectorTitle.setText(
                        SelectorLabels.scanLabel(quality.height, quality.interlaced));
            } else if (quality.kbps > 0) {
                List<String> parts = new ArrayList<>();
                if (quality.fps > 0) parts.add(SelectorLabels.fpsText(quality.fps, false) + " fps");
                applyHeroMeta(parts, null);
                sourceSelectorTitle.setText(formatBitrate(quality.kbps * 1000L));
            } else {
                setHeroText(R.string.source_selector_version_no_data);
            }
            return;
        }
        if (quality != null) {
            setHeroText(R.string.source_selector_version_no_signal);
            return;
        }
        setHeroText(pulsePending.contains(item.variant)
                ? R.string.source_selector_version_testing
                : R.string.source_selector_version_no_data);
    }

    /** TvVoo en el grande: resolución y fps si se conocen; nunca bitrate ni barrido inventados. */
    void showTvvooBarHero(SelectorPulseModel.PulseBar item) {
        ResolvedPlaybackCandidate candidate = item.candidate;
        boolean available = candidate != null && candidate.isAvailable();
        if (item.pending && !available) {
            setHeroText(R.string.source_selector_version_testing);
            return;
        }
        if (!available) {
            setHeroText(R.string.source_selector_version_no_signal);
            return;
        }
        int height = item.tvvooHeight;
        String quality = candidate.getQuality() == null ? "" : candidate.getQuality().trim();
        List<String> parts = new ArrayList<>();
        int split = quality.indexOf(" \u00b7 ");
        if (split > 0) {
            String rest = quality.substring(split + 3).trim();
            if (rest.contains("fps")) parts.add(rest);
        }
        if (height <= 0) {
            setHeroText(R.string.source_selector_version_no_data);
            return;
        }
        sourceSelectorTitle.setText(height + "p");
        applyHeroMeta(parts, null);
    }

    void setHeroText(int stringRes) {
        sourceSelectorTitle.setText(getString(stringRes));
        applyHeroMeta(java.util.Collections.emptyList(), null);
    }

    /** «Respaldo 1  1080p»: el detalle va en la misma línea, más chico y tenue. */
    CharSequence inlineTitle(String name, String detail) {
        if (AppStrings.isBlank(detail)) return name;
        SpannableString text = new SpannableString(name + "  " + detail);
        text.setSpan(new ForegroundColorSpan(0x66FFFFFF), name.length(), text.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new android.text.style.RelativeSizeSpan(0.8f), name.length(), text.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /**
     * Velo del selector (rediseño aprobado, paso 1): dos degradados de pantalla completa en
     * `#020509` —horizontal (0→72 %, .35→42 %, .65→10 %, 1→0) y vertical (0→38 %, .30→28 %,
     * .50→58 %, .62→86 %, .72→100 %, 1→100 %)—, el mismo dibujo del mockup. Va en una sola
     * vista sin fondo propio; el video asoma donde el velo se abre.
     */
    void applyMinimalSelectorShade() {
        View shade = findViewById(R.id.source_selector_shade);
        if (shade == null) return;
        android.graphics.drawable.GradientDrawable horizontal =
                new android.graphics.drawable.GradientDrawable();
        horizontal.setOrientation(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT);
        horizontal.setColors(new int[]{0xB8020509, 0x6B020509, 0x1A020509, 0x00020509},
                new float[]{0f, 0.35f, 0.65f, 1f});
        android.graphics.drawable.GradientDrawable vertical =
                new android.graphics.drawable.GradientDrawable();
        vertical.setOrientation(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM);
        vertical.setColors(new int[]{0x61020509, 0x47020509, 0x94020509, 0xDB020509,
                0xFF020509, 0xFF020509},
                new float[]{0f, 0.30f, 0.50f, 0.62f, 0.72f, 1f});
        shade.setBackground(new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{horizontal, vertical}));
    }

    /**
     * Foco, clic y metadatos de bloque de una opción del selector (paso 3): bloque, id estable
     * (el {@code variantId} de la candidata o la clave de la calidad), si está en uso y tipo.
     */
    void registerMinimalItem(View item, SelectorBlocks.Block block, String itemId,
                             boolean inUse, int kind, Runnable click) {
        final int viewIndex = sourceCandidateViews.size();
        final View.OnFocusChangeListener visual =
                (View.OnFocusChangeListener) item.getTag(R.id.source_selector_options);
        item.setOnFocusChangeListener((view, focused) -> {
            if (visual != null) visual.onFocusChange(view, focused);
            if (focused) {
                sourceCandidateFocusIndex = viewIndex;
                sourceSelectorCloseFocused = false;
            }
        });
        item.setOnClickListener(view -> click.run());
        sourceCandidateViews.add(item);
        selectorItemBlocks.add(block);
        selectorItemIds.add(itemId);
        selectorItemInUse.add(inUse);
        selectorItemKinds.add(kind);
    }

    int sourceSelectorPanelWidth() {
        View panel = findViewById(R.id.source_selector_panel);
        int width = panel == null ? 0 : panel.getWidth();
        if (width <= 0 && panel != null) width = panel.getLayoutParams().width;
        if (width <= 0) width = getResources().getDisplayMetrics().widthPixels - dp(64);
        return width - (panel == null ? 0 : panel.getPaddingLeft() + panel.getPaddingRight());
    }

    /** Ancho de cada tramo: 112 dp, o menos si son muchos para el 60 % del ancho. */
    int stageSegmentWidth(int count) {
        int max = Math.round(sourceSelectorPanelWidth() * STAGE_LADDER_MAX_FRACTION);
        return Math.max(dp(48), Math.min(dp(STAGE_SEGMENT_DP), max / Math.max(1, count)));
    }

    /** Contenedores del escenario, armados por {@link #minimalStage}. */
    LinearLayout stageLadder;
    LinearLayout stageInline;
    LinearLayout stageActions;
    LinearLayout stageRight;
    LinearLayout stageBottom;
    /** Línea técnica del render actual, para no duplicarla. */
    TextView stageTechView;

    /**
     * Escenario: arriba la escala y, a la derecha, las acciones. Abajo, la señal en línea con todo
     * el ancho (hasta 9 versiones TvVoo); la línea técnica va bajo las acciones con
     * {@link #attachStageTech}. Las opciones se agregan después con {@link #stageAdd}. Si la
     * escala lleva encabezado de bloque (su línea base a 61 dp), va sobre ella.
     */
    void minimalStage(String inlineLabel, String ladderHeader) {
        if (!AppStrings.isBlank(ladderHeader)) {
            ladderLabelView = minimalSectionLabel(ladderHeader);
        }
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.BOTTOM);
        stageLadder = new LinearLayout(this);
        stageLadder.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout ladderColumn = new LinearLayout(this);
        ladderColumn.setOrientation(LinearLayout.VERTICAL);
        if (ladderLabelView != null) ladderColumn.addView(ladderLabelView, screensLabelParams());
        ladderColumn.addView(stageLadder, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        top.addView(ladderColumn, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        stageRight = new LinearLayout(this);
        stageRight.setOrientation(LinearLayout.VERTICAL);
        stageRight.setGravity(Gravity.END);
        // La técnica comparte línea base con los subtítulos (24 dp).
        stageRight.setPadding(0, 0, 0,
                bottomPadding(textPaint(AppFonts.regular(this), TYPE_TECH_SP)));
        stageRight.setClipChildren(false);
        stageActions = new LinearLayout(this);
        stageActions.setOrientation(LinearLayout.HORIZONTAL);
        stageActions.setGravity(Gravity.BOTTOM);
        stageActions.setClipChildren(false);
        stageRight.addView(stageActions, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        top.addView(stageRight, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        sourceSelectorOptions.addView(top, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // Arriba, no centrado. Sin recorte a los hijos: la marca de la primera barra puede
        // salir hacia la izquierda (paso 3).
        stageBottom = new LinearLayout(this);
        stageBottom.setOrientation(LinearLayout.HORIZONTAL);
        stageBottom.setGravity(Gravity.TOP);
        stageBottom.setClipChildren(false);
        stageInline = new LinearLayout(this);
        stageInline.setOrientation(LinearLayout.HORIZONTAL);
        stageInline.setGravity(Gravity.TOP);
        stageInline.setClipChildren(false);
        if (!AppStrings.isBlank(inlineLabel)) {
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            labelParams.setMarginEnd(dp(17));
            labelParams.topMargin = dp(2.5f);
            inlineLabelView = minimalSectionLabel(inlineLabel);
            stageInline.addView(inlineLabelView, labelParams);
        }
        stageBottom.addView(stageInline, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout.LayoutParams bottomParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        bottomParams.topMargin = dp(15);
        sourceSelectorOptions.addView(stageBottom, bottomParams);
    }

    /** Una opción en la escala ({@code ladder}, a 19 dp de la anterior) o en la línea de abajo. */
    void stageAdd(View item, boolean ladder, int width) {
        if (ladder) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (stageLadder.getChildCount() > 0) params.setMarginStart(dp(19));
            stageLadder.addView(item, params);
        } else {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            // El rótulo «SEÑAL» es el primer hijo: la primera opción no lleva margen extra.
            boolean first = stageInline.getChildCount() == 0
                    || (stageInline.getChildCount() == 1 && stageInline.getChildAt(0) instanceof TextView);
            if (!first) params.setMarginStart(dp(17));
            stageInline.addView(item, params);
        }
    }

    /**
     * Respaldo directo que el usuario eligió a mano y que está sonando, o null. Si la falla lo
     * pasó sola a respaldo, la preferencia de fuente no calza y el botón no aparece.
     */
    Channel manualDirectBackup(Channel channel) {
        if (channel == null || currentPlaybackSource == null) return null;
        if (!AppStrings.isBlank(currentPlaybackSource.getVariantId())) return null;
        if (!tvvooBackupActive || playbackPreferences == null) return null;
        String rowKey = PublishedPlaybackCatalog.editorRowKey(channel);
        if (rowKey == null || !rowKey.startsWith("m3u:") || TvVooBackup.isPromoted(channel)) return null;
        List<URI> backups = TvVooBackup.directBackupsOf(channel);
        if (directBackupIndex < 0 || directBackupIndex >= backups.size()) return null;
        if (!PlaybackPreferences.directBackupChoice(backups.get(directBackupIndex))
                .equals(playbackPreferences.getSourceChoice(channel))) return null;
        return TvVooBackup.directResolutionChannel(channel, directBackupIndex);
    }

    /** «Promover a principal» y luego «Ocultar en esta TV · Papelera»: un bloque por acción. */
    void minimalActions(int line) {
        Channel channel = playbackChannel;
        if (channel == null || stageActions == null || stageRight == null) return;
        Channel manualBackup = manualDirectBackup(channel);
        if (manualBackup != null) {
            View promote = minimalOption(getString(R.string.source_selector_promote), false, false,
                    false, TYPE_ACTION_SP, true);
            View trashBackup = minimalOption(getString(R.string.source_selector_trash_backup), false, false,
                    true, TYPE_ACTION_SP, true);
            LinearLayout promoteRow = new LinearLayout(this);
            promoteRow.setOrientation(LinearLayout.HORIZONTAL);
            promoteRow.setGravity(Gravity.END);
            LinearLayout.LayoutParams promoteParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            promoteRow.addView(promote, promoteParams);
            LinearLayout.LayoutParams trashParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            trashParams.setMarginStart(dp(17));
            promoteRow.addView(trashBackup, trashParams);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.gravity = Gravity.END;
            params.bottomMargin = dp(8);
            stageRight.addView(promoteRow, 0, params);
            Runnable click = () -> confirmPromoteMain(channel, manualBackup);
            sourceActionRunnables.add(click);
            registerMinimalItem(promote, SelectorBlocks.Block.PROMOTE,
                    SelectorBlocks.Block.PROMOTE.name(), false, SELECTOR_ITEM_OPTION, click);
            Runnable trashClick = () -> confirmTrashBackup(channel, manualBackup);
            sourceActionRunnables.add(trashClick);
            registerMinimalItem(trashBackup, SelectorBlocks.Block.TRASH_BACKUP,
                    SelectorBlocks.Block.TRASH_BACKUP.name(), false, SELECTOR_ITEM_OPTION, trashClick);
        }
        List<View> items = new ArrayList<>();
        List<Runnable> clicks = new ArrayList<>();
        List<SelectorBlocks.Block> blocks = new ArrayList<>();
        items.add(minimalOption(getString(R.string.channel_hide_title), false, false, false, TYPE_ACTION_SP, true));
        clicks.add(() -> hideChannelOnThisTv(channel));
        blocks.add(SelectorBlocks.Block.HIDE);
        items.add(minimalOption(getString(R.string.source_selector_trash_short), false, false, true, TYPE_ACTION_SP, true));
        clicks.add(() -> confirmTrashChannel(channel));
        blocks.add(SelectorBlocks.Block.TRASH);
        for (int index = 0; index < items.size(); index++) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (index > 0) params.setMarginStart(dp(17));
            stageActions.addView(items.get(index), params);
            sourceActionRunnables.add(clicks.get(index));
            registerMinimalItem(items.get(index), blocks.get(index), blocks.get(index).name(),
                    false, SELECTOR_ITEM_OPTION, clicks.get(index));
        }
    }

    /** Línea técnica bajo las acciones: la misma del OSD ({@link #techLine}), sin punto. */
    TextView minimalTech() {
        String line = techLine();
        if (line.isEmpty()) return null;
        TextView meta = new TextView(this);
        meta.setText(line);
        meta.setTextSize(TypedValue.COMPLEX_UNIT_SP, TYPE_TECH_SP);
        meta.setTextColor(0x9EFFFFFF);
        meta.setFontFeatureSettings("tnum");
        meta.setIncludeFontPadding(false);
        meta.setSingleLine(true);
        meta.setShadowLayer(dp(3), 0, dp(1), 0x73000000);
        return meta;
    }

    /** Actualización en vivo de la línea técnica mientras el selector está abierto. */
    @Override
    void updateStageTechLine(String line) {
        if (!isSourceSelectorVisible()) return;
        refreshPlayingHeroLive();
        if (stageTechView == null || stageTechView.getParent() != stageRight) {
            attachStageTech();
            return;
        }
        setTextIfChanged(stageTechView, line == null ? "" : line);
    }

    /**
     * El grande sigue a lo que suena aunque el selector se haya abierto antes del primer cuadro.
     * No toca el aviso de consulta ni los datos de una barra con foco.
     */
    void refreshPlayingHeroLive() {
        if (sourceCandidateTask != null || selectorBlocks == null || playbackOptions.isEmpty()) return;
        if (AppStrings.isBlank(minimalHeroQuality())) return;
        if (selectorBlocks.mode() == SelectorBlocks.Mode.INSIDE
                && (selectorBlocks.isCurrent(SelectorBlocks.Block.SIGNALS)
                || selectorBlocks.isCurrent(SelectorBlocks.Block.TVVOO))) return;
        restorePlayingHero();
    }

    /**
     * La línea técnica va a la derecha, bajo las acciones (línea base a 48 dp) y sobre la misma
     * línea base que los subtítulos (24 dp).
     */
    void attachStageTech() {
        if (stageRight == null) return;
        if (stageTechView != null && stageTechView.getParent() == stageRight) return;
        TextView tech = minimalTech();
        if (tech == null) return;
        tech.setGravity(Gravity.END);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.gravity = Gravity.END;
        params.topMargin = baselineGap(textPaint(AppFonts.regular(this), TYPE_ACTION_SP),
                tech.getPaint(), BASE_ACTIONS_DP - BASE_BOTTOM_DP);
        stageRight.addView(tech, params);
        stageTechView = tech;
    }

    /** La calidad que se está viendo («720p»), o vacío si el video aún no informa su alto. */
    String minimalHeroQuality() {
        Format video = player == null ? null : player.getVideoFormat();
        return video != null && video.height > 0 ? SelectorLabels.scanLabel(video.height, playingInterlaced()) : "";
    }

    /** Vista «PROGRESSIVE»/«INTERLACED» junto a la calidad grande (sin recuadro). */
    TextView sourceSelectorScan;

    TextView heroScanView() {
        if (sourceSelectorScan == null) sourceSelectorScan = findViewById(R.id.source_selector_scan);
        return sourceSelectorScan;
    }

    void hideHeroScan() {
        TextView scan = heroScanView();
        if (scan != null) scan.setVisibility(View.GONE);
    }

    /**
     * Junto a la calidad grande: «3.4 Mbps · 60 fps» (12 sp, a 11 dp) y, a otros 11 dp, el
     * barrido en 6,5 sp sin recuadro, solo si se conoce ({@code scanInterlaced} null: se oculta,
     * nunca se inventa).
     */
    void applyHeroMeta(List<String> parts, Boolean scanInterlaced) {
        setTextIfChanged(sourceSelectorStatus, TextUtils.join(" · ", parts));
        ViewGroup.LayoutParams statusParams = sourceSelectorStatus.getLayoutParams();
        int marginStart = parts.isEmpty() ? 0 : dp(11);
        if (statusParams instanceof LinearLayout.LayoutParams
                && ((LinearLayout.LayoutParams) statusParams).getMarginStart() != marginStart) {
            ((LinearLayout.LayoutParams) statusParams).setMarginStart(marginStart);
            sourceSelectorStatus.setLayoutParams(statusParams);
        }
        TextView scan = heroScanView();
        if (scan != null) {
            if (scanInterlaced != null) {
                scan.setText(getString(scanInterlaced
                        ? R.string.source_selector_interlaced : R.string.source_selector_progressive));
                scan.setVisibility(View.VISIBLE);
            } else {
                scan.setVisibility(View.GONE);
            }
        }
    }

    /** Lo que suena, junto a la calidad grande (meta y barrido del SPS si se pudo leer). */
    void updateHeroMeta() {
        PublishedDirectBackups.Quality quality = playingQuality();
        List<String> parts = new ArrayList<>();
        if (quality != null && quality.kbps > 0) parts.add(formatBitrate(quality.kbps * 1000L));
        if (quality != null && quality.fps > 0) {
            parts.add(SelectorLabels.fpsText(quality.fps, quality.interlaced) + " fps");
        }
        applyHeroMeta(parts, playingScanKnown() ? Boolean.valueOf(playingInterlaced()) : null);
    }

    /** Al salir de las barras, el grande vuelve a lo que está sonando. */
    void restorePlayingHero() {
        String hero = minimalHeroQuality();
        setTextIfChanged(sourceSelectorTitle, !AppStrings.isBlank(hero)
                ? hero : minimalHeroFallbackTitle);
        updateHeroMeta();
    }

    /** Título de una calidad de la señal que suena («1080p»). */
    String screenTitle(PlaybackOption option) {
        return SelectorLabels.qualityTitle(option);
    }

    Format interlacedFormat;
    boolean interlacedValue;
    boolean scanKnownValue;

    /** Se pudo leer el SPS H.264 de la que suena (si no, no se muestra la etiqueta). */
    boolean playingScanKnown() {
        playingInterlaced();
        return scanKnownValue;
    }

    /** Lee el SPS H.264 del video que suena (initializationData del Format): entrelazado o no. */
    @Override
    boolean playingInterlaced() {
        Format video = player == null ? null : player.getVideoFormat();
        if (video == null) return false;
        if (video != interlacedFormat) {
            interlacedFormat = video;
            interlacedValue = false;
            scanKnownValue = false;
            for (byte[] data : video.initializationData) {
                VideoSampleInfo info = VideoSampleInfo.probe(data);
                if (info != null) {
                    interlacedValue = info.interlaced;
                    scanKnownValue = "h264".equals(info.codec);
                    break;
                }
            }
        }
        return interlacedValue;
    }

    /** «036 · ESPN 2»: se antepone la sección en la etiqueta («CALIDAD · 036 · ESPN 2»). */
    String minimalChannelLabel = "";

    void setMinimalEyebrow(String section) {
        sourceSelectorChannel.setText(AppStrings.isBlank(minimalChannelLabel)
                ? section : section + " · " + minimalChannelLabel);
    }

    /** Texto junto a la calidad grande (avisos de carga o de error); sin punto verde. */
    void setMinimalStatus(CharSequence text, boolean live) {
        sourceSelectorStatus.setText(text);
        ViewGroup.LayoutParams statusParams = sourceSelectorStatus.getLayoutParams();
        if (statusParams instanceof LinearLayout.LayoutParams) {
            ((LinearLayout.LayoutParams) statusParams).setMarginStart(
                    TextUtils.isEmpty(text) ? 0 : dp(11));
            sourceSelectorStatus.setLayoutParams(statusParams);
        }
        hideHeroScan();
    }
    /**
     * Versiones TvVoo con el mismo nombre de canal («SKY SPORTS MAIN EVENT», «… HD»): se
     * muestra solo lo que las distingue («Estándar», «HD»). Otros nombres quedan iguales.
     */
    List<String> shortVersionNames(List<String> names) {
        List<String> result = new ArrayList<>(names);
        if (names.size() < 2) return result;
        String[] first = names.get(0).trim().split("\\s+");
        int common = first.length;
        for (String name : names) {
            String[] words = name.trim().split("\\s+");
            int same = 0;
            while (same < Math.min(common, words.length) && words[same].equalsIgnoreCase(first[same])) same++;
            common = same;
        }
        if (common < 2) return result;
        for (int index = 0; index < names.size(); index++) {
            String[] words = names.get(index).trim().split("\\s+");
            String rest = String.join(" ", java.util.Arrays.copyOfRange(words, Math.min(common, words.length), words.length));
            result.set(index, rest.isEmpty() ? getString(R.string.source_selector_version_standard) : rest);
        }
        return result;
    }

    /**
     * Render final: la escala (calidades; si no hay, las señales o versiones), la señal o
     * versión en línea debajo, las acciones y, al final, la línea técnica. Las vistas se registran
     * en el orden de playbackOptions: selectFocusedSource usa ese mismo índice.
     */
    void renderMinimalOptions(String fallbackStatus) {
        beginMinimalSelector();
        ensurePulseChannel(playbackChannel == null ? ""
                : PlaybackPreferences.channelIdentity(playbackChannel));
        List<String> sourceNames = new ArrayList<>();
        int qualityCount = 0;
        for (PlaybackOption option : playbackOptions) {
            if (option.sourceCandidate != null) sourceNames.add(option.label);
            else qualityCount++;
        }
        boolean hasSources = !sourceNames.isEmpty();
        boolean hasQualities = qualityCount > 0;
        boolean versions = sourceSelectorFixedHint;
        if (versions && hasSources) {
            providerMode = true;
            renderMinimalScreens(false, sourceNames.size());
            return;
        }
        String sourceLabel = getString(versions ? R.string.source_selector_section_versions
                : R.string.source_selector_section_signal);
        // Pulso: solo señales directas (principal + respaldos), no versiones de un proveedor.
        boolean pulse = !versions && sourceNames.size() >= 2;
        pulseBars.clear();
        int sourceIndex = 0;
        for (PlaybackOption option : playbackOptions) {
            if (option.sourceCandidate == null) continue;
            pulse &= SelectorPulseModel.isDirectSignal(option.sourceCandidate);
            sourceIndex++;
        }
        boolean sourcesInLadder = !hasQualities && !pulse;
        List<String> shortNames = versions ? shortVersionNames(sourceNames) : sourceNames;
        if (hasQualities && (!hasSources || pulse)) {
            renderMinimalScreens(pulse, sourceNames.size());
            return;
        }
        minimalStage(hasSources && !sourcesInLadder ? sourceLabel : "",
                sourcesInLadder ? sourceLabel
                        : hasQualities ? getString(R.string.source_selector_quality_title) : null);
        LinearLayout pulseRow = null;
        if (pulse) {
            stageInline.setGravity(Gravity.BOTTOM);
            // Las marcas comparten línea base con los subtítulos (24 dp): mismo relleno que
            // en las columnas de barras del modo pantallas.
            stageInline.setPadding(0, 0, 0, dp(PULSE_FOOT_DP));
            pulseRow = newPulseRow();
            // Ya medida la fila, las barras se ajustan a su alto (ver refreshPulseBars).
            pulseRow.post(this::refreshPulseBars);
            inlinePulseScroller = pulseScroller(pulseRow);
            stageInline.addView(inlinePulseScroller, new LinearLayout.LayoutParams(
                    pulseContentWidth(sourceNames.size()), pulseBoxHeight()));
            stageInline.post(this::fitInlinePulseScroller);
        }
        int segment = stageSegmentWidth(sourcesInLadder ? sourceNames.size() : qualityCount);
        int actionsLine = hasSources && hasQualities ? 2 : 1;
        String inUseSource = "";
        int sourcePosition = 0;
        // Modo sin barras (paso 3): las opciones son un solo bloque, en el orden en que se
        // ven —primero la fila de arriba (calidades), después la de abajo (versiones)—, y el
        // pulso en línea es el bloque Señales.
        List<String> ladderIds = new ArrayList<>();
        List<String> inlineIds = new ArrayList<>();
        // Ids de calidad únicos por alto + bitrate (con sufijo si aún se repiten), alineados
        // con playbackOptions: las dos 1080 de Mega no comparten id y el foco puede pasar entre ellas.
        List<String> qualityIds = SelectorLabels.qualityItemIds(playbackOptions);
        if (pulse) inlineLabelBlock = SelectorBlocks.Block.SIGNALS;
        for (int index = 0; index < playbackOptions.size(); index++) {
            final int optionIndex = index;
            PlaybackOption option = playbackOptions.get(index);
            View view;
            boolean ladder;
            if (option.sourceCandidate != null && pulse) {
                final int position = sourcePosition;
                if (option.selected) inUseSource = shortNames.get(sourcePosition);
                sourcePosition++;
                view = pulseBar(position, option.sourceCandidate.getVariantId(), option.selected);
                LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                        dp(SelectorPulseModel.PULSE_PITCH_DP),
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                pulseRow.addView(view, barParams);
                registerMinimalItem(view, SelectorBlocks.Block.SIGNALS,
                        option.sourceCandidate.getVariantId(), option.selected,
                        SELECTOR_ITEM_BAR, () -> selectPlaybackOption(optionIndex));
                continue;
            }
            if (option.sourceCandidate != null) {
                String shortName = shortNames.get(sourcePosition++);
                ResolvedPlaybackCandidate candidate = option.sourceCandidate;
                String subtitle = !candidate.isAvailable() ? getString(R.string.source_selector_no_signal_short)
                        : !AppStrings.isBlank(candidate.getQuality()) ? candidate.getQuality()
                        : candidate.isPreferred() ? getString(R.string.source_selector_principal_short) : "";
                ladder = sourcesInLadder;
                view = ladder
                        ? minimalSegment(shortName, subtitle, option.selected, !candidate.isAvailable(), segment)
                        : minimalOption(inlineTitle(shortName, subtitle), option.selected,
                                !candidate.isAvailable(), false, TYPE_INLINE_SP, false);
                if (option.selected) inUseSource = shortName;
                (ladder ? ladderIds : inlineIds).add(candidate.getVariantId());
                stageAdd(view, ladder, segment);
                registerMinimalItem(view, SelectorBlocks.Block.OPTIONS, candidate.getVariantId(),
                        option.selected, ladder ? SELECTOR_ITEM_SEGMENT : SELECTOR_ITEM_OPTION,
                        () -> selectPlaybackOption(optionIndex));
            } else {
                ladder = true;
                view = minimalSegment(SelectorLabels.qualityTitle(option),
                        option.automatic ? getString(R.string.source_selector_screens_auto_detail)
                                : SelectorLabels.qualitySubtitle(option),
                        option.selected, false, segment);
                ladderIds.add(qualityIds.get(index));
                stageAdd(view, ladder, segment);
                registerMinimalItem(view, SelectorBlocks.Block.OPTIONS, qualityIds.get(index),
                        option.selected, SELECTOR_ITEM_SEGMENT,
                        () -> selectPlaybackOption(optionIndex));
            }
        }
        if (pulse) {
            for (SelectorPulseModel.PulseBar item : pulseBars) item.scroller = inlinePulseScroller;
            refreshPulseBars();
            Channel pulseChannel = playbackChannel;
            startPulseLiveMeasure(pulseChannel == null ? "" : PlaybackPreferences.channelIdentity(pulseChannel));
        }
        String section = hasSources && hasQualities ? getString(R.string.source_selector_title)
                : hasQualities ? getString(R.string.source_selector_quality_title) : sourceLabel;
        setMinimalEyebrow(section);
        minimalHeroFallbackTitle = !AppStrings.isBlank(inUseSource) ? inUseSource : section;
        String hero = minimalHeroQuality();
        sourceSelectorTitle.setText(!AppStrings.isBlank(hero) ? hero
                : !AppStrings.isBlank(inUseSource) ? inUseSource : section);
        boolean anyOption = hasSources || hasQualities;
        if (anyOption) {
            updateHeroMeta();
        } else {
            // Sin opciones no hay hero que mostrar: se limpia el título para que el aviso no se encime.
            sourceSelectorTitle.setText("");
            setMinimalStatus(fallbackStatus, false);
        }
        // Sin opciones en la línea de abajo, su hueco (15 dp) no debe correr los subtítulos
        // de la línea base de 24 dp.
        if (!(hasSources && !sourcesInLadder)) stageBottom.setVisibility(View.GONE);
        minimalActions(actionsLine);
        attachStageTech();
        fitSourceSelectorList(sourceCandidateViews.size());
        List<SelectorBlocks.BlockDef> defs = new ArrayList<>();
        if (pulse) {
            defs.add(SelectorBlocks.BlockDef.options(SelectorBlocks.Block.SIGNALS,
                    itemIdsOf(SelectorBlocks.Block.SIGNALS),
                    inUseItemOf(SelectorBlocks.Block.SIGNALS)));
        } else {
            List<String> ids = new ArrayList<>(ladderIds);
            ids.addAll(inlineIds);
            defs.add(SelectorBlocks.BlockDef.options(SelectorBlocks.Block.OPTIONS, ids,
                    inUseItemOf(SelectorBlocks.Block.OPTIONS)));
        }
        addActionDefs(defs);
        installSelectorBlocks(defs);
    }

    // Pantallas (nombre histórico del modo con calidades + señales): las calidades van como
    // fila de texto (valor a 37 dp y subtítulo a 24, a 19 dp entre opciones; rediseño aprobado,
    // paso 1. Antes eran contornos anidados, 0.6.54). Señales y TvVoo van en barras finas
    // (paso 2). Cada grupo con su rótulo, a 44 dp entre columnas.
    // Paso 3: ◀ ▶ viaja y da la vuelta entre los bloques Calidad, Señales y TvVoo; OK entra
    // y dentro de cada bloque ◀ ▶ recorre sus versiones en el orden en que se ven.

    void renderMinimalScreens(boolean pulse, int sourceCount) {
        ensurePulseChannel(playbackChannel == null ? ""
                : PlaybackPreferences.channelIdentity(playbackChannel));
        minimalStage("", null);
        stageBottom.setVisibility(View.GONE);
        pulseBars.clear();
        tvvooBars.clear();
        // Proveedores (0.6.60, mockup «B3» aprobado): señales directas y versiones de TvVoo
        // van en la misma pieza de barras finas (paso 2); TvVoo, sin bitrate.
        int directCount = 0;
        int versionCount = 0;
        for (PlaybackOption option : playbackOptions) {
            if (option.sourceCandidate == null) continue;
            if (!providerMode || SelectorPulseModel.isDirectSignal(option.sourceCandidate)) {
                directCount++;
            } else {
                versionCount++;
            }
        }
        boolean bars = providerMode ? directCount > 0 : pulse;
        Format video = player == null ? null : player.getVideoFormat();
        int playingHeight = video == null ? 0 : video.height;
        boolean automatic = false;
        for (PlaybackOption option : playbackOptions) {
            if (option.automatic && option.selected) automatic = true;
        }
        // En uso: la fija elegida o, con «Auto», la de alto más cercano al que suena.
        int inUseQuality = -1;
        int bestGap = Integer.MAX_VALUE;
        for (int index = 0; index < playbackOptions.size(); index++) {
            PlaybackOption option = playbackOptions.get(index);
            if (option.quality == null) continue;
            if (!automatic && option.selected) {
                inUseQuality = index;
                break;
            }
            int gap = Math.abs(option.quality.height - playingHeight);
            if (automatic && playingHeight > 0 && gap < bestGap) {
                bestGap = gap;
                inUseQuality = index;
            }
        }

        // Izquierda: «CALIDAD» y sus valores en fila («Auto» primero; en uso, en cian).
        // El orden visual (Auto, de menor a mayor) es el que recorre ◀ ▶ dentro del bloque.
        List<Integer> order = new ArrayList<>();
        int autoIndex = -1;
        for (int index = 0; index < playbackOptions.size(); index++) {
            if (playbackOptions.get(index).quality != null) order.add(index);
            if (playbackOptions.get(index).automatic) autoIndex = index;
        }
        java.util.Collections.sort(order, (a, b) -> Integer.compare(
                playbackOptions.get(b).quality.height, playbackOptions.get(a).quality.height));
        Map<Integer, View> views = new HashMap<>();
        boolean calidadVisible = !order.isEmpty() || autoIndex >= 0;
        LinearLayout calidadRow = null;
        if (calidadVisible) {
            LinearLayout calidadColumn = new LinearLayout(this);
            calidadColumn.setOrientation(LinearLayout.VERTICAL);
            calidadLabelView = minimalSectionLabel(getString(R.string.source_selector_quality_title));
            calidadColumn.addView(calidadLabelView, screensLabelParams());
            calidadRow = new LinearLayout(this);
            calidadRow.setOrientation(LinearLayout.HORIZONTAL);
            calidadRow.setGravity(Gravity.BOTTOM);
            calidadRow.setClipChildren(false);
            calidadColumn.setClipChildren(false);
            // Sin esto el relleno recorta la última letra del encabezado en SemiBold.
            calidadColumn.setClipToPadding(false);
            calidadColumn.setPadding(0, 0, dp(COLUMN_BLEED_DP), 0);
            calidadColumn.addView(calidadRow, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            stageLadder.setGravity(Gravity.BOTTOM);
            stageLadder.addView(calidadColumn, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        }
        stageLadder.setGravity(Gravity.BOTTOM);

        // Centro: las señales directas en barras finas (paso 2). El ancho de la columna es el
        // mayor entre el encabezado y las barras; si no caben antes de la técnica y las
        // acciones, el viewport se acorta al medir y el foco se desplaza solo (fitPulseColumns).
        LinearLayout pulseRow = null;
        if (bars) {
            LinearLayout signals = new LinearLayout(this);
            signals.setOrientation(LinearLayout.VERTICAL);
            signals.setClipChildren(false);
            signalsLabelView = minimalSectionLabel(getString(
                    R.string.source_selector_screens_signals, directProviderLabel(), directCount));
            signals.addView(signalsLabelView, pulseLabelParams());
            // Las marcas comparten línea base con los subtítulos (24 dp).
            padPulseColumn(signals);
            pulseRow = newPulseRow();
            // Ya medida la fila, las barras se ajustan a su alto (ver refreshPulseBars).
            pulseRow.post(this::refreshPulseBars);
            signalsScroller = pulseScroller(pulseRow);
            signalsScroller.setMinimumHeight(pulseBoxHeight());
            signals.addView(signalsScroller, pulseScrollerParams(directCount));
            LinearLayout.LayoutParams signalsParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT);
            signalsParams.setMarginStart(columnStart(calidadVisible));
            stageLadder.addView(signals, signalsParams);
        }

        // Derecha (proveedores): las versiones de TvVoo, la misma pieza de barras finas que
        // Señales (paso 2): sin lista vertical, sin línea divisoria y sin flechas. Sin bitrate:
        // el alto va por resolución (`SelectorPulseModel.tvvooBarHeightDp`).
        LinearLayout tvvooRow = null;
        versionTotal = versionCount;
        if (providerMode && (versionCount > 0 || providerPending)) {
            LinearLayout column = new LinearLayout(this);
            column.setOrientation(LinearLayout.VERTICAL);
            column.setClipChildren(false);
            padPulseColumn(column);
            versionHeader = minimalSectionLabel("");
            column.addView(versionHeader, pulseLabelParams());
            tvvooRow = newPulseRow();
            tvvooRow.post(this::refreshTvvooBars);
            tvvooScroller = pulseScroller(tvvooRow);
            tvvooScroller.setMinimumHeight(pulseBoxHeight());
            column.addView(tvvooScroller, pulseScrollerParams(versionCount));
            LinearLayout.LayoutParams columnParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT);
            columnParams.setMarginStart(columnStart(bars || calidadVisible));
            stageLadder.addView(column, columnParams);
        }

        // Registro en el orden de playbackOptions (selectFocusedSource usa ese índice).
        int sourcePosition = 0;
        int versionPosition = 0;
        // Mismo id único por alto + bitrate (con sufijo si se repite) en el registro y en el
        // bloque Calidad: dos 1080 no comparten id y ◀ ▶ puede pasar de la primera a la segunda.
        List<String> qualityIds = SelectorLabels.qualityItemIds(playbackOptions);
        String calidadInUseId = null;
        for (int index = 0; index < playbackOptions.size(); index++) {
            final int optionIndex = index;
            PlaybackOption option = playbackOptions.get(index);
            View view;
            SelectorBlocks.Block itemBlock;
            String itemId;
            boolean itemInUse;
            int itemKind;
            if (option.sourceCandidate != null && providerMode && !SelectorPulseModel.isDirectSignal(option.sourceCandidate)) {
                ResolvedPlaybackCandidate candidate = option.sourceCandidate;
                view = tvvooBar(versionPosition++, candidate, option.selected,
                        providerPending && !candidate.isAvailable());
                tvvooRow.addView(view, new LinearLayout.LayoutParams(
                        dp(SelectorPulseModel.PULSE_PITCH_DP),
                        LinearLayout.LayoutParams.WRAP_CONTENT));
                itemBlock = SelectorBlocks.Block.TVVOO;
                itemId = candidate.getVariantId();
                itemInUse = option.selected;
                itemKind = SELECTOR_ITEM_BAR;
            } else if (option.sourceCandidate != null) {
                final int barPosition = sourcePosition++;
                view = pulseBar(barPosition, option.sourceCandidate.getVariantId(), option.selected);
                LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                        dp(SelectorPulseModel.PULSE_PITCH_DP),
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                pulseRow.addView(view, barParams);
                itemBlock = SelectorBlocks.Block.SIGNALS;
                itemId = option.sourceCandidate.getVariantId();
                itemInUse = option.selected;
                itemKind = SELECTOR_ITEM_BAR;
            } else {
                boolean inUse = option.automatic ? automatic && inUseQuality < 0 : index == inUseQuality;
                view = minimalSegment(screenTitle(option),
                        option.automatic ? getString(R.string.source_selector_screens_auto_detail)
                                : SelectorLabels.qualitySubtitle(option),
                        inUse, false, stageSegmentWidth(Math.max(1, order.size() + 1)));
                views.put(index, view);
                itemBlock = SelectorBlocks.Block.QUALITY;
                itemId = qualityIds.get(index);
                itemInUse = inUse;
                itemKind = SELECTOR_ITEM_SEGMENT;
                if (inUse) calidadInUseId = itemId;
            }
            registerMinimalItem(view, itemBlock, itemId, itemInUse, itemKind,
                    () -> selectPlaybackOption(optionIndex));
        }
        List<String> calidadIds = new ArrayList<>();
        if (calidadVisible) {
            // «Auto» primero y las calidades de menor a mayor, a 19 dp entre opciones: ese es
            // el orden visual que recorre ◀ ▶ dentro del bloque Calidad.
            List<Integer> display = new ArrayList<>();
            if (autoIndex >= 0) display.add(autoIndex);
            for (int position = order.size() - 1; position >= 0; position--) display.add(order.get(position));
            boolean first = true;
            for (int index : display) {
                LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                if (!first) params.setMarginStart(dp(19));
                first = false;
                calidadRow.addView(views.get(index), params);
                calidadIds.add(qualityIds.get(index));
            }
        }
        if (bars) {
            for (SelectorPulseModel.PulseBar item : pulseBars) item.scroller = signalsScroller;
            refreshPulseBars();
            Channel pulseChannel = playbackChannel;
            startPulseLiveMeasure(pulseChannel == null ? "" : PlaybackPreferences.channelIdentity(pulseChannel));
        }
        if (!tvvooBars.isEmpty()) {
            for (SelectorPulseModel.PulseBar item : tvvooBars) item.scroller = tvvooScroller;
            refreshTvvooBars();
        }

        String section = (providerMode ? directCount + versionCount : sourceCount) > 0
                ? getString(R.string.source_selector_title)
                : getString(R.string.source_selector_quality_title);
        setMinimalEyebrow(section);
        minimalHeroFallbackTitle = section;
        String hero = minimalHeroQuality();
        sourceSelectorTitle.setText(!AppStrings.isBlank(hero) ? hero : section);
        updateHeroMeta();
        minimalActions(0);
        attachStageTech();
        fitSourceSelectorList(sourceCandidateViews.size());
        focusedVersion = -1;
        refreshVersionHeader();
        List<SelectorBlocks.BlockDef> defs = new ArrayList<>();
        if (calidadVisible) {
            defs.add(SelectorBlocks.BlockDef.options(SelectorBlocks.Block.QUALITY,
                    calidadIds, calidadInUseId));
        }
        if (bars) {
            defs.add(SelectorBlocks.BlockDef.options(SelectorBlocks.Block.SIGNALS,
                    itemIdsOf(SelectorBlocks.Block.SIGNALS),
                    inUseItemOf(SelectorBlocks.Block.SIGNALS)));
        }
        if (providerMode && versionCount > 0) {
            defs.add(SelectorBlocks.BlockDef.options(SelectorBlocks.Block.TVVOO,
                    itemIdsOf(SelectorBlocks.Block.TVVOO),
                    inUseItemOf(SelectorBlocks.Block.TVVOO)));
        }
        addActionDefs(defs);
        installSelectorBlocks(defs);
        if (stageLadder != null) stageLadder.post(this::fitPulseColumns);
    }

    // ------------------------------------------------------------------------------------
    // Proveedores: las versiones de TvVoo son la misma pieza de barras finas que Señales
    // (paso 2). No importa su bitrate (TvVoo no lo entrega) ni su nombre: el alto va por
    // resolución medida, la marca es el código del país y el detalle va en el grande.

    /** Selector con versiones de TvVoo: proveedores separados (directas · TvVoo). */
    boolean providerMode;
    /** Mientras TvVoo responde, sus barras dicen «Probando…» en el grande al enfocarlas. */
    boolean providerPending;
    TextView versionHeader;
    int versionTotal;
    int focusedVersion = -1;

    /** Reinicia lo propio de proveedores y de las columnas de barras al armar de nuevo. */
    void resetProviderStage() {
        providerMode = false;
        tvvooBars.clear();
        signalsScroller = null;
        tvvooScroller = null;
        inlinePulseScroller = null;
        signalsLabelView = null;
        tvvooBarsScroll = false;
        versionHeader = null;
        versionTotal = 0;
        focusedVersion = -1;
    }

    /** «Lista M3U», o «Highfly» si la señal principal la entrega Highfly (Sky, TNT). */
    String directProviderLabel() {
        StreamResolver resolver = streamResolverRegistry == null || playbackChannel == null
                ? null : streamResolverRegistry.find(playbackChannel);
        return resolver != null && "highfly".equalsIgnoreCase(resolver.getId())
                ? "Highfly" : getString(R.string.source_selector_provider_list);
    }

    /** «TVVOO · 3 VERSIONES»; con las barras desplazadas y el foco en una, «TVVOO · 4 DE 7». */
    void refreshVersionHeader() {
        if (versionHeader == null) return;
        String text;
        if (versionTotal == 0) {
            text = getString(R.string.source_selector_provider_tvvoo_consulting);
        } else if (tvvooBarsScroll && focusedVersion >= 0) {
            text = getString(R.string.source_selector_provider_tvvoo_position, focusedVersion + 1, versionTotal);
        } else if (versionTotal == 1) {
            text = getString(R.string.source_selector_provider_tvvoo_one);
        } else {
            text = getString(R.string.source_selector_provider_tvvoo_count, versionTotal);
        }
        versionHeader.setText(text.toUpperCase(Locale.ROOT));
        paintSectionLabel(versionHeader, SelectorBlocks.Block.TVVOO);
    }

    /**
     * Bajo un encabezado de bloque: su línea base va a 61 dp y la del valor a 37.
     */
    LinearLayout.LayoutParams screensLabelParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = baselineGap(textPaint(AppFonts.medium(this), TYPE_LABEL_SP),
                textPaint(AppFonts.regular(this), TYPE_OPTION_SP), BASE_HEADER_DP - BASE_VALUE_DP);
        return params;
    }

    // ------------------------------------------------------------------------------------
    // Paso 3: movimiento por bloques (`SelectorBlocks`). ◀ ▶ viaja entre bloques y da la
    // vuelta en los extremos; OK entra (o ejecuta una acción); Atrás sale del bloque y otro
    // Atrás cierra; ▲ ▼ rebota. El foco de Android queda aparcado en la vista representante
    // del bloque (entre bloques) o en la versión con foco (dentro), pero lo que se pinta lo
    // manda el modelo: entre bloques ninguna versión lleva foco visual.

    /** Ids registrados de un bloque, en el orden de registro (el visual para las barras). */
    List<String> itemIdsOf(SelectorBlocks.Block block) {
        List<String> ids = new ArrayList<>();
        for (int index = 0; index < selectorItemBlocks.size(); index++) {
            if (selectorItemBlocks.get(index) == block) ids.add(selectorItemIds.get(index));
        }
        return ids;
    }

    /** Id en uso de un bloque («lo que suena»), o null. */
    String inUseItemOf(SelectorBlocks.Block block) {
        for (int index = 0; index < selectorItemBlocks.size(); index++) {
            if (selectorItemBlocks.get(index) == block && selectorItemInUse.get(index)) {
                return selectorItemIds.get(index);
            }
        }
        return null;
    }

    /** Agrega un bloque por cada acción registrada, en orden de izquierda a derecha. */
    void addActionDefs(List<SelectorBlocks.BlockDef> defs) {
        SelectorBlocks.Block[] actions = {
                SelectorBlocks.Block.PROMOTE, SelectorBlocks.Block.TRASH_BACKUP,
                SelectorBlocks.Block.HIDE, SelectorBlocks.Block.TRASH};
        for (SelectorBlocks.Block action : actions) {
            if (!itemIdsOf(action).isEmpty()) defs.add(SelectorBlocks.BlockDef.action(action));
        }
    }

    /** Bloque que tiene lo que está sonando (TvVoo o Señales), o null si no se sabe. */
    SelectorBlocks.Block playingSelectorBlock() {
        SelectorBlocks.Block[] preference = {
                SelectorBlocks.Block.TVVOO, SelectorBlocks.Block.SIGNALS,
                SelectorBlocks.Block.OPTIONS, SelectorBlocks.Block.QUALITY};
        for (SelectorBlocks.Block block : preference) {
            for (int index = 0; index < selectorItemBlocks.size(); index++) {
                if (selectorItemBlocks.get(index) == block && selectorItemInUse.get(index)) {
                    return block;
                }
            }
        }
        return null;
    }

    /** Instala los bloques del render (restaurando el foco por id) y enfoca su representante. */
    void installSelectorBlocks(List<SelectorBlocks.BlockDef> defs) {
        SelectorBlocks.Snapshot restore = selectorBlocksRestore;
        selectorBlocksRestore = null;
        SelectorBlocks model = new SelectorBlocks(defs, playingSelectorBlock());
        if (restore != null && !selectorBlocksOpening) model.restoreFrom(restore);
        selectorBlocks = model;
        selectorBlocksOpening = false;
        refreshSelectorVisuals();
        focusBlockRepresentative();
    }

    /** Vista de un bloque (por id si se da; si no, la primera del bloque), o -1. */
    int viewIndexOf(SelectorBlocks.Block block, String itemId) {
        if (itemId != null) {
            for (int index = 0; index < selectorItemBlocks.size(); index++) {
                if (selectorItemBlocks.get(index) == block
                        && itemId.equals(selectorItemIds.get(index))) return index;
            }
        }
        for (int index = 0; index < selectorItemBlocks.size(); index++) {
            if (selectorItemBlocks.get(index) == block) return index;
        }
        return -1;
    }

    /** Dónde queda el foco de Android: la versión con foco, o entre bloques lo que suena. */
    int representativeViewIndex() {
        if (selectorBlocks == null) return -1;
        SelectorBlocks.Block current = selectorBlocks.currentBlock();
        if (current == null) return -1;
        if (selectorBlocks.mode() == SelectorBlocks.Mode.INSIDE) {
            return viewIndexOf(current, selectorBlocks.focusedItem());
        }
        SelectorBlocks.BlockDef def = selectorBlocks.currentDef();
        if (def != null && def.inUseItem != null) {
            int index = viewIndexOf(current, def.inUseItem);
            if (index >= 0) return index;
        }
        return viewIndexOf(current, null);
    }

    void focusBlockRepresentative() {
        int index = representativeViewIndex();
        if (index >= 0 && index < sourceCandidateViews.size()) {
            sourceCandidateFocusIndex = index;
            sourceSelectorCloseFocused = false;
            sourceCandidateViews.get(index).requestFocus();
        }
        refreshSelectorVisuals();
    }

    /** ◀ ▶: entre bloques da la vuelta; dentro recorre las versiones y rebota en los extremos. */
    void moveSelectorBlocks(int delta) {
        if (selectorBlocks == null || selectorBlocks.currentBlock() == null) return;
        SelectorBlocks.Result result = delta < 0 ? selectorBlocks.left() : selectorBlocks.right();
        if (result == SelectorBlocks.Result.BUMP) {
            bumpCurrentView(delta, 0);
            return;
        }
        focusBlockRepresentative();
    }

    /** ▲ ▼: rebota y no cambia nada. */
    void bumpSelectorVertical(int delta) {
        if (selectorBlocks != null) {
            if (delta < 0) selectorBlocks.up(); else selectorBlocks.down();
        }
        bumpCurrentView(0, delta);
    }

    void bumpCurrentView(int dx, int dy) {
        int index = sourceCandidateFocusIndex;
        if (index < 0 || index >= sourceCandidateViews.size()) index = representativeViewIndex();
        if (index < 0 || index >= sourceCandidateViews.size()) return;
        Motion.bump(sourceCandidateViews.get(index), dx * dp(5f), dy * dp(4f));
    }

    /** OK: entra a un bloque de opciones, ejecuta una acción o aplica la versión con foco. */
    void enterSelectorCurrent() {
        if (selectorBlocks == null || selectorBlocks.currentBlock() == null) {
            if (sourceSelectorCloseFocused) closePlaybackSourceSelector();
            return;
        }
        switch (selectorBlocks.enter()) {
            case EXECUTED:
            case APPLIED:
                selectFocusedSource();
                break;
            case ENTERED:
                focusBlockRepresentative();
                // Si la versión con foco ya tenía el foco de Android aparcado (es la que
                // suena), no hay evento de foco nuevo: el grande se pinta igual.
                SelectorBlocks.Block entered = selectorBlocks.currentBlock();
                if (entered == SelectorBlocks.Block.SIGNALS
                        || entered == SelectorBlocks.Block.TVVOO) {
                    String focusedId = selectorBlocks.focusedItem();
                    for (SelectorPulseModel.PulseBar bar : pulseBars) {
                        if (bar.variant.equals(focusedId)) onPulseBarFocused(bar);
                    }
                    for (SelectorPulseModel.PulseBar bar : tvvooBars) {
                        if (bar.variant.equals(focusedId)) onPulseBarFocused(bar);
                    }
                }
                break;
            default:
                break;
        }
    }

    /** Atrás: dentro de un bloque vuelve entre bloques; entre bloques cierra el selector. */
    void handleSelectorBack() {
        if (selectorBlocks == null || selectorBlocks.currentBlock() == null) {
            closePlaybackSourceSelector();
            return;
        }
        if (selectorBlocks.back() == SelectorBlocks.Result.CLOSE) {
            closePlaybackSourceSelector();
        } else {
            restorePlayingHero();
            focusBlockRepresentative();
        }
    }

    /** Repinta encabezados, textos y barras desde el modelo (paso 3). */
    void refreshSelectorVisuals() {
        refreshSelectorHeaders();
        refreshSelectorItems();
        refreshPulseBars();
        refreshTvvooBars();
    }

    void refreshSelectorHeaders() {
        paintSectionLabel(calidadLabelView, SelectorBlocks.Block.QUALITY);
        paintSectionLabel(signalsLabelView, SelectorBlocks.Block.SIGNALS);
        paintSectionLabel(versionHeader, SelectorBlocks.Block.TVVOO);
        paintSectionLabel(ladderLabelView, SelectorBlocks.Block.OPTIONS);
        paintSectionLabel(inlineLabelView, inlineLabelBlock);
    }

    /**
     * Encabezado del bloque actual, entre bloques y dentro: amarillo `#FFD54A`, SemiBold, sin
     * subrayado. Los demás, Medium al 42 %. La caja se reserva en SemiBold, pero la columna
     * mide siempre lo que ocupa en Medium: el cambio de grosor no corre a la vecina.
     */
    void paintSectionLabel(TextView label, SelectorBlocks.Block block) {
        if (label == null || block == null) return;
        boolean current = selectorBlocks != null && selectorBlocks.isCurrent(block);
        label.setTextColor(current ? SELECTOR_FOCUS_YELLOW : 0x6BFFFFFF);
        label.setTypeface(current ? AppFonts.semiBold(this) : AppFonts.medium(this));
        ViewGroup.LayoutParams params = label.getLayoutParams();
        if (params != null) {
            int width = measureTextPx(label, AppFonts.semiBold(this), label.getText());
            // Para la columna cuenta el ancho en Medium y sin el espaciado de la última letra.
            int visible = measureTextPx(label, AppFonts.medium(this), label.getText())
                    - Math.round(label.getLetterSpacing() * label.getTextSize());
            if (width > 0 && params.width != width) {
                params.width = width;
                if (params instanceof LinearLayout.LayoutParams && label != inlineLabelView) {
                    ((LinearLayout.LayoutParams) params).setMarginEnd(Math.min(0, visible - width));
                }
                label.setLayoutParams(params);
            }
        }
    }

    /**
     * Textos según el modelo (paso 3): la versión con foco va en blanco 100 % (en Calidad, el
     * valor en SemiBold y su subtítulo al 80 %); lo que suena va en cian solo en el bloque
     * actual —entre bloques, en todos— y en los otros pasa a blanco (Calidad: valor al 88 % y
     * subtítulo al 60 %); las acciones con foco van amarillas en Medium, sin subrayado.
     */
    void refreshSelectorItems() {
        if (selectorBlocks == null) return;
        boolean inside = selectorBlocks.mode() == SelectorBlocks.Mode.INSIDE;
        SelectorBlocks.Block current = selectorBlocks.currentBlock();
        for (int index = 0; index < sourceCandidateViews.size(); index++) {
            View item = sourceCandidateViews.get(index);
            SelectorBlocks.Block block = selectorItemBlocks.get(index);
            boolean inUse = selectorItemInUse.get(index);
            int kind = selectorItemKinds.get(index);
            boolean focused = selectorBlocks.isFocused(block, selectorItemIds.get(index));
            boolean inUseCyan = inUse && (!inside || block == current);
            if (kind == SELECTOR_ITEM_SEGMENT) {
                TextView title = segmentTitleView(item);
                TextView subtitle = segmentSubtitleView(item);
                if (title == null) continue;
                if (focused) {
                    title.setTextColor(0xFFFFFFFF);
                    title.setTypeface(AppFonts.semiBold(this));
                    if (subtitle != null) subtitle.setTextColor(0xCCFFFFFF);
                } else {
                    title.setTypeface(AppFonts.regular(this));
                    if (inUse) {
                        title.setTextColor(inUseCyan ? SELECTOR_IN_USE : 0xE0FFFFFF);
                        if (subtitle != null) {
                            subtitle.setTextColor(inUseCyan ? 0xCC00B8D9 : 0x99FFFFFF);
                        }
                    } else {
                        title.setTextColor(0x9EFFFFFF);
                        if (subtitle != null) subtitle.setTextColor(0x6BFFFFFF);
                    }
                }
            } else if (kind == SELECTOR_ITEM_OPTION) {
                TextView title = optionTitleView(item);
                if (title == null) continue;
                if (isSelectorAction(block)) {
                    if (!inside && block == current) {
                        title.setTextColor(SELECTOR_FOCUS_YELLOW);
                        title.setTypeface(AppFonts.medium(this));
                        // Crece hacia la izquierda: su borde derecho no se mueve.
                        title.setTranslationX(((ViewGroup.MarginLayoutParams)
                                title.getLayoutParams()).getMarginEnd());
                    } else {
                        title.setTextColor(selectorActionRestColor(block));
                        title.setTypeface(AppFonts.regular(this));
                        title.setTranslationX(0f);
                    }
                } else if (focused) {
                    title.setTextColor(0xFFFFFFFF);
                    title.setTypeface(AppFonts.regular(this));
                } else if (inUse) {
                    title.setTextColor(inUseCyan ? SELECTOR_IN_USE : 0xB3FFFFFF);
                    title.setTypeface(AppFonts.regular(this));
                } else {
                    title.setTextColor(0x9EFFFFFF);
                    title.setTypeface(AppFonts.regular(this));
                }
            }
        }
    }

    static boolean isSelectorAction(SelectorBlocks.Block block) {
        return block == SelectorBlocks.Block.PROMOTE
                || block == SelectorBlocks.Block.TRASH_BACKUP
                || block == SelectorBlocks.Block.HIDE
                || block == SelectorBlocks.Block.TRASH;
    }

    static int selectorActionRestColor(SelectorBlocks.Block block) {
        if (block == SelectorBlocks.Block.PROMOTE) return 0xFF5FD4F4;
        if (block == SelectorBlocks.Block.HIDE) return 0x9EFFFFFF;
        return 0xFFFF9A9A;
    }

    TextView segmentTitleView(View item) {
        ViewGroup text = segmentTextView(item);
        return text != null && text.getChildCount() > 0
                && text.getChildAt(0) instanceof TextView ? (TextView) text.getChildAt(0) : null;
    }

    TextView segmentSubtitleView(View item) {
        ViewGroup text = segmentTextView(item);
        return text != null && text.getChildCount() > 1
                && text.getChildAt(1) instanceof TextView ? (TextView) text.getChildAt(1) : null;
    }

    ViewGroup segmentTextView(View item) {
        if (!(item instanceof ViewGroup)) return null;
        ViewGroup box = (ViewGroup) item;
        return box.getChildCount() > 0 && box.getChildAt(0) instanceof ViewGroup
                ? (ViewGroup) box.getChildAt(0) : null;
    }

    TextView optionTitleView(View item) {
        ViewGroup line = segmentTextView(item);
        return line != null && line.getChildCount() > 0
                && line.getChildAt(0) instanceof TextView ? (TextView) line.getChildAt(0) : null;
    }

    /** Mientras consulta: los tramos que tendrá (versiones conocidas o «Señal X») y las acciones. */
    void renderMinimalPlaceholders(List<String> names, List<Boolean> preferred, String status) {
        beginMinimalSelector();
        String section = getString(sourceSelectorFixedHint ? R.string.source_selector_section_versions
                : R.string.source_selector_section_signal);
        minimalStage("", section);
        setMinimalEyebrow(section);
        minimalHeroFallbackTitle = section;
        String hero = minimalHeroQuality();
        sourceSelectorTitle.setText(AppStrings.isBlank(hero) ? section : hero);
        setMinimalStatus(status, false);
        names = sourceSelectorFixedHint ? shortVersionNames(names) : names;
        int segment = stageSegmentWidth(names.size());
        for (int index = 0; index < names.size(); index++) {
            View view = minimalSegment(names.get(index), getString(R.string.source_selector_testing_short),
                    false, false, segment);
            stageAdd(view, true, segment);
            registerMinimalItem(view, SelectorBlocks.Block.OPTIONS, names.get(index), false,
                    SELECTOR_ITEM_SEGMENT, () -> { });
        }
        stageBottom.setVisibility(View.GONE);
        minimalActions(1);
        fitSourceSelectorList(sourceCandidateViews.size());
        // Cargando (paso 3): las opciones son un solo bloque.
        List<SelectorBlocks.BlockDef> defs = new ArrayList<>();
        defs.add(SelectorBlocks.BlockDef.options(SelectorBlocks.Block.OPTIONS,
                new ArrayList<>(names), null));
        addActionDefs(defs);
        installSelectorBlocks(defs);
    }

    /** Una fila por versión conocida, con «Probando…», en el mismo lugar que tendrá al final. */
    void renderSourcePlaceholders(List<TvVooStreamResolver.PlannedVersion> versions) {
        if (versions == null || versions.isEmpty() || !isSourceSelectorVisible()) return;
        List<String> names = new ArrayList<>();
        List<Boolean> preferred = new ArrayList<>();
        for (TvVooStreamResolver.PlannedVersion version : versions) {
            names.add(version.name);
            preferred.add(version.preferred);
        }
        renderMinimalPlaceholders(names, preferred, getString(R.string.source_selector_testing_versions));
    }

    /** Highfly y otros: una fila «Consultando…» del proveedor y las acciones del canal. */
    void renderLoadingPlaceholder(String provider) {
        if (!isSourceSelectorVisible() || sourceCandidateTask == null) return;
        renderMinimalPlaceholders(
                java.util.Collections.singletonList(getString(R.string.source_selector_provider_signal, provider)),
                java.util.Collections.singletonList(false),
                getString(R.string.source_selector_catalog_of, provider));
    }

    /**
     * La lista mide lo que ocupa de verdad (rótulos «Calidades de…» y «Este canal»
     * incluidos), hasta el alto de 5 filas; más, se desplaza. Antes contaba 42 dp por fila
     * y con una sola opción cortaba la última acción (0.5.92).
     */
    void fitSourceSelectorList(int ignoredRows) {
        View scroll = findViewById(R.id.source_selector_scroll);
        if (scroll == null) return;
        ViewGroup.LayoutParams wrap = scroll.getLayoutParams();
        wrap.height = ViewGroup.LayoutParams.WRAP_CONTENT;
        scroll.setLayoutParams(wrap);
        scroll.setVerticalFadingEdgeEnabled(false);
        View hint = findViewById(R.id.source_selector_more_hint);
        if (hint != null) hint.setVisibility(View.GONE);
    }

    void startSourceSelectorQuery(Channel channel, StreamResolver resolver) {
        startSourceSelectorQuery(channel, channel, resolver);
    }

    /**
     * Consulta las versiones de {@code resolutionChannel} para el canal en reproducción
     * {@code channel} (distintos solo cuando un canal directo tiene respaldo TvVoo).
     */
    void startSourceSelectorQuery(
            Channel channel,
            Channel resolutionChannel,
            StreamResolver resolver
    ) {
        if (channel == null || resolver == null || !isSourceSelectorVisible()) return;
        if (sourceCandidateContext != null) sourceCandidateContext.cancel();
        if (sourceCandidateTask != null) sourceCandidateTask.cancel(true);
        sourceCandidateTask = null;
        sourceCandidateContext = null;
        sourceCandidates.clear();
        playbackOptions.clear();
        detachSelectorItems();
        sourceActionRunnables.clear();
        sourceCandidateFocusIndex = -1;
        sourceSelectorCloseFocused = false;
        sourceSelectorOptions.removeAllViews();
        setMinimalStatus(getString(sourceSelectorFixedHint
                ? R.string.source_selector_versions_hint : R.string.source_selector_consulting), false);

        long requestId = ++sourceCandidateRequestId;
        long expectedGeneration = playbackGeneration;
        ResolutionContext context = new ResolutionContext(20_000L);
        sourceCandidateContext = context;
        ResolutionProgressListener listener = progress -> mainHandler.post(() -> {
            if (requestId != sourceCandidateRequestId
                    || !isSourceSelectorVisible()
                    || !isCurrentPlayback(channel, expectedGeneration)) return;
            if (!sourceSelectorFixedHint) {
                setMinimalStatus(sourceSelectorProgressText(progress, SelectorLabels.providerLabel(resolver)), false);
            }
        });
        Runnable candidateWork = () -> {
            try (ResolutionContext.Scope ignored = context.activate()) {
                context.check();
                List<ResolvedPlaybackCandidate> resolved = withDirectPrincipal(
                        channel,
                        resolutionChannel,
                        resolver.resolvePlaybackCandidates(resolutionChannel, listener)
                );
                context.check();
                mainHandler.post(() -> finishSourceSelectorQuery(
                        requestId,
                        channel,
                        expectedGeneration,
                        resolved
                ));
            } catch (Exception error) {
                if (Thread.currentThread().isInterrupted()) return;
                mainHandler.post(() -> failSourceSelectorQuery(
                        requestId,
                        channel,
                        expectedGeneration
                ));
            }
        };
        try {
            sourceCandidateTask = playbackExecutor.submit(candidateWork);
        } catch (RejectedExecutionException rejected) {
            logPlaybackSaturation();
            failSourceSelectorQuery(requestId, channel, expectedGeneration);
        }
    }

    void finishSourceSelectorQuery(
            long requestId,
            Channel channel,
            long expectedGeneration,
            List<ResolvedPlaybackCandidate> resolved
    ) {
        if (requestId != sourceCandidateRequestId
                || !isSourceSelectorVisible()
                || !isCurrentPlayback(channel, expectedGeneration)) return;
        sourceCandidateTask = null;
        sourceCandidateContext = null;
        providerPending = false;
        sourceCandidates.clear();
        playbackOptions.clear();
        if (resolved != null) sourceCandidates.addAll(resolved);
        pulseQuality.clear();
        fillDirectQuality(channel);
        if (sourceCandidates.isEmpty()) {
            // Media3 may already expose adaptive variants even when the
            // provider's alternate-source endpoint is empty. Keep the same
            // window useful instead of showing a dead end.
            renderDirectQualitySelector(channel);
            return;
        }
        renderSourceSelectorOptions();
    }

    void failSourceSelectorQuery(
            long requestId,
            Channel channel,
            long expectedGeneration
    ) {
        if (requestId != sourceCandidateRequestId
                || !isSourceSelectorVisible()
                || !isCurrentPlayback(channel, expectedGeneration)) return;
        sourceCandidateTask = null;
        sourceCandidateContext = null;
        providerPending = false;
        sourceCandidates.clear();
        playbackOptions.clear();
        detachSelectorItems();
        sourceActionRunnables.clear();
        sourceCandidateFocusIndex = -1;
        sourceSelectorCloseFocused = false;
        sourceSelectorOptions.removeAllViews();
        renderDirectQualitySelector(channel);
    }

    String sourceSelectorProgressText(ResolutionProgress progress, String provider) {
        if (progress == null || progress.getStage() == null) {
            return getString(R.string.source_selector_consulting);
        }
        int current = progress.getCurrent();
        int total = progress.getTotal();
        return switch (progress.getStage()) {
            case ALIAS_ATTEMPT -> current > 0 && total > 1
                    ? "Consultando aliases " + current + "/" + total + "…"
                    : "Consultando aliases…";
            // Highfly también pasa por aquí: antes decía «TvVoo» para todos (0.5.92).
            case CATALOG_REQUEST, CATALOG_PAGE -> AppStrings.isBlank(provider)
                    ? getString(R.string.source_selector_consulting)
                    : getString(R.string.source_selector_catalog_of, provider);
            case CATALOG_PARSED -> "Procesando fuentes publicadas…";
            case SOURCE_REQUEST -> current > 0 && total > 1
                    ? "Solicitando fuentes " + current + "/" + total + "…"
                    : "Solicitando fuentes…";
            case SOURCE_CANDIDATE -> current > 0 && total > 1
                    ? "Validando fuentes " + current + "/" + total + "…"
                    : getString(R.string.source_selector_validating);
            case HLS_PLAYLIST -> "Validando playlist HLS…";
            case HLS_VARIANT -> "Validando variante HLS…";
            case HLS_SEGMENT -> "Validando segmento HLS…";
            case SOURCE_FOUND -> getString(R.string.source_selector_ready);
            default -> getString(R.string.source_selector_consulting);
        };
    }

    void renderSourceSelectorOptions() {
        playbackOptions.clear();
        boolean anyCurrent = false;
        for (ResolvedPlaybackCandidate candidate : sourceCandidates) {
            anyCurrent |= candidate.getSource() != null && isCurrentSource(candidate.getSource());
        }
        // Canal directo con respaldo TvVoo que suena por su resolutor (Highfly, TVN): la URL no
        // calza, pero sin respaldo activo lo que suena es la principal.
        boolean principalByState = !anyCurrent && playbackChannel != null
                && TvVooBackup.hasTvVoo(playbackChannel) && !tvvooBackupActive;
        for (ResolvedPlaybackCandidate candidate : sourceCandidates) {
            boolean current = candidate.getSource() != null && isCurrentSource(candidate.getSource());
            if (principalByState && "direct-principal".equals(candidate.getVariantId())) current = true;
            playbackOptions.add(PlaybackOption.source(candidate, current));
        }
        if (playbackChannel != null) appendQualityOptions(playbackChannel);
        int available = 0;
        for (ResolvedPlaybackCandidate candidate : sourceCandidates) {
            if (candidate.isAvailable()) available++;
        }
        renderPlaybackOptions(sourceSelectorFixedHint
                ? getString(R.string.source_selector_versions_hint)
                : available == sourceCandidates.size()
                ? available == 1 ? getString(R.string.source_selector_ready_one)
                : getString(R.string.source_selector_ready_count, available)
                : getString(R.string.source_selector_versions_count, available,
                        sourceCandidates.size()));
    }

    void renderDirectQualitySelector(Channel channel) {
        sourceCandidates.clear();
        playbackOptions.clear();
        pulseQuality.clear();
        // Canal con señal preferida o respaldos directos (0.5.66, varios desde la 0.5.72):
        // todas sus señales arriba y, debajo, sus calidades.
        int backupCount = TvVooBackup.directBackupsOf(channel).size();
        if (backupCount > 0) {
            sourceCandidates.addAll(directSignalCandidates(channel));
            fillDirectQuality(channel);
            // «En uso» por URL; si ninguna coincide (TVN y otros pasan por su resolutor oficial y
            // la URL reproducida no es la del canal), por el estado de respaldo (0.5.94).
            boolean anyMatch = false;
            for (ResolvedPlaybackCandidate candidate : sourceCandidates) {
                anyMatch |= isCurrentSource(candidate.getSource());
            }
            // Si lo que suena es una versión TvVoo (tiene variante), ninguna señal directa está en uso.
            boolean onTvVooVersion = currentPlaybackSource != null
                    && !AppStrings.isBlank(currentPlaybackSource.getVariantId());
            int inUse = onTvVooVersion ? -1 : tvvooBackupActive ? directBackupIndex + 1 : 0;
            for (int index = 0; index < sourceCandidates.size(); index++) {
                ResolvedPlaybackCandidate candidate = sourceCandidates.get(index);
                boolean selected = anyMatch ? isCurrentSource(candidate.getSource()) : index == inUse;
                playbackOptions.add(PlaybackOption.source(candidate, selected));
            }
        }
        List<VideoTrackOption> qualities = appendQualityOptions(channel);
        if (playbackOptions.isEmpty()) {
            renderPlaybackOptions(getString(R.string.source_selector_no_options));
            return;
        }
        if (playbackOptions.isEmpty()) {
            detachSelectorItems();
            sourceActionRunnables.clear();
            sourceSelectorOptions.removeAllViews();
            setMinimalStatus(getString(R.string.source_selector_no_options), false);
            sourceSelectorCloseFocused = true;
            sourceSelectorCloseButton.requestFocus();
            return;
        }
        // Con señales arriba se cuentan las opciones; solo calidades, las calidades (0.5.94).
        // Antes decía «1 calidades detectadas» aunque hubiera Directo y respaldos.
        renderPlaybackOptions(sourceCandidates.isEmpty()
                ? qualities.size() == 1 ? getString(R.string.source_selector_quality_one)
                : getString(R.string.source_selector_quality_count, qualities.size())
                : playbackOptions.size() == 1 ? getString(R.string.source_selector_ready_one)
                : getString(R.string.source_selector_ready_count, playbackOptions.size()));
    }

    /** Calidad diaria (backups.json) de la principal y de cada respaldo directo en sourceCandidates. */
    void fillDirectQuality(Channel channel) {
        if (channel == null) return;
        for (ResolvedPlaybackCandidate candidate : sourceCandidates) {
            String variant = candidate.getVariantId();
            PublishedDirectBackups.Quality quality = null;
            if ("direct-principal".equals(variant)) {
                quality = PublishedDirectBackups.qualityFor(channel.getTvgId());
            } else if (variant.startsWith("direct-backup-")) {
                try {
                    Channel backup = TvVooBackup.directResolutionChannel(channel,
                            Integer.parseInt(variant.substring("direct-backup-".length())));
                    if (backup != null) quality = PublishedDirectBackups.qualityFor(backup.getTvgId());
                } catch (NumberFormatException ignored) {
                    // Variante ajena: sin calidad diaria.
                }
            }
            if (quality != null) pulseQuality.put(variant, quality);
        }
    }

    /**
     * Mientras TvVoo responde (proveedores): las señales directas ya listas y una fila «Probando…»
     * por versión conocida, en el mismo lugar que tendrán al final.
     */
    void renderProviderPlaceholders(List<TvVooStreamResolver.PlannedVersion> versions) {
        Channel channel = playbackChannel;
        if (channel == null || !isSourceSelectorVisible()) return;
        providerPending = true;
        sourceCandidates.clear();
        pulseQuality.clear();
        if (TvVooBackup.hasTvVoo(channel)) {
            sourceCandidates.addAll(directSignalCandidates(channel));
            fillDirectQuality(channel);
        }
        if (versions != null) {
            for (TvVooStreamResolver.PlannedVersion version : versions) {
                sourceCandidates.add(ResolvedPlaybackCandidate.version(version.name, "", null,
                        version.alias, "", false, version.preferred, 0));
            }
        }
        renderSourceSelectorOptions();
    }

    /** Agrega «Auto» y las calidades del stream en reproducción; devuelve las calidades. */
    List<VideoTrackOption> appendQualityOptions(Channel channel) {
        List<VideoTrackOption> qualities = player == null
                ? Collections.emptyList()
                : collectVideoTrackOptions(player.getCurrentTracks());
        VideoTrackOption selected = selectedQualityOption(channel, qualities);
        qualities = SelectorLabels.onePerHeight(qualities, selected);
        if (qualities.size() > 1) {
            boolean automatic = playbackPreferences != null
                    && playbackPreferences.isAutomaticQuality(channel);
            playbackOptions.add(PlaybackOption.automatic(automatic));
        }
        for (VideoTrackOption quality : qualities) {
            playbackOptions.add(PlaybackOption.quality(
                    quality,
                    quality == selected
            ));
        }
        return qualities;
    }

    VideoTrackOption selectedQualityOption(
            Channel channel,
            List<VideoTrackOption> qualities
    ) {
        if (channel == null || qualities.isEmpty() || playbackPreferences == null) return null;
        if (playbackPreferences.isAutomaticQuality(channel)) return null;
        PlaybackPreferences.QualityPreference preference =
                playbackPreferences.getQuality(channel);
        return preference == null
                ? qualities.get(0)
                : findClosestQuality(qualities, preference);
    }

    boolean isCurrentSource(ResolvedPlaybackSource source) {
        if (source == null || currentPlaybackSource == null) return false;
        String currentVariant = currentPlaybackSource.getVariantId();
        String candidateVariant = source.getVariantId();
        if (!AppStrings.isBlank(currentVariant) && !AppStrings.isBlank(candidateVariant)) {
            return currentVariant.equals(candidateVariant);
        }
        URI currentUri = currentPlaybackSource.getPlaybackUri();
        URI candidateUri = source.getPlaybackUri();
        return currentUri != null && currentUri.equals(candidateUri);
    }

    void renderPlaybackOptions(String status) {
        renderMinimalOptions(status);
    }
    void selectFocusedSource() {
        if (sourceSelectorCloseFocused) {
            closePlaybackSourceSelector();
        } else if (sourceCandidateFocusIndex >= 0
                && sourceCandidateFocusIndex < playbackOptions.size()) {
            selectPlaybackOption(sourceCandidateFocusIndex);
        } else {
            int action = sourceCandidateFocusIndex - (sourceCandidateViews.size() - sourceActionRunnables.size());
            if (action >= 0 && action < sourceActionRunnables.size()) sourceActionRunnables.get(action).run();
        }
    }

    void hideChannelOnThisTv(Channel channel) {
        String key = PublishedPlaybackCatalog.editorRowKey(channel);
        if (AppStrings.isBlank(key)) key = "m3u:" + PlaybackPreferences.channelIdentity(channel);
        channelVisibility.hide(key, channel.getName(), System.currentTimeMillis());
        closePlaybackSourceSelector();
        showNotice(NOTICE_OK, R.string.notice_this_tv,
                getString(R.string.notice_channel_hidden, channel.getName()), false);
        reapplyChannelList();
    }

    void confirmTrashChannel(Channel channel) {
        String key = PublishedPlaybackCatalog.editorRowKey(channel);
        if (AppStrings.isBlank(key)) {
            showNotice(NOTICE_WARN, R.string.notice_trash, getString(R.string.channel_trash_unavailable), true);
            return;
        }
        closePlaybackSourceSelector();
        String originId = key.startsWith("m3u:") ? key.substring("m3u:".length()) : "";
        // Con un respaldo ya pasado a principal y la lista aún sin llegar, en Lista M3U el canal es
        // esa señal, y el siguiente respaldo es el que sigue.
        List<String> promoted = channelPromotions.promotedIds(originId, System.currentTimeMillis());
        String requestKey = promoted.isEmpty() ? key : "m3u:" + promoted.get(promoted.size() - 1);
        List<Channel> backups = new ArrayList<>();
        for (Channel copy : PublishedDirectBackups.backupsFor(originId)) {
            if (!promoted.contains(copy.getTvgId())) backups.add(copy);
        }
        if (backups.isEmpty()) {
            ChannelActionScenes.showTrashConfirm(this, channel.getName(),
                    () -> trashWhenLinked(channel, key, requestKey, null));
            return;
        }
        Channel next = backups.get(0);
        ChannelActionScenes.showTrashWithBackups(this, channel.getName(), backups.size(),
                ChannelActionScenes.describeBackup(next.getName(), next.getStreamUri().getHost(),
                        PublishedDirectBackups.qualityFor(next.getTvgId())),
                () -> trashWhenLinked(channel, key, requestKey, next),
                () -> trashWhenLinked(channel, key, requestKey, null));
    }

    /** Respaldo directo elegido a mano: se intercambia con la principal sin ir a la papelera. */
    void confirmPromoteMain(Channel channel, Channel backup) {
        String key = PublishedPlaybackCatalog.editorRowKey(channel);
        if (AppStrings.isBlank(key) || !key.startsWith("m3u:") || backup == null) return;
        closePlaybackSourceSelector();
        int position = TvVooBackup.directBackupsOf(channel).indexOf(backup.getStreamUri());
        String backupLabel = getString(R.string.source_selector_backup_numbered_label,
                Math.max(1, position + 1));
        ChannelActionScenes.showPromoteMain(this, channel.getName(), backupLabel,
                () -> trashWhenLinked(channel, key, key, backup, true));
    }

    /** Respaldo directo elegido a mano: quitar solo ese respaldo, sin tocar la fila. */
    void confirmTrashBackup(Channel channel, Channel backup) {
        String key = PublishedPlaybackCatalog.editorRowKey(channel);
        if (AppStrings.isBlank(key) || !key.startsWith("m3u:") || backup == null) return;
        closePlaybackSourceSelector();
        int position = TvVooBackup.directBackupsOf(channel).indexOf(backup.getStreamUri());
        String backupLabel = getString(R.string.source_selector_backup_numbered_label,
                Math.max(1, position + 1));
        ChannelActionScenes.showTrashBackup(this, channel.getName(), backupLabel,
                getString(R.string.channel_trash_backup_detail),
                () -> trashWhenLinked(channel, key, key, backup, false, true));
    }

    private void trashWhenLinked(Channel channel, String key, String requestKey, Channel backup) {
        trashWhenLinked(channel, key, requestKey, backup, false);
    }

    private void trashWhenLinked(Channel channel, String key, String requestKey, Channel backup,
            boolean keepOldMain) {
        trashWhenLinked(channel, key, requestKey, backup, keepOldMain, false);
    }

    private void trashWhenLinked(Channel channel, String key, String requestKey, Channel backup,
            boolean keepOldMain, boolean trashBackup) {
        if (new GitHubCredentialStore(this).linked()) {
            sendChannelToTrash(channel, key, requestKey, backup, keepOldMain, trashBackup, true);
        } else {
            ChannelActionScenes.showGitHubLink(this,
                    () -> sendChannelToTrash(channel, key, requestKey, backup, keepOldMain,
                            trashBackup, true));
        }
    }

    /** Deja el pedido en GitHub; solo reabre el Device Flow si GitHub confirma que no puede renovar. */
    void sendChannelToTrash(Channel channel, String key, String requestKey, Channel backup,
            boolean keepOldMain, boolean mayRelink) {
        sendChannelToTrash(channel, key, requestKey, backup, keepOldMain, false, mayRelink);
    }

    void sendChannelToTrash(Channel channel, String key, String requestKey, Channel backup,
            boolean keepOldMain, boolean trashBackup, boolean mayRelink) {
        String name = channel.getName();
        boolean promote = backup != null && !trashBackup;
        int failedText = trashBackup ? R.string.channel_trash_failed
                : promote ? R.string.channel_promote_failed : R.string.channel_trash_failed;
        showNotice(NOTICE_PROGRESS, R.string.notice_list, getString(trashBackup
                ? R.string.channel_trash_backup_sending : promote
                ? R.string.channel_promote_sending : R.string.channel_trash_sending, name), false);
        GitHubCredentialStore store = new GitHubCredentialStore(this);
        networkExecutor.execute(() -> {
            // Varias solicitudes de papelera comparten la misma credencial. Serializarlas evita
            // que dos respuestas 401 intenten consumir a la vez el mismo refresh token rotatorio.
            synchronized (GitHubCredentialStore.AUTH_LOCK) {
                GitHubCredentialStore.Credentials credentials = store.credentials();
                if (credentials == null) {
                    mainHandler.post(() -> {
                        if (!isFinishing() && mayRelink) {
                            ChannelActionScenes.showGitHubLink(this,
                                    () -> sendChannelToTrash(channel, key, requestKey, backup,
                                            keepOldMain, trashBackup, false));
                        }
                    });
                    return;
                }
                try {
                    GitHubChannelTrash.CredentialPersister persister = rotated -> {
                        try {
                            store.save(rotated);
                        } catch (java.security.GeneralSecurityException saveError) {
                            throw new java.io.IOException(
                                    "No se pudo guardar la renovación de GitHub.", saveError);
                        }
                    };
                    if (trashBackup) {
                        new GitHubChannelTrash().requestTrashBackup(credentials, requestKey, name,
                                backup == null ? null : backup.getTvgId(), BuildConfig.VERSION_NAME,
                                persister);
                    } else {
                        new GitHubChannelTrash().requestTrash(credentials, requestKey, name,
                                promote ? backup.getTvgId() : null, keepOldMain, BuildConfig.VERSION_NAME,
                                persister);
                    }
                    mainHandler.post(() -> {
                        if (isFinishing()) return;
                        if (trashBackup) {
                            // Al tiro en esta TV; la lista publicada la alcanza después.
                            if (removedBackups != null && backup != null && backup.getStreamUri() != null
                                    && key != null && key.startsWith("m3u:")) {
                                removedBackups.add(key.substring("m3u:".length()),
                                        backup.getStreamUri(), System.currentTimeMillis());
                            }
                            rememberSourceChoice(channel, PlaybackPreferences.SOURCE_PRINCIPAL);
                            showNotice(NOTICE_OK, R.string.notice_list,
                                    getString(R.string.channel_trash_backup_done, name), true);
                            reapplyChannelList();
                            return;
                        }
                        if (promote) {
                            // Al tiro en esta TV; la lista publicada la alcanza después.
                            channelPromotions.add(key.substring("m3u:".length()), backup.getTvgId(),
                                    backup.getStreamUri(), System.currentTimeMillis(), keepOldMain);
                            if (keepOldMain) {
                                rememberSourceChoice(channel, PlaybackPreferences.SOURCE_PRINCIPAL);
                                showNotice(NOTICE_OK, R.string.notice_list,
                                        getString(R.string.channel_promote_main_done, name), true);
                            } else {
                                showNotice(NOTICE_OK, R.string.notice_list,
                                        getString(R.string.channel_promote_done, name), true);
                            }
                            reapplyChannelList();
                            return;
                        }
                        channelVisibility.markTrashed(key, name, System.currentTimeMillis());
                        showNotice(NOTICE_OK, R.string.notice_list,
                                getString(R.string.channel_trash_done, name), true);
                        reapplyChannelList();
                    });
                } catch (GitHubChannelTrash.ReauthorizationRequiredException reauthorizationRequired) {
                    store.clear();
                    mainHandler.post(() -> {
                        if (isFinishing()) return;
                        if (mayRelink) {
                            ChannelActionScenes.showGitHubLink(this,
                                    () -> sendChannelToTrash(channel, key, requestKey, backup,
                                            keepOldMain, trashBackup, false));
                        } else {
                            showNotice(NOTICE_WARN, R.string.notice_trash,
                                    getString(failedText, reauthorizationRequired.getMessage()), true);
                        }
                        });
                } catch (GitHubChannelTrash.RefreshFailedException refreshFailed) {
                    // La sesión se conserva, pero esta TV no puede seguir así: se avisa con el código
                    // de GitHub y se ofrece vincular de nuevo (cancelar no borra nada).
                    mainHandler.post(() -> {
                        if (isFinishing()) return;
                        showNotice(NOTICE_WARN, R.string.notice_trash,
                                getString(failedText, refreshFailed.getMessage()), true);
                        if (mayRelink) {
                            ChannelActionScenes.showGitHubLink(this,
                                    () -> sendChannelToTrash(channel, key, requestKey, backup,
                                            keepOldMain, trashBackup, false));
                        }
                    });
                } catch (java.io.IOException error) {
                    mainHandler.post(() -> showNotice(NOTICE_WARN, R.string.notice_trash,
                            getString(failedText,
                                    AppStrings.isBlank(error.getMessage()) ? "sin conexión" : error.getMessage()),
                            true));
                }
            }
        });
    }

    void selectPlaybackOption(int index) {
        if (index < 0 || index >= playbackOptions.size() || sourceCandidateTask != null) return;
        PlaybackOption option = playbackOptions.get(index);
        if (option.isQuality()) {
            Channel channel = playbackChannel;
            if (channel == null || player == null) return;
            if (option.automatic) {
                useAutomaticQuality(channel);
            } else if (option.quality != null) {
                applyFixedQuality(channel, option.quality, true);
            }
            closePlaybackSourceSelector();
            requestDiagnosticsUpdate();
            return;
        }
        if (option.sourceCandidate != null && !option.sourceCandidate.isAvailable()) return;
        int sourceIndex = sourceCandidates.indexOf(option.sourceCandidate);
        if (sourceIndex >= 0) selectSourceCandidate(sourceIndex);
    }

    void selectSourceCandidate(int index) {
        if (sourceCandidateTask != null
                || index < 0
                || index >= sourceCandidates.size()
                || playbackChannel == null
                || player == null) return;
        ResolvedPlaybackCandidate candidate = sourceCandidates.get(index);
        // Directo y respaldos directos salen del catálogo, sin sesión del resolutor: no caducan.
        boolean catalogSource = candidate.getSource() != null && !candidate.getSource().hasResolver();
        if (!catalogSource && (candidate.isStale()
                || candidate.getSource() == null
                || candidate.getSource().isExpired(System.currentTimeMillis()))) {
            Channel versions = TvVooBackup.hasTvVoo(playbackChannel)
                    ? TvVooBackup.resolutionChannel(playbackChannel) : playbackChannel;
            StreamResolver resolver = versions == null ? null : streamResolverRegistry.find(versions);
            if (resolver != null && SelectorLabels.supportsSourceSelector(resolver)) {
                startSourceSelectorQuery(playbackChannel, versions, resolver);
            } else {
                renderDirectQualitySelector(playbackChannel);
            }
            return;
        }

        Channel channel = playbackChannel;
        ResolvedPlaybackSource source = candidate.getSource();
        closePlaybackSourceSelector();
        if (!isCurrentPlayback(channel, playbackGeneration)) return;
        if (TvVooBackup.hasTvVoo(channel)) {
            tvvooBackupActive = source.hasResolver();
            rememberSourceChoice(channel, tvvooBackupActive
                    ? PlaybackPreferences.SOURCE_TVVOO_BACKUP : PlaybackPreferences.SOURCE_PRINCIPAL);
        } else if (TvVooBackup.directBackupOf(channel) != null) {
            // Elegir una señal de respaldo la deja fija también para las reconexiones.
            int backupIndex = TvVooBackup.directBackupsOf(channel).indexOf(source.getPlaybackUri());
            tvvooBackupActive = backupIndex >= 0;
            directBackupIndex = Math.max(0, backupIndex);
            rememberSourceChoice(channel, backupIndex >= 0
                    ? PlaybackPreferences.directBackupChoice(source.getPlaybackUri())
                    : PlaybackPreferences.SOURCE_PRINCIPAL);
            if (backupIndex < 0 && streamResolverRegistry != null
                    && streamResolverRegistry.find(channel) != null) {
                // «Directo» de un canal con resolutor (TVN): se pide de nuevo la señal oficial;
                // su dirección publicada es solo un respaldo y puede no responder.
                closePlaybackSourceSelector();
                playbackHasStarted = false;
                playbackLoadingSinceElapsedRealtime = SystemClock.elapsedRealtime();
                playbackAutoRecoveryInFlight = false;
                playbackRecoveryFailed = false;
                resetPlaybackBitrateMeter();
                setStatus("CARGANDO", R.color.amber);
                showLoadingState(getString(R.string.source_selector_switching));
                resolveAndPlay(channel, playbackGeneration, true);
                return;
            }
        }
        // Versión TvVoo elegida (canal TvVoo o respaldo TvVoo): se prueba primero las próximas veces.
        if (source.hasResolver() && "tvvoo".equalsIgnoreCase(source.getResolverId())
                && !AppStrings.isBlank(source.getVariantId())) {
            TvVooSourceHistory.pinAlias(source.getStableSourceId(), source.getVariantId());
        } else if (source.hasResolver() && playbackPreferences != null) {
            // Highfly y otros: se recuerda la fuente por su nombre en el selector.
            playbackPreferences.rememberResolverSourceChoice(
                    channel, source.getResolverId(), candidate.getLabel());
        }

        playbackHasStarted = false;
        playbackLoadingSinceElapsedRealtime = SystemClock.elapsedRealtime();
        playbackAutoRecoveryInFlight = false;
        playbackRecoveryFailed = false;
        resetPlaybackBitrateMeter();
        player.stop();
        player.clearMediaItems();
        discardCurrentPlaybackSource();
        long requestId = ++playbackResolutionRequestId;
        setStatus("CARGANDO", R.color.amber);
        showLoadingState(getString(R.string.source_selector_switching));
        startResolvedPlayback(channel, source, playbackGeneration, requestId);
    }

    void closePlaybackSourceSelector() {
        sourceCandidateRequestId++;
        // Mediciones del pulso: lo pendiente se cancela; lo ya medido queda para este canal.
        long pulseBytes = pulseSessionBytes.getAndSet(0);
        if (pulseBytes > 0) {
            Log.i("VibeM3U-Pulse", "menú cerrado · " + pulseBytes + " bytes de listas y pruebas");
        }
        cancelPulseLiveMeasure();
        if (loadingPanel != null) {
            loadingPanel.setTranslationX(0f);
            loadingPanel.setTranslationY(0f);
        }
        if (sourceCandidateContext != null) sourceCandidateContext.cancel();
        sourceCandidateContext = null;
        if (sourceCandidateTask != null) sourceCandidateTask.cancel(true);
        sourceCandidateTask = null;
        sourceCandidates.clear();
        playbackOptions.clear();
        detachSelectorItems();
        sourceActionRunnables.clear();
        selectorBlocks = null;
        selectorBlocksRestore = null;
        selectorBlocksOpening = false;
        sourceCandidateFocusIndex = -1;
        sourceSelectorCloseFocused = false;
        if (sourceSelectorOptions != null) sourceSelectorOptions.removeAllViews();
        if (sourceSelectorOverlay != null) sourceSelectorOverlay.setVisibility(View.GONE);
        updateDiagnosticsVisibility();
    }
}
