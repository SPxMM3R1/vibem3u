package cl.streambox.tv;

/**
 * Reglas del aviso de mejor calidad de TvVoo (2026-12-05).
 *
 * <p>En HLS en vivo el búfer no puede crecer más allá de la distancia al borde en vivo, así que
 * exigir 8 s fijos dejaba el aviso sin aparecer nunca con los segmentos cortos de Vavoo. Ahora
 * también hay colchón cuando lo bajado ya llega cerca del vivo. Los aplazamientos son por
 * búsqueda: agotarlos no cancela las búsquedas de 2 y 10 minutos.
 */
final class QualityCheckGate {
    /** Búfer cómodo para lanzar la búsqueda sin quitarle ancho de banda al vivo. */
    static final long MIN_BUFFER_MS = 8_000L;
    /** Reserva que se deja entre el búfer y el borde en vivo. */
    static final long LIVE_MARGIN_MS = 4_000L;
    /** Búfer mínimo cerca del vivo, aunque la distancia sea corta. */
    static final long MIN_NEAR_LIVE_BUFFER_MS = 2_000L;
    /** Aplazamientos por búsqueda (12 × 5 s = 1 min). */
    static final int MAX_DEFERRALS = 12;

    private QualityCheckGate() {
    }

    /**
     * ¿Hay colchón para buscar otra versión sin cortar el vivo?
     *
     * @param bufferedMs   duración total en el búfer.
     * @param liveOffsetMs distancia al borde en vivo; {@code 0} (o negativo) si no se sabe.
     */
    static boolean bufferReady(long bufferedMs, long liveOffsetMs) {
        if (bufferedMs >= MIN_BUFFER_MS) return true;
        return liveOffsetMs > 0L
                && bufferedMs >= Math.max(MIN_NEAR_LIVE_BUFFER_MS, liveOffsetMs - LIVE_MARGIN_MS);
    }

    /** Dónde buscar una versión de mayor calidad (2026-12-05). */
    enum SearchTarget {
        /** La fuente actual ya es TvVoo: se busca con el canal que resuelve hoy. */
        ACTUAL,
        /** La fuente actual no es TvVoo: se busca en el respaldo TvVoo del canal. */
        RESPALDO_TVVOO,
        /** No hay nada TvVoo que buscar. */
        NINGUNO
    }

    /**
     * Elige el canal de búsqueda: con una fuente TvVoo se busca donde ya reproduce; si no, en el
     * respaldo TvVoo del canal (antes se salía en silencio y el aviso nunca aparecía).
     */
    static SearchTarget searchTarget(boolean currentIsTvVoo, boolean channelHasTvVoo) {
        if (currentIsTvVoo) return SearchTarget.ACTUAL;
        return channelHasTvVoo ? SearchTarget.RESPALDO_TVVOO : SearchTarget.NINGUNO;
    }

    /**
     * Aplazamientos de una búsqueda. {@link #reset()} al programar cada búsqueda; cuando
     * {@link #deferOne()} devuelve {@code false}, la búsqueda cuenta como hecha y sigue la próxima.
     */
    static final class Deferrals {
        private int count;

        /** Los aplazamientos son por búsqueda, no por canal. */
        void reset() {
            count = 0;
        }

        /** @return {@code true} si aún queda algún reintento; {@code false} si se agotaron. */
        boolean deferOne() {
            return ++count <= MAX_DEFERRALS;
        }
    }
}
