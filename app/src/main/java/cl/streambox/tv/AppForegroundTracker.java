package cl.streambox.tv;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Detecta cuándo la app completa queda en segundo plano y cuándo vuelve.
 *
 * <p>Cuenta Activities propias iniciadas, no ventanas ni diálogos: abrir Opciones, Labs, la Guía
 * o un diálogo no cambia el conteo. Tampoco se usa {@code onWindowFocusChanged}, porque los
 * diálogos propios le quitan el foco a la ventana sin que la app haya perdido el foco real.
 * Las Activities se identifican por identidad (no por equals) y los avisos corren en el hilo
 * principal, igual que los callbacks de ciclo de vida.
 */
final class AppForegroundTracker {
    interface Listener {
        void onAppBackgrounded();

        /** @param awayMs tiempo que la app estuvo sin Activities propias; -1 si es el arranque. */
        void onAppForegrounded(long awayMs);
    }

    private static final AppForegroundTracker INSTANCE = new AppForegroundTracker();

    private final Set<Object> started = Collections.newSetFromMap(new IdentityHashMap<>());
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private long backgroundAtElapsedMs = -1L;
    private long lastAwayMs = -1L;

    static AppForegroundTracker get() {
        return INSTANCE;
    }

    AppForegroundTracker() {
    }

    void addListener(Listener listener) {
        if (listener != null) listeners.addIfAbsent(listener);
    }

    void removeListener(Listener listener) {
        if (listener != null) listeners.remove(listener);
    }

    boolean isForeground() {
        return !started.isEmpty();
    }

    long lastAwayMs() {
        return lastAwayMs;
    }

    /**
     * Una Activity propia quedó iniciada.
     *
     * @return true si este aviso pasó la app de segundo plano a primer plano
     */
    boolean activityStarted(Object activity, long nowElapsedMs) {
        if (activity == null) return false;
        boolean wasEmpty = started.isEmpty();
        if (!started.add(activity) || !wasEmpty) return false;
        if (backgroundAtElapsedMs < 0L) {
            // Arranque en frío: no es un regreso ni debe disparar un soft reboot.
            lastAwayMs = -1L;
            return false;
        }
        long awayMs = Math.max(0L, nowElapsedMs - backgroundAtElapsedMs);
        lastAwayMs = awayMs;
        for (Listener listener : listeners) {
            try {
                listener.onAppForegrounded(awayMs);
            } catch (RuntimeException ignored) {
                // Un listener roto no puede impedir que se avise a los demás.
            }
        }
        return true;
    }

    /**
     * Una Activity propia quedó detenida. Solo cuando no queda ninguna la app está en segundo
     * plano de verdad; abrir o cerrar Opciones no dispara el aviso.
     *
     * @return true si este aviso dejó la app sin Activities iniciadas
     */
    boolean activityStopped(Object activity, long nowElapsedMs) {
        if (activity == null) return false;
        if (!started.remove(activity) || !started.isEmpty()) return false;
        backgroundAtElapsedMs = nowElapsedMs;
        lastAwayMs = -1L;
        for (Listener listener : listeners) {
            try {
                listener.onAppBackgrounded();
            } catch (RuntimeException ignored) {
                // Un listener roto no puede impedir que se avise a los demás.
            }
        }
        return true;
    }
}
