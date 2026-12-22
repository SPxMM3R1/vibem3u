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
        minimalFocusActions = false;
        minimalFocusOpening = true;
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
    // sobre un difuminado, sin paneles ni tarjetas. Líneas lógicas: la escala, la señal o
    // versión en línea y las acciones. ◀ ▶ recorre la línea, ▲ ▼ salta a la opción más
    // cercana de la línea de arriba o de abajo, OK aplica.
    // sourceCandidateViews conserva el orden de playbackOptions y después las acciones.

    static final int MINIMAL_GROUP_OPTIONS = 0;
    static final int MINIMAL_GROUP_ACTIONS = 1;
    /** Por índice de sourceCandidateViews: grupo lógico y línea visual. */
    final List<Integer> minimalItemGroup = new ArrayList<>();
    final List<Integer> minimalItemLine = new ArrayList<>();
    int minimalLineCount;


    void beginMinimalSelector() {
        sourceSelectorOptions.removeAllViews();
        sourceCandidateViews.clear();
        sourceActionRunnables.clear();
        minimalItemGroup.clear();
        minimalItemLine.clear();
        minimalLineCount = 0;
        screensMode = false;
        screensQualities.clear();
        screensSignals.clear();
        sourceSelectorCloseFocused = false;
        resetProviderStage();
        pulsePlayingVariant = "";
        minimalHeroFallbackTitle = "";
        pulseFitAttempts = 0;
        inlineFitAttempts = 0;
    }

    // Escenario (0.6.22, mockup «F2» aprobado) al rediseño aprobado (paso 1: posiciones, textos
    // y velo; paso 2: Señales y TvVoo como una sola pieza de barras finas; mockups
    // `07-navegacion-selector`/`07-nav-nav-senales`, medidas en `selector_pulsos.py`): el
    // selector moderno es una franja abajo con el lenguaje del OSD. Líneas base desde el borde
    // inferior: subtítulos, marcas y línea técnica a 24 dp; valores de Calidad a 37; acciones
    // a 48; encabezados de bloque a 61; calidad grande a 85; etiqueta superior a 121. Son
    // líneas base, no bordes: cada margen descuenta la bajada de la letra (descent ≈ 0,244 ×
    // tamaño, redondeado). Contenido a 32 dp de la izquierda y a 36 del borde derecho (ver
    // source_selector_overlay.xml). Las teclas/foco siguen como hoy (paso 3).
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

    /** Una opción de texto en línea: título (con su detalle tenue); en uso, en cian. */
    View minimalOption(CharSequence title, boolean inUse, boolean off, boolean danger, float titleSp) {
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
        titleView.setIncludeFontPadding(false);
        titleView.setSingleLine(true);
        int restColor = danger ? 0xFFFF9A9A : inUse ? SELECTOR_IN_USE : 0x9EFFFFFF;
        titleView.setTextColor(restColor);
        titleView.setShadowLayer(dp(3), 0, dp(1), 0x73000000);
        titleLine.addView(titleView);
        // WRAP_CONTENT: con MATCH_PARENT la línea de foco tomaba el ancho del contenedor.
        box.addView(titleLine, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        View underline = minimalUnderline();
        box.addView(underline, minimalUnderlineParams());
        if (off) box.setAlpha(0.4f);
        box.setTag(R.id.source_selector_options, (View.OnFocusChangeListener) (view, focused) -> {
            titleView.setTextColor(focused ? (danger ? 0xFFFFB4B4 : 0xFFFFFFFF) : restColor);
            titleView.setTypeface(null, focused
                    ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            // Animaciones B: la línea viaja desde la opción anterior y la opción (texto y línea
            // juntos) crece.
            Motion.focusLine(underline, focused);
            Motion.focusScale(box, focused, Motion.FOCUS_SCALE);
        });
        return box;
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
        titleView.setIncludeFontPadding(false);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        if (width > 0) titleView.setMaxWidth(Math.max(1, width - dp(9)));
        int restColor = inUse ? SELECTOR_IN_USE : 0x9EFFFFFF;
        int restSubColor = inUse ? 0xCC00B8D9 : 0x6BFFFFFF;
        titleView.setTextColor(restColor);
        titleView.setShadowLayer(dp(3), 0, dp(1), 0x73000000);
        text.addView(titleView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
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
        // Línea base del valor a la del subtítulo: 13 dp (37→24) = bajada del valor (3 dp)
        // + este margen + subida del subtítulo (6 dp).
        subParams.topMargin = dp(4);
        text.addView(subtitleView, subParams);
        View underline = minimalUnderline();
        text.addView(underline, minimalUnderlineParams());
        box.addView(text, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        if (off) box.setAlpha(0.4f);
        box.setTag(R.id.source_selector_options, (View.OnFocusChangeListener) (view, focused) -> {
            titleView.setTextColor(focused ? 0xFFFFFFFF : restColor);
            titleView.setTypeface(null, focused
                    ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
            subtitleView.setTextColor(focused ? 0xA6FFFFFF : restSubColor);
            Motion.focusLine(underline, focused);
            Motion.focusScale(text, focused, Motion.FOCUS_SCALE);
        });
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
    /** Bajada de la letra de la marca (6,5 sp ≈ 1,5 dp): de su línea base al borde de la caja. */
    static final float PULSE_MARK_DESCENT_DP = 1.5f;
    static final int PULSE_COLOR_REST = 0x42FFFFFF;       // blanco 26 %
    static final int PULSE_COLOR_NONE = 0x24FFFFFF;       // blanco 14 % (sin señal / probando)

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
                if (item.focused) showFocusedBarHero(item);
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
     * Alto, ancho, color y marca de una columna de barras finas. Con foco, blanco 100 %; en
     * uso, cian; el resto, blanco 26 %. Sin señal (y «Probando…» en TvVoo), blanco 14 % aunque
     * tenga el foco, como en el mockup. La marca va del color de su barra y nunca ensancha la
     * caja de 9 dp: si las marcas de la en uso y del foco se pisarían, va solo la del foco
     * (`SelectorPulseModel.pulseMarkVisible`).
     */
    void refreshPulseColumn(List<SelectorPulseModel.PulseBar> items) {
        int focusedPosition = -1;
        int inUsePosition = -1;
        int maxKbps = 1;
        for (SelectorPulseModel.PulseBar item : items) {
            if (item.focused) focusedPosition = item.position;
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
            color = dimNone ? PULSE_COLOR_NONE
                    : item.focused ? 0xFFFFFFFF
                    : item.inUse ? SELECTOR_IN_USE : PULSE_COLOR_REST;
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
            // caja de 9 dp se corre a la izquierda hasta el centro real de la barra. En un
            // FrameLayout el margen solo corre la mitad, por eso se compensa a la derecha.
            if (item.tag.getLayoutParams() instanceof FrameLayout.LayoutParams) {
                FrameLayout.LayoutParams tagParams =
                        (FrameLayout.LayoutParams) item.tag.getLayoutParams();
                int offset = Math.round(
                        (dp(SelectorPulseModel.PULSE_PITCH_DP) - dp(widthDp)) / 2f);
                if (tagParams.leftMargin != -offset || tagParams.rightMargin != offset) {
                    tagParams.leftMargin = -offset;
                    tagParams.rightMargin = offset;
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

    /** Ancho total del contenido de barras: 4 dp para que la primera marca no se corte. */
    int pulseContentWidth(int bars) {
        if (bars <= 0) return dp(6);
        return dp(4) + bars * dp(SelectorPulseModel.PULSE_PITCH_DP) + dp(2);
    }

    /** Fila de barras con base común; las marcas pueden salir de su caja sin correr a nadie. */
    LinearLayout newPulseRow() {
        LinearLayout row = new LinearLayout(this);
        row.setBaselineAligned(false);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.BOTTOM);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        row.setPaddingRelative(dp(4), 0, dp(2), 0);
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

    /** Rótulo de columna de barras sobre la caja de 18,5 dp: línea base del encabezado a 61 dp. */
    LinearLayout.LayoutParams pulseLabelParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(6);
        return params;
    }

    /** La tiene el foco una barra de alguna columna (para no pisar el grande al cambiar). */
    boolean anyPulseBarFocused() {
        for (SelectorPulseModel.PulseBar item : pulseBars) if (item.focused) return true;
        for (SelectorPulseModel.PulseBar item : tvvooBars) if (item.focused) return true;
        return false;
    }

    void onPulseBarFocused(SelectorPulseModel.PulseBar item) {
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
                        if (item.focused) {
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
                    if (bar.focused) showFocusedBarHero(bar);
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
        tagParams.rightMargin = markOffset;
        box.addView(tag, tagParams);
        box.setTag(R.id.source_selector_options, (View.OnFocusChangeListener) (view, focused) -> {
            item.focused = focused;
            if (item.tvvoo) refreshTvvooBars(); else refreshPulseBars();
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

    View minimalUnderline() {
        View underline = new View(this);
        underline.setBackgroundColor(0xFFFFFFFF);
        underline.setVisibility(View.INVISIBLE);
        return underline;
    }

    LinearLayout.LayoutParams minimalUnderlineParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(1.5f));
        params.topMargin = dp(4);
        return params;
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

    /** Foco, clic y línea lógica (para ▲ ▼ y ◀ ▶) de una opción del selector. */
    void registerMinimalItem(View item, int group, Runnable click, int line) {
        final int viewIndex = sourceCandidateViews.size();
        final View.OnFocusChangeListener visual =
                (View.OnFocusChangeListener) item.getTag(R.id.source_selector_options);
        item.setOnFocusChangeListener((view, focused) -> {
            if (visual != null) visual.onFocusChange(view, focused);
            if (focused) {
                sourceCandidateFocusIndex = viewIndex;
                sourceSelectorCloseFocused = false;
                minimalFocusActions = group == MINIMAL_GROUP_ACTIONS;
            }
        });
        item.setOnClickListener(view -> click.run());
        sourceCandidateViews.add(item);
        minimalItemGroup.add(group);
        minimalItemLine.add(line);
        minimalLineCount = Math.max(minimalLineCount, line + 1);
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
            sourceSelectorOptions.addView(minimalSectionLabel(ladderHeader), screensLabelParams());
        }
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.BOTTOM);
        stageLadder = new LinearLayout(this);
        stageLadder.setOrientation(LinearLayout.HORIZONTAL);
        top.addView(stageLadder, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        top.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        stageRight = new LinearLayout(this);
        stageRight.setOrientation(LinearLayout.VERTICAL);
        stageRight.setGravity(Gravity.END);
        // La técnica (10 sp) comparte línea base con los subtítulos (24 dp): bajo su letra
        // queda la bajada de 2 dp, y la escala deja 8 dp bajo su línea base (bajada 2 + línea
        // de foco 4+2); este relleno iguala ambas líneas base.
        stageRight.setPadding(0, 0, 0, dp(6));
        stageActions = new LinearLayout(this);
        stageActions.setOrientation(LinearLayout.HORIZONTAL);
        stageActions.setGravity(Gravity.BOTTOM);
        stageRight.addView(stageActions, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        top.addView(stageRight, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        sourceSelectorOptions.addView(top, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        // Arriba, no centrado: la línea de foco cuelga bajo cada opción y no debe cortarse.
        stageBottom = new LinearLayout(this);
        stageBottom.setOrientation(LinearLayout.HORIZONTAL);
        stageBottom.setGravity(Gravity.TOP);
        stageInline = new LinearLayout(this);
        stageInline.setOrientation(LinearLayout.HORIZONTAL);
        stageInline.setGravity(Gravity.TOP);
        if (!AppStrings.isBlank(inlineLabel)) {
            LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            labelParams.setMarginEnd(dp(17));
            labelParams.topMargin = dp(2.5f);
            stageInline.addView(minimalSectionLabel(inlineLabel), labelParams);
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
     * Con el foco en las acciones, los repintados lo mantienen allí.
     */
    boolean minimalFocusActions;
    /**
     * Al abrir, el foco empieza en la señal (0.6.58, pedido del usuario: «el foco al principio esté
     * en la calidad de señal»; antes, en las acciones) y sigue allí hasta que se aprieta una flecha.
     */
    boolean minimalFocusOpening;

    /** Primera acción («Cambio automático» u «Ocultar en esta TV»), o -1 si no hay. */
    int firstMinimalAction() {
        return minimalFocusActions ? minimalItemGroup.indexOf(MINIMAL_GROUP_ACTIONS) : -1;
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

    /** Mantiene el color de la opción al perder el foco (atención en cian). */
    void tintMinimalOption(View option, int color) {
        LinearLayout box = (LinearLayout) option;
        LinearLayout titleLine = (LinearLayout) box.getChildAt(0);
        TextView titleView = (TextView) titleLine.getChildAt(0);
        View underline = box.getChildAt(1);
        titleView.setTextColor(color);
        option.setTag(R.id.source_selector_options, (View.OnFocusChangeListener) (view, focused) -> {
            titleView.setTextColor(focused ? 0xFFFFFFFF : color);
            titleView.setTypeface(null, focused ? android.graphics.Typeface.BOLD
                    : android.graphics.Typeface.NORMAL);
            Motion.focusLine(underline, focused);
            Motion.focusScale(option, focused, Motion.FOCUS_SCALE);
        });
    }

    /** «Promover a principal» y luego «Ocultar en esta TV · Papelera». */
    void minimalActions(int line) {
        Channel channel = playbackChannel;
        if (channel == null || stageActions == null || stageRight == null) return;
        Channel manualBackup = manualDirectBackup(channel);
        if (manualBackup != null) {
            View promote = minimalOption(getString(R.string.source_selector_promote), false, false,
                    false, TYPE_ACTION_SP);
            tintMinimalOption(promote, 0xFF5FD4F4);
            View trashBackup = minimalOption(getString(R.string.source_selector_trash_backup), false, false,
                    true, TYPE_ACTION_SP);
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
            registerMinimalItem(promote, MINIMAL_GROUP_ACTIONS, click, line);
            Runnable trashClick = () -> confirmTrashBackup(channel, manualBackup);
            sourceActionRunnables.add(trashClick);
            registerMinimalItem(trashBackup, MINIMAL_GROUP_ACTIONS, trashClick, line);
        }
        List<View> items = new ArrayList<>();
        List<Runnable> clicks = new ArrayList<>();
        items.add(minimalOption(getString(R.string.channel_hide_title), false, false, false, TYPE_ACTION_SP));
        clicks.add(() -> hideChannelOnThisTv(channel));
        items.add(minimalOption(getString(R.string.source_selector_trash_short), false, false, true, TYPE_ACTION_SP));
        clicks.add(() -> confirmTrashChannel(channel));
        for (int index = 0; index < items.size(); index++) {
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (index > 0) params.setMarginStart(dp(17));
            stageActions.addView(items.get(index), params);
            sourceActionRunnables.add(clicks.get(index));
            registerMinimalItem(items.get(index), MINIMAL_GROUP_ACTIONS, clicks.get(index), line);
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
        if (stageTechView == null || stageTechView.getParent() != stageRight) {
            attachStageTech();
            return;
        }
        setTextIfChanged(stageTechView, line == null ? "" : line);
    }

    /**
     * La línea técnica va a la derecha, bajo las acciones y sobre la misma línea base que los
     * subtítulos (24 dp): de la línea base de las acciones (48) a la suya hay 24 dp = bajada
     * efectiva de la acción (3 + línea de foco 4+2) + este margen (6) + subida de la técnica (9).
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
        params.topMargin = dp(6);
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
        sourceSelectorStatus.setText(TextUtils.join(" · ", parts));
        ViewGroup.LayoutParams statusParams = sourceSelectorStatus.getLayoutParams();
        if (statusParams instanceof LinearLayout.LayoutParams) {
            ((LinearLayout.LayoutParams) statusParams).setMarginStart(parts.isEmpty() ? 0 : dp(11));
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
        sourceSelectorTitle.setText(!AppStrings.isBlank(hero)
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
            stageInline.setPadding(0, 0, 0, dp(6.5f));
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
                registerMinimalItem(view, MINIMAL_GROUP_OPTIONS, () -> selectPlaybackOption(optionIndex),
                        hasQualities ? 1 : 0);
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
                                !candidate.isAvailable(), false, TYPE_INLINE_SP);
                if (option.selected) inUseSource = shortName;
            } else {
                ladder = true;
                view = minimalSegment(SelectorLabels.qualityTitle(option),
                        option.automatic ? getString(R.string.source_selector_screens_auto_detail)
                                : SelectorLabels.qualitySubtitle(option),
                        option.selected, false, segment);
            }
            stageAdd(view, ladder, segment);
            registerMinimalItem(view, MINIMAL_GROUP_OPTIONS, () -> selectPlaybackOption(optionIndex), ladder ? 0 : 1);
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
        int focusIndex = 0;
        for (int index = 0; index < playbackOptions.size(); index++) {
            if (playbackOptions.get(index).selected && minimalItemLine.get(index) == 0) {
                focusIndex = index;
                break;
            }
        }
        int action = firstMinimalAction();
        if (!minimalFocusOpening && action >= 0) focusIndex = action;
        if (!sourceCandidateViews.isEmpty()) {
            sourceCandidateFocusIndex = Math.min(focusIndex, sourceCandidateViews.size() - 1);
            sourceCandidateViews.get(sourceCandidateFocusIndex).requestFocus();
        }
    }

    // Pantallas (nombre histórico del modo con calidades + señales): las calidades van como
    // fila de texto (valor a 37 dp y subtítulo a 24, a 19 dp entre opciones; rediseño aprobado,
    // paso 1. Antes eran contornos anidados, 0.6.54). Señales y TvVoo van en barras finas
    // (paso 2). Cada grupo con su rótulo, a 44 dp entre columnas.
    // ▲▼ recorre las calidades (y «Auto»); ◀▶ pasa de grupo, como hoy (paso 3).
    boolean screensMode;
    /** Índices (en sourceCandidateViews) de las calidades, de la más grande a «Auto». */
    final List<Integer> screensQualities = new ArrayList<>();
    /** Índices de las barras visibles de las otras señales, de izquierda a derecha. */
    final List<Integer> screensSignals = new ArrayList<>();

    void renderMinimalScreens(boolean pulse, int sourceCount) {
        ensurePulseChannel(playbackChannel == null ? ""
                : PlaybackPreferences.channelIdentity(playbackChannel));
        minimalStage("", null);
        screensMode = true;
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
        // De la más grande a la más chica queda el orden de ▲▼ (screensQualities).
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
            calidadColumn.addView(minimalSectionLabel(getString(R.string.source_selector_quality_title)),
                    screensLabelParams());
            calidadRow = new LinearLayout(this);
            calidadRow.setOrientation(LinearLayout.HORIZONTAL);
            calidadRow.setGravity(Gravity.BOTTOM);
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
            // Las marcas comparten línea base con los subtítulos (24 dp): bajo la marca va su
            // bajada (1,5 dp) y este relleno iguala ambas bases con el margen del panel.
            signals.setPadding(0, 0, 0, dp(6.5f));
            pulseRow = newPulseRow();
            // Ya medida la fila, las barras se ajustan a su alto (ver refreshPulseBars).
            pulseRow.post(this::refreshPulseBars);
            signalsScroller = pulseScroller(pulseRow);
            signalsScroller.setMinimumHeight(pulseBoxHeight());
            signals.addView(signalsScroller, new LinearLayout.LayoutParams(
                    pulseContentWidth(directCount), 0, 1f));
            LinearLayout.LayoutParams signalsParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT);
            signalsParams.setMarginStart(calidadVisible ? dp(44) : 0);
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
            column.setPadding(0, 0, 0, dp(6.5f));
            versionHeader = minimalSectionLabel("");
            column.addView(versionHeader, pulseLabelParams());
            tvvooRow = newPulseRow();
            tvvooRow.post(this::refreshTvvooBars);
            tvvooScroller = pulseScroller(tvvooRow);
            tvvooScroller.setMinimumHeight(pulseBoxHeight());
            column.addView(tvvooScroller, new LinearLayout.LayoutParams(
                    pulseContentWidth(versionCount), 0, 1f));
            LinearLayout.LayoutParams columnParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT);
            columnParams.setMarginStart(dp(bars || calidadVisible ? 44 : 0));
            stageLadder.addView(column, columnParams);
        }

        // Registro en el orden de playbackOptions (selectFocusedSource usa ese índice).
        int sourcePosition = 0;
        int versionPosition = 0;
        for (int index = 0; index < playbackOptions.size(); index++) {
            final int optionIndex = index;
            PlaybackOption option = playbackOptions.get(index);
            View view;
            if (option.sourceCandidate != null && providerMode && !SelectorPulseModel.isDirectSignal(option.sourceCandidate)) {
                ResolvedPlaybackCandidate candidate = option.sourceCandidate;
                view = tvvooBar(versionPosition++, candidate, option.selected,
                        providerPending && !candidate.isAvailable());
                tvvooRow.addView(view, new LinearLayout.LayoutParams(
                        dp(SelectorPulseModel.PULSE_PITCH_DP),
                        LinearLayout.LayoutParams.WRAP_CONTENT));
                screensVersions.add(sourceCandidateViews.size());
            } else if (option.sourceCandidate != null) {
                final int barPosition = sourcePosition++;
                view = pulseBar(barPosition, option.sourceCandidate.getVariantId(), option.selected);
                LinearLayout.LayoutParams barParams = new LinearLayout.LayoutParams(
                        dp(SelectorPulseModel.PULSE_PITCH_DP),
                        LinearLayout.LayoutParams.WRAP_CONTENT);
                pulseRow.addView(view, barParams);
                screensSignals.add(sourceCandidateViews.size());
            } else {
                boolean inUse = option.automatic ? automatic && inUseQuality < 0 : index == inUseQuality;
                view = minimalSegment(screenTitle(option),
                        option.automatic ? getString(R.string.source_selector_screens_auto_detail)
                                : SelectorLabels.qualitySubtitle(option),
                        inUse, false, stageSegmentWidth(Math.max(1, order.size() + 1)));
                views.put(index, view);
            }
            registerMinimalItem(view, MINIMAL_GROUP_OPTIONS, () -> selectPlaybackOption(optionIndex), 0);
        }
        if (calidadVisible) {
            // «Auto» primero y las calidades de menor a mayor, a 19 dp entre opciones.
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
            }
        }
        screensQualities.addAll(order);
        if (autoIndex >= 0) screensQualities.add(autoIndex);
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
        int focusIndex = minimalFocusOpening ? screensOpeningFocus() : firstMinimalAction();
        if (focusIndex < 0) focusIndex = screensFocusedQuality();
        if (focusIndex < 0) focusIndex = minimalItemGroup.indexOf(MINIMAL_GROUP_ACTIONS);
        if (focusIndex >= 0 && focusIndex < sourceCandidateViews.size()) {
            sourceCandidateFocusIndex = focusIndex;
            sourceCandidateViews.get(focusIndex).requestFocus();
        }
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
    /** Índices (en sourceCandidateViews) de las barras de TvVoo, de izquierda a derecha. */
    final List<Integer> screensVersions = new ArrayList<>();
    TextView versionHeader;
    int versionTotal;
    int focusedVersion = -1;

    /** Reinicia lo propio de proveedores y de las columnas de barras al armar de nuevo. */
    void resetProviderStage() {
        providerMode = false;
        screensVersions.clear();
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
    }

    /**
     * Bajo un encabezado de bloque (línea base a 61 dp; el valor va a 37): 24 dp = bajada del
     * encabezado (2 dp) + este margen (11) + subida del valor de 12 sp (11).
     */
    LinearLayout.LayoutParams screensLabelParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(11);
        return params;
    }

    /**
     * Navegación de las pantallas: ▲▼ entre calidades (y «Auto»); ◀▶ dan la vuelta (0.6.58, pedido del
     * usuario: desde la señal, «a la derecha me voy a la resolución» y «hacia la izquierda… hacia
     * eliminación»): señales → calidades → acciones → señales. Devuelve false si no hay a dónde ir.
     */
    boolean moveScreens(int dx, int dy) {
        minimalFocusOpening = false;
        int current = sourceCandidateFocusIndex;
        if (current < 0 || current >= sourceCandidateViews.size()) return false;
        List<Integer> actions = new ArrayList<>();
        for (int index = 0; index < minimalItemGroup.size(); index++) {
            if (minimalItemGroup.get(index) == MINIMAL_GROUP_ACTIONS) actions.add(index);
        }
        // Vuelta con ▶: señales → versiones TvVoo → calidades → acciones → señales (◀, al revés).
        List<List<Integer>> groups = new ArrayList<>();
        for (List<Integer> group : java.util.Arrays.asList(screensSignals, screensVersions, screensQualities, actions)) {
            if (!group.isEmpty()) groups.add(group);
        }
        int groupIndex = -1;
        for (int index = 0; index < groups.size() && groupIndex < 0; index++) {
            if (groups.get(index).contains(current)) groupIndex = index;
        }
        if (groupIndex < 0) return false;
        List<Integer> group = groups.get(groupIndex);
        int position = group.indexOf(current);
        boolean vertical = group == screensQualities || group == screensVersions;
        int target = -1;
        if (dy != 0) {
            if (vertical) {
                int next = position + dy;
                if (next >= 0 && next < group.size()) target = group.get(next);
            } else if (group == actions && dy < 0) {
                target = screensFocusedQuality();
            }
        } else if (dx != 0) {
            if (!vertical) {
                int next = position + dx;
                if (next >= 0 && next < group.size()) target = group.get(next);
            }
            if (target < 0 && groups.size() > 1) {
                List<Integer> other = groups.get((groupIndex + dx + groups.size()) % groups.size());
                target = screensEntry(other, dx, actions);
            }
        }
        if (target < 0 || target >= sourceCandidateViews.size()) {
            // Animaciones B: no hay más hacia allá; la opción rebota hacia ese lado.
            if (!minimalFocusOpening) Motion.bump(sourceCandidateViews.get(current), dx * dp(5f), dy * dp(4f));
            return false;
        }
        sourceCandidateViews.get(target).requestFocus();
        return true;
    }

    /** Dónde entra el foco al llegar a un grupo: lo elegido, o el borde por el que se llega. */
    int screensEntry(List<Integer> group, int dx, List<Integer> actions) {
        if (group == screensQualities) return screensFocusedQuality();
        if (group == screensVersions) {
            for (int index : screensVersions) {
                if (playbackOptions.get(index).selected) return index;
            }
            return screensVersions.get(0);
        }
        return dx > 0 ? group.get(0) : group.get(group.size() - 1);
    }

    /** Foco al abrir: lo que suena (versión o señal), la primera señal o, sin señales, la calidad. */
    int screensOpeningFocus() {
        for (int index : screensVersions) {
            if (playbackOptions.get(index).selected) return index;
        }
        for (int index : screensSignals) {
            if (playbackOptions.get(index).selected) return index;
        }
        if (!screensSignals.isEmpty()) return screensSignals.get(0);
        if (!screensVersions.isEmpty()) return screensVersions.get(0);
        return screensFocusedQuality();
    }

    /** Calidad a la que se vuelve desde otro grupo: la elegida («Auto» o una fija), o la primera. */
    int screensFocusedQuality() {
        for (int index : screensQualities) {
            if (playbackOptions.get(index).selected) return index;
        }
        return screensQualities.isEmpty() ? -1 : screensQualities.get(0);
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
            registerMinimalItem(view, MINIMAL_GROUP_OPTIONS, () -> { }, 0);
        }
        stageBottom.setVisibility(View.GONE);
        minimalActions(1);
        fitSourceSelectorList(sourceCandidateViews.size());
        sourceCandidateFocusIndex = minimalFocusOpening ? 0 : Math.max(0, firstMinimalAction());
        if (!sourceCandidateViews.isEmpty()) sourceCandidateViews.get(sourceCandidateFocusIndex).requestFocus();
    }

    /** ◀ ▶ dentro de la misma línea (escala, señal o acciones); false si no hay a dónde ir. */
    boolean moveMinimalHorizontal(int delta) {
        if (screensMode) return moveScreens(delta, 0);
        minimalFocusOpening = false;
        int current = sourceCandidateFocusIndex;
        if (current < 0 || current >= sourceCandidateViews.size()) return false;
        int line = minimalItemLine.get(current);
        // La señal se registra entre las calidades (orden de playbackOptions): se busca la
        // siguiente opción de la misma línea, no la vecina en la lista.
        for (int target = current + delta; target >= 0 && target < sourceCandidateViews.size(); target += delta) {
            if (minimalItemLine.get(target) != line) continue;
            if (!minimalItemGroup.get(target).equals(minimalItemGroup.get(current))) break;
            sourceCandidateViews.get(target).requestFocus();
            return true;
        }
        // Las acciones están a la derecha de la escala (0.6.54, pedido del usuario: «para ir a
        // calidades tengo que apretar hacia la derecha… está muy extraño»): ◀ desde la primera
        // acción va a la última opción de la escala y ▶ desde el final de la escala, a las acciones.
        boolean fromActions = minimalItemGroup.get(current) == MINIMAL_GROUP_ACTIONS;
        int target = -1;
        if (fromActions && delta < 0) {
            for (int index = 0; index < sourceCandidateViews.size(); index++) {
                if (minimalItemGroup.get(index) == MINIMAL_GROUP_OPTIONS && minimalItemLine.get(index) == 0) target = index;
            }
        } else if (!fromActions && delta > 0 && line == 0) {
            target = minimalItemGroup.indexOf(MINIMAL_GROUP_ACTIONS);
        } else if (!fromActions && delta < 0 && line == 0) {
            // Da la vuelta (0.6.58): ◀ desde el inicio de la escala va a «Papelera».
            target = minimalItemGroup.lastIndexOf(MINIMAL_GROUP_ACTIONS);
        } else if (fromActions && delta > 0) {
            for (int index = 0; index < sourceCandidateViews.size() && target < 0; index++) {
                if (minimalItemGroup.get(index) == MINIMAL_GROUP_OPTIONS && minimalItemLine.get(index) == 0) target = index;
            }
        }
        if (target < 0) return false;
        sourceCandidateViews.get(target).requestFocus();
        return true;
    }
    /** ▲ ▼ a la opción más cercana en horizontal de la línea vecina. */
    void moveMinimalVertical(int delta) {
        minimalFocusOpening = false;
        if (screensMode) {
            moveScreens(0, delta);
            return;
        }
        int current = sourceCandidateFocusIndex;
        if (current < 0 || current >= sourceCandidateViews.size()) {
            if (!sourceCandidateViews.isEmpty()) sourceCandidateViews.get(0).requestFocus();
            return;
        }
        int targetLine = minimalItemLine.get(current) + delta;
        if (targetLine < 0 || targetLine >= minimalLineCount) return;
        View from = sourceCandidateViews.get(current);
        int[] location = new int[2];
        from.getLocationOnScreen(location);
        float center = location[0] + from.getWidth() / 2f;
        int best = -1;
        float bestDistance = Float.MAX_VALUE;
        for (int index = 0; index < sourceCandidateViews.size(); index++) {
            if (minimalItemLine.get(index) != targetLine) continue;
            View candidate = sourceCandidateViews.get(index);
            candidate.getLocationOnScreen(location);
            float distance = Math.abs(location[0] + candidate.getWidth() / 2f - center);
            if (distance < bestDistance) {
                bestDistance = distance;
                best = index;
            }
        }
        if (best >= 0) sourceCandidateViews.get(best).requestFocus();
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
        sourceCandidateViews.clear();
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
        sourceCandidateViews.clear();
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
            sourceCandidateViews.clear();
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
    void moveSourceSelectorFocus(int delta) {
        if (!isSourceSelectorVisible()) return;
        boolean hasClose = sourceSelectorCloseButton.getVisibility() == View.VISIBLE;
        if (sourceCandidateViews.isEmpty()) {
            if (!hasClose) return;
            sourceSelectorCloseFocused = true;
            sourceSelectorCloseButton.requestFocus();
            return;
        }
        int size = sourceCandidateViews.size() + (hasClose ? 1 : 0);
        int index = sourceSelectorCloseFocused
                ? sourceCandidateViews.size()
                : Math.max(0, sourceCandidateFocusIndex);
        index = (index + delta % size + size) % size;
        if (index == sourceCandidateViews.size()) {
            sourceSelectorCloseFocused = true;
            sourceSelectorCloseButton.requestFocus();
        } else {
            sourceSelectorCloseFocused = false;
            sourceCandidateFocusIndex = index;
            sourceCandidateViews.get(index).requestFocus();
        }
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
        sourceCandidateViews.clear();
        sourceActionRunnables.clear();
        sourceCandidateFocusIndex = -1;
        sourceSelectorCloseFocused = false;
        if (sourceSelectorOptions != null) sourceSelectorOptions.removeAllViews();
        if (sourceSelectorOverlay != null) sourceSelectorOverlay.setVisibility(View.GONE);
        updateDiagnosticsVisibility();
    }
}
