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
        PublishedDirectBackups.Quality quality;
        boolean focused;

        PulseBar(int position, String variant, boolean inUse, View bar, TextView tag,
                android.graphics.drawable.GradientDrawable shape) {
            this.position = position;
            this.variant = variant;
            this.inUse = inUse;
            this.bar = bar;
            this.tag = tag;
            this.shape = shape;
        }
    }
}
