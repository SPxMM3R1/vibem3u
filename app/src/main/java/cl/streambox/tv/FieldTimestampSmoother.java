package cl.streambox.tv;

import java.util.Arrays;

/**
 * Hora pareja para señales entrelazadas que el decodificador convierte a un cuadro por campo.
 *
 * <p>Medido en el Chromecast 4K (c2.amlogic.avc.decoder) con cine de 24 en 1080i: entrega los 60
 * cuadros por segundo, pero les adelanta la hora hasta ~420 ms, la corrige de golpe y repite el
 * ciclo cada 105 cuadros. Media3 respeta esas horas, bota los que quedan atrasados y se ven ~40.
 * La hora verdadera es la más baja del ciclo: el equipo se adelanta, nunca se atrasa.
 *
 * <p>Por eso cada cuadro va un campo después del anterior y la fase se toma del borde inferior de
 * las horas de los últimos segundos, sin seguir el vaivén. Solo se activa si las horas avanzan de
 * a un campo pero disparejas: un equipo que entrega cuadros completos (25 o 30) o con horas
 * parejas no cambia en nada. No depende de Android; lo usa {@link SmoothVideoRenderer}.
 */
final class FieldTimestampSmoother {
    static final long FIELD_60_US = 16_683L;
    static final long FIELD_50_US = 20_000L;
    /** Pasos que se miran antes de decidir (~1/3 s). */
    static final int DETECT = 20;
    /** Horas para buscar el borde inferior (3 s): debe cubrir un ciclo entero del equipo. */
    static final int WINDOW = 180;
    /** Lejos de lo esperado por más que esto varias veces seguidas: corte o cambio de programa. */
    static final long DISCONTINUITY_US = 1_000_000L;
    private static final int MAX_OUTLIERS = 8;
    private static final double FIELD_60_EXACT_US = 1_001_000d / 60d;
    private static final long SAME_STEP_US = 1_000L;
    private static final int MIN_FIELD_STEPS = DETECT * 2 / 5;
    private static final int MIN_UNEVEN_STEPS = 3;
    /** Cada cuántos cuadros se vuelve a buscar el borde. */
    private static final int PHASE_EVERY = 15;
    private static final double MAX_SLEW_US = 1_500d;

    /** 0: sin corregir; si no, lo que dura un campo. */
    private double fieldUs;
    private final long[] raw = new long[WINDOW];
    private final long[] frame = new long[WINDOW];
    private final double[] sorted = new double[WINDOW];
    /** Horas guardadas y dónde va la siguiente; las erradas no se guardan, pero su cuadro cuenta. */
    private int stored;
    private int slot;
    private long frames;
    private int outliers;
    private double phase;
    private double targetPhase;
    private boolean hasPhase;
    private long lastOut = Long.MIN_VALUE;

    /** Salto o decodificador vaciado: horas nuevas, pero el equipo sigue siendo el mismo. */
    void flush() {
        stored = 0;
        slot = 0;
        frames = 0L;
        outliers = 0;
        hasPhase = false;
        lastOut = Long.MIN_VALUE;
    }

    /** Señal nueva: también se vuelve a decidir si hace falta corregir. */
    void reset() {
        flush();
        fieldUs = 0d;
    }

    boolean active() {
        return fieldUs != 0d;
    }

    /** Hora de presentación para el siguiente cuadro; se llama una sola vez por cuadro. */
    long next(long rawUs) {
        if (stored > 0 && Math.abs(rawUs - expected()) > DISCONTINUITY_US) {
            // Una hora suelta errada no corta el ritmo; varias seguidas son un corte real.
            if (++outliers < MAX_OUTLIERS) {
                frames++;
                return fieldUs != 0d ? emit() : passThrough(rawUs);
            }
            reset();
        }
        outliers = 0;
        raw[slot] = rawUs;
        frame[slot] = frames++;
        slot = (slot + 1) % WINDOW;
        if (stored < WINDOW) stored++;

        if (fieldUs == 0d) {
            fieldUs = detect();
            if (fieldUs == 0d) return passThrough(rawUs);
        }
        if (!hasPhase || stored < DETECT || frames % PHASE_EVERY == 0L) {
            targetPhase = lowerEdge();
            if (!hasPhase) phase = targetPhase;
            hasPhase = true;
        }
        return emit();
    }

    private double expected() {
        return fieldUs != 0d && hasPhase ? phase + frames * fieldUs : lastOut;
    }

    private long passThrough(long rawUs) {
        lastOut = rawUs;
        return rawUs;
    }

    /** Nunca hacia atrás ni encima del anterior. */
    private long emit() {
        phase += Math.max(-MAX_SLEW_US, Math.min(MAX_SLEW_US, (targetPhase - phase) * 0.1d));
        long out = Math.round(phase + (frames - 1L) * fieldUs);
        if (lastOut != Long.MIN_VALUE) out = Math.max(out, lastOut + Math.round(fieldUs / 2d));
        lastOut = out;
        return out;
    }

    /** Muchos pasos de un campo exacto y varios que no lo son. */
    private double detect() {
        if (stored <= DETECT) return 0d;
        int steps60 = 0;
        int steps50 = 0;
        for (int i = 1; i <= DETECT; i++) {
            long step = raw[(slot - i + WINDOW) % WINDOW] - raw[(slot - i - 1 + WINDOW) % WINDOW];
            if (Math.abs(step - FIELD_60_US) <= SAME_STEP_US) steps60++;
            if (Math.abs(step - FIELD_50_US) <= SAME_STEP_US) steps50++;
        }
        int steps = Math.max(steps60, steps50);
        if (steps < MIN_FIELD_STEPS || DETECT - steps < MIN_UNEVEN_STEPS) return 0d;
        return steps60 >= steps50 ? FIELD_60_EXACT_US : FIELD_50_US;
    }

    /** Borde inferior de (hora − posición pareja); salta las pocas más bajas por si son erradas. */
    private double lowerEdge() {
        for (int i = 0; i < stored; i++) sorted[i] = raw[i] - frame[i] * fieldUs;
        Arrays.sort(sorted, 0, stored);
        return sorted[stored / 60];
    }
}
