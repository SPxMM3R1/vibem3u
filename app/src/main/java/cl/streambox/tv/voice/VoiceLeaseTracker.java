package cl.streambox.tv.voice;

import java.util.ArrayDeque;
import java.util.LinkedHashSet;

/**
 * Contabilidad pura de leases del motor de voz. Cada carga pública adquiere un lease y el
 * modelo solo se libera cuando no queda ninguno. Los leases «legacy» (API antigua sin token)
 * se liberan en orden FIFO: un cierre atrasado de una sesión vieja nunca consume el lease de
 * una sesión nueva. Java puro para poder probarlo sin Android.
 */
final class VoiceLeaseTracker {
    private long nextToken = 1L;
    private final LinkedHashSet<Long> active = new LinkedHashSet<>();
    private final ArrayDeque<Long> legacy = new ArrayDeque<>();

    /** Lease de una sesión con token explícito (se libera con {@link #release(long)}). */
    synchronized long acquire() {
        return add(false);
    }

    /** Lease de la API antigua sin token (se libera con {@link #releaseOldestLegacy()}). */
    synchronized long acquireLegacy() {
        return add(true);
    }

    private long add(boolean isLegacy) {
        long token = nextToken++;
        if (nextToken <= 0L) nextToken = 1L;
        active.add(token);
        if (isLegacy) legacy.addLast(token);
        return token;
    }

    synchronized boolean release(long token) {
        if (!active.remove(token)) return false;
        legacy.remove(token);
        return true;
    }

    /**
     * Libera el lease legacy más antiguo. Devuelve su token o 0 si no quedaban leases legacy;
     * los leases explícitos no se tocan.
     */
    synchronized long releaseOldestLegacy() {
        while (!legacy.isEmpty()) {
            long token = legacy.removeFirst();
            if (active.remove(token)) return token;
        }
        return 0L;
    }

    synchronized int releaseAll() {
        int count = active.size();
        active.clear();
        legacy.clear();
        return count;
    }

    synchronized int activeCount() {
        return active.size();
    }

    synchronized boolean hasActive() {
        return !active.isEmpty();
    }

    synchronized boolean owns(long token) {
        return active.contains(token);
    }

    /** Solo para pruebas: cuántos leases legacy quedan registrados. */
    synchronized int legacyCount() {
        return legacy.size();
    }
}
