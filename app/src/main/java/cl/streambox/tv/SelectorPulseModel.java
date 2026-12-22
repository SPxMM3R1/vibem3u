package cl.streambox.tv;

import android.view.View;
import android.widget.TextView;

import java.net.URI;
import java.util.Collections;
import java.util.Map;

/**
 * Piezas puras del pulso del selector: números de barra, calidad de la sonda
 * y lo que se sabe de cada señal directa. Sin estado de la pantalla.
 */
final class SelectorPulseModel {
    private SelectorPulseModel() {
    }

    static boolean isDirectSignal(ResolvedPlaybackCandidate candidate) {
        return candidate != null && candidate.getVariantId().startsWith("direct-");
    }

    /** «P» para la principal y «09» para el respaldo 9. */
    static String pulseNumber(int position) {
        return position == 0 ? "P" : String.format(java.util.Locale.ROOT, "%02d", position);
    }

    // Barras finas (rediseño aprobado, paso 2; mockup `07-navegacion-selector`): una por
    // versión, 9 dp de inicio a inicio, la más alta 18,5 dp. 1 px del mockup = 0,5 dp.
    static final float PULSE_PITCH_DP = 9f;
    static final float PULSE_BAR_WIDTH_DP = 1.5f;
    static final float PULSE_NO_SIGNAL_WIDTH_DP = 1f;
    static final float PULSE_NO_SIGNAL_HEIGHT_DP = 3f;
    static final float PULSE_UNMEASURED_HEIGHT_DP = 5f;
    static final float PULSE_MAX_HEIGHT_DP = 18.5f;

    /**
     * Alto (dp) de una barra de TvVoo según su resolución medida: TvVoo no entrega bitrate,
     * así que el alto es la calidad. Sin dato, 5 dp; no disponible, como «sin señal» (3 dp);
     * mientras responde («Probando…»), 5 dp.
     */
    static float tvvooBarHeightDp(int height, boolean available, boolean pending) {
        if (pending) return PULSE_UNMEASURED_HEIGHT_DP;
        if (!available) return PULSE_NO_SIGNAL_HEIGHT_DP;
        if (height >= 1080) return PULSE_MAX_HEIGHT_DP;
        if (height >= 720) return 13f;
        if (height >= 480) return 9f;
        return height > 0 ? 6f : PULSE_UNMEASURED_HEIGHT_DP;
    }

    /** Marca de una versión de TvVoo: el código del país en mayúsculas («UK», «DE»), o nada. */
    static String pulseCountryMark(String groupCode) {
        if (groupCode == null) return "";
        String code = groupCode.trim();
        return code.isEmpty() ? "" : code.toUpperCase(java.util.Locale.ROOT);
    }

    /**
     * La marca bajo la barra solo va en la que está en uso y en la que tiene el foco. Si ambas
     * marcas quedan vecinas (9 dp entre centros, se pisarían), se muestra solo la del foco.
     * {@code focusedPosition} es -1 cuando el foco está en otra columna.
     */
    static boolean pulseMarkVisible(int position, int inUsePosition, int focusedPosition) {
        if (position == focusedPosition) return true;
        if (position != inUsePosition) return false;
        return focusedPosition < 0 || Math.abs(inUsePosition - focusedPosition) > 1;
    }

    static PublishedDirectBackups.Quality pulseProbeQuality(HlsStreamValidator.PulseProbe probe) {
        return new PublishedDirectBackups.Quality(
                probe.height,
                probe.declaredKbps,
                probe.fps,
                probe.ok,
                true,
                false,
                false,
                probe.declaredKbps > 0,
                false,
                probe.codec
        );
    }

    /** Lo que se sabe de una señal directa; se reutiliza mientras siga fresco. */
    static final class PulseEntry {
        final URI playbackUri;
        final Map<String, String> headers;
        HlsStreamValidator.PulseProbe probe;
        PublishedDirectBackups.Quality probeQuality;
        PublishedDirectBackups.Quality measured;
        long probedAt;
        long measuredAt;
        long bytes;

        PulseEntry(URI playbackUri, Map<String, String> headers) {
            this.playbackUri = playbackUri;
            this.headers = headers == null ? Collections.emptyMap() : headers;
        }
    }

    /** Una barra del pulso y lo que se sabe de su señal. */
    static final class PulseBar {
        final int position;
        final String variant;
        final boolean inUse;
        final View bar;
        final TextView tag;
        final android.graphics.drawable.GradientDrawable shape;
        /** TvVoo (paso 2): la misma pieza de barras, sin medición de bitrate. */
        final boolean tvvoo;
        /** Texto de la marca bajo la barra («P», «07», «UK»); vacío si no hay marca. */
        final String mark;
        /** Candidata de TvVoo (su calidad medida y disponibilidad); null en directas. */
        final ResolvedPlaybackCandidate candidate;
        /** TvVoo aún sin responder («Probando…»). */
        final boolean pending;
        /** Alto medido de la versión de TvVoo (líneas); 0 si no se sabe. */
        int tvvooHeight;
        /** Scroller horizontal de su columna, para dejar la barra con foco a la vista. */
        android.widget.HorizontalScrollView scroller;
        PublishedDirectBackups.Quality quality;
        boolean focused;

        PulseBar(int position, String variant, boolean inUse, View bar, TextView tag,
                android.graphics.drawable.GradientDrawable shape) {
            this(position, variant, inUse, bar, tag, shape, false,
                    pulseNumber(position), null, false);
        }

        PulseBar(int position, String variant, boolean inUse, View bar, TextView tag,
                android.graphics.drawable.GradientDrawable shape,
                boolean tvvoo, String mark, ResolvedPlaybackCandidate candidate, boolean pending) {
            this.position = position;
            this.variant = variant;
            this.inUse = inUse;
            this.bar = bar;
            this.tag = tag;
            this.shape = shape;
            this.tvvoo = tvvoo;
            this.mark = mark == null ? "" : mark;
            this.candidate = candidate;
            this.pending = pending;
        }
    }
}
