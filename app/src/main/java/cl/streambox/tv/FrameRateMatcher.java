package cl.streambox.tv;

import java.util.List;

/**
 * Sistema › Cambio automático a 50 Hz: decide si el canal es de 50 o de 60 Hz y qué modo de
 * pantalla pedir. Sin clases de Android; {@link DisplayRateSwitcher} aplica el resultado.
 */
final class FrameRateMatcher {
    static final int UNKNOWN = 0;
    static final int HZ_50 = 50;
    static final int HZ_60 = 60;

    /** Lecturas iguales seguidas (una por segundo) si la señal no declara sus cuadros. */
    static final int READINGS_UNDECLARED = 3;
    /** Lecturas iguales seguidas para contradecir una decisión ya tomada. */
    static final int READINGS_TO_CORRECT = 6;

    /** Modo de pantalla que ofrece el equipo. */
    static final class Mode {
        final int id;
        final int width;
        final int height;
        final float hz;

        Mode(int id, int width, int height, float hz) {
            this.id = id;
            this.width = width;
            this.height = height;
            this.hz = hz;
        }
    }

    private long source = Long.MIN_VALUE;
    private int decided;
    private int lastDeclared;
    private int candidate;
    private int readings;
    private boolean corrected;

    /**
     * 25 y 50 van a 50 Hz: una señal 1080i50 informa uno u otro según si el equipo entrega cuadros
     * o campos. 24, 30 y 60 (y sus variantes 23,98/29,97/59,94) van a 60 Hz, como siempre.
     * Un ritmo intermedio, por cuadros perdidos, no decide nada.
     */
    static int familyOf(float fps) {
        if (Math.abs(fps - 25f) <= 0.5f || Math.abs(fps - 50f) <= 1f) return HZ_50;
        if (Math.abs(fps - 24f) <= 0.4f || Math.abs(fps - 30f) <= 0.6f
                || Math.abs(fps - 60f) <= 1.2f) return HZ_60;
        return UNKNOWN;
    }

    /**
     * @param source   cambia con cada apertura; la decisión empieza de cero
     * @param declared cuadros que declara la señal, o 0
     * @param measured cuadros medidos sin redondear, o 0
     * @return {@link #HZ_50}, {@link #HZ_60} o {@link #UNKNOWN} (dejar la pantalla como está)
     */
    int update(long source, float declared, float measured) {
        if (source != this.source) {
            this.source = source;
            decided = UNKNOWN;
            lastDeclared = UNKNOWN;
            corrected = false;
            clearCandidate();
        }
        int declaredFamily = familyOf(declared);
        if (declaredFamily != UNKNOWN && declaredFamily != lastDeclared) {
            lastDeclared = declaredFamily;
            decided = declaredFamily;
            corrected = false;
            clearCandidate();
            return decided;
        }
        int measuredFamily = familyOf(measured);
        // 24 medidos en una señal de 25 son cuadros perdidos, no otra frecuencia.
        if (decided == HZ_50 && measured < 27f) measuredFamily = UNKNOWN;
        if (measuredFamily == UNKNOWN || measuredFamily == decided || corrected) {
            clearCandidate();
            return decided;
        }
        if (measuredFamily != candidate) {
            candidate = measuredFamily;
            readings = 0;
        }
        readings++;
        if (readings >= (decided == UNKNOWN ? READINGS_UNDECLARED : READINGS_TO_CORRECT)) {
            // Una sola corrección por apertura: la pantalla nunca queda yendo y viniendo.
            corrected = decided != UNKNOWN;
            decided = measuredFamily;
            clearCandidate();
        }
        return decided;
    }

    private void clearCandidate() {
        candidate = UNKNOWN;
        readings = 0;
    }

    /** 50 Hz sirve con 50 o 100; 60 Hz, con 59,94, 60 o 120. */
    static boolean fits(float hz, int family) {
        for (int times = 1; times <= 4; times++) {
            if (Math.abs(hz - family * times) <= 0.3f * times) return true;
        }
        return false;
    }

    /**
     * Modo que hay que pedir para {@code family}, siempre con la resolución de {@code baseId} (el
     * modo que usa el sistema). 0 = dejar el del sistema: ya sirve o el equipo no ofrece otro.
     */
    static int chooseMode(int family, List<Mode> modes, int baseId) {
        Mode base = find(modes, baseId);
        if (base == null || fits(base.hz, family)) return 0;
        Mode best = null;
        for (Mode mode : modes) {
            if (mode.width != base.width || mode.height != base.height || !fits(mode.hz, family)) {
                continue;
            }
            if (best == null || Math.abs(mode.hz - family) < Math.abs(best.hz - family)) best = mode;
        }
        return best == null ? 0 : best.id;
    }

    /** El mismo modo con otra numeración: Android la cambia al reconectarse la pantalla. */
    static int sameMode(Mode wanted, List<Mode> modes) {
        if (wanted == null) return 0;
        for (Mode mode : modes) {
            if (mode.width == wanted.width && mode.height == wanted.height
                    && Math.abs(mode.hz - wanted.hz) < 0.02f) return mode.id;
        }
        return 0;
    }

    /** El equipo puede mostrar 50 Hz con la resolución de {@code baseId}. */
    static boolean offers50(List<Mode> modes, int baseId) {
        Mode base = find(modes, baseId);
        return base != null && (fits(base.hz, HZ_50) || chooseMode(HZ_50, modes, baseId) != 0);
    }

    static Mode find(List<Mode> modes, int id) {
        for (Mode mode : modes) if (mode.id == id) return mode;
        return null;
    }
}
