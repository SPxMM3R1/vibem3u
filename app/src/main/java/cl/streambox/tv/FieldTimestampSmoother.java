package cl.streambox.tv;

/**
 * Hora pareja para señales entrelazadas que el decodificador convierte a un cuadro por campo.
 *
 * <p>El del Chromecast 4K (c2.amlogic.avc.decoder) entrega ~60 cuadros por segundo de un 1080i con
 * cine de 24, pero con horas a 16,7 o 41,7 ms y algunas hacia atrás: Media3 las respeta y en
 * pantalla salen ~40, a tirones. Aquí cada cuadro va un campo después del anterior y la fase sigue
 * despacio a las horas originales, así el audio no se desfasa.
 *
 * <p>Solo actúa si el ritmo medio es de 50 o 60 por segundo y las horas vienen disparejas. Un
 * equipo que entrega cuadros completos (25 o 30) o con horas parejas no cambia en nada. No depende
 * de Android; lo usa {@link SmoothVideoRenderer} en el hilo de reproducción.
 */
final class FieldTimestampSmoother {
    static final long FIELD_60_US = 16_683L;
    static final long FIELD_50_US = 20_000L;
    /** Cuadros que se miran antes de decidir (~1 s). */
    static final int WINDOW = 60;
    /** Un salto así es un corte o un cambio de programa: se empieza de nuevo. */
    static final long DISCONTINUITY_US = 250_000L;
    private static final long UNEVEN_US = 4_000L;
    /** Con menos cuadros disparejos en la ventana, las horas ya están bien. */
    private static final int MIN_UNEVEN = WINDOW / 10;
    /** Parte del desfase que se corrige en cada cuadro. */
    private static final double FOLLOW = 0.01d;

    private int count;
    private int uneven;
    private int outliers;
    private long firstRaw;
    private long previousRaw;
    /** Suma de (hora original − posición pareja) de la ventana, para partir en la fase media. */
    private double phaseSum60;
    private double phaseSum50;
    private long fieldUs;
    private double next;
    private long lastOut = Long.MIN_VALUE;

    /** Reproducción nueva, salto o decodificador nuevo. */
    void reset() {
        fieldUs = 0L;
        lastOut = Long.MIN_VALUE;
        startWindow();
    }

    boolean active() {
        return fieldUs != 0L;
    }

    /** Hora de presentación para el siguiente cuadro; se llama una sola vez por cuadro. */
    long next(long rawUs) {
        if (fieldUs != 0L && Math.abs(rawUs - next) > DISCONTINUITY_US) {
            // Una hora suelta (el decodificador a veces entrega una errada) no corta el ritmo.
            if (++outliers < 3) return emit(advance());
            reset();
        } else if (fieldUs == 0L && count > 0
                && Math.abs(rawUs - previousRaw) > DISCONTINUITY_US) {
            startWindow();
        } else {
            outliers = 0;
        }
        observe(rawUs);
        if (fieldUs == 0L) {
            lastOut = rawUs;
            return rawUs;
        }
        next += (rawUs - next) * FOLLOW;
        return emit(advance());
    }

    private double advance() {
        double current = next;
        next += fieldUs;
        return current;
    }

    /** Nunca hacia atrás ni encima del anterior. */
    private long emit(double timeUs) {
        long out = Math.round(timeUs);
        if (lastOut != Long.MIN_VALUE && out < lastOut + fieldUs / 2) {
            out = lastOut + fieldUs / 2;
        }
        lastOut = out;
        return out;
    }

    private void observe(long rawUs) {
        if (count == 0) {
            firstRaw = rawUs;
        } else {
            long step = rawUs - previousRaw;
            if (Math.min(Math.abs(step - FIELD_60_US), Math.abs(step - FIELD_50_US)) > UNEVEN_US) {
                uneven++;
            }
        }
        phaseSum60 += rawUs - firstRaw - (double) count * FIELD_60_US;
        phaseSum50 += rawUs - firstRaw - (double) count * FIELD_50_US;
        previousRaw = rawUs;
        if (++count <= WINDOW) return;

        double mean = (rawUs - firstRaw) / (double) WINDOW;
        long rhythm = mean >= 15_000d && mean < 18_300d ? FIELD_60_US
                : mean >= 18_300d && mean < 22_000d ? FIELD_50_US : 0L;
        if (rhythm == 0L || (fieldUs == 0L && uneven < MIN_UNEVEN)) {
            fieldUs = 0L;
        } else if (rhythm != fieldUs) {
            double phase = (rhythm == FIELD_60_US ? phaseSum60 : phaseSum50) / count;
            fieldUs = rhythm;
            next = firstRaw + phase + (double) WINDOW * rhythm;
        }
        startWindow();
    }

    private void startWindow() {
        count = 0;
        uneven = 0;
        outliers = 0;
        phaseSum60 = 0d;
        phaseSum50 = 0d;
    }
}
