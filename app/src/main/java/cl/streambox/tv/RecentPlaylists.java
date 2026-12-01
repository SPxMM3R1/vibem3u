package cl.streambox.tv;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Listas HLS recién descargadas, para que la prueba siguiente del mismo enlace no las vuelva a
 * pedir (0.6.85). Cada una sirve una sola vez y vence a los {@link #MAX_AGE_MILLIS}: una lista
 * en vivo de hace un par de segundos sigue nombrando segmentos que existen. Solo en memoria;
 * nunca se escribe ni se registra. Clase pura para probarla en JVM.
 */
final class RecentPlaylists<T> {
    static final long MAX_AGE_MILLIS = 3_000L;
    static final int MAX_ENTRIES = 16;

    private final LongSupplier clockMillis;
    private final Map<String, Entry<T>> entries = new LinkedHashMap<>();

    RecentPlaylists() {
        this(() -> System.nanoTime() / 1_000_000L);
    }

    RecentPlaylists(LongSupplier clockMillis) {
        this.clockMillis = clockMillis;
    }

    synchronized void put(String key, T value) {
        if (key == null || value == null) return;
        long now = clockMillis.getAsLong();
        purge(now);
        entries.remove(key);
        while (entries.size() >= MAX_ENTRIES) {
            Iterator<String> oldest = entries.keySet().iterator();
            oldest.next();
            oldest.remove();
        }
        entries.put(key, new Entry<>(value, now));
    }

    /** La lista guardada para esa clave, si no venció; la saca (sirve una vez). */
    synchronized T take(String key) {
        if (key == null) return null;
        long now = clockMillis.getAsLong();
        purge(now);
        Entry<T> entry = entries.remove(key);
        return entry == null ? null : entry.value;
    }

    synchronized int size() {
        return entries.size();
    }

    private void purge(long now) {
        Iterator<Entry<T>> iterator = entries.values().iterator();
        while (iterator.hasNext()) {
            long age = now - iterator.next().savedAtMillis;
            if (age < 0 || age > MAX_AGE_MILLIS) iterator.remove();
        }
    }

    private static final class Entry<T> {
        final T value;
        final long savedAtMillis;

        Entry(T value, long savedAtMillis) {
            this.value = value;
            this.savedAtMillis = savedAtMillis;
        }
    }
}
