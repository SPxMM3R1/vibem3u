package cl.streambox.tv;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Versiones TvVoo que fallaron de verdad (sin enlaces, 502 o sin respuesta): se dejan al
 * final durante 10 minutos para no gastar turnos ni reintentos en ellas. Solo memoria;
 * se olvida al cerrar la app o cuando la versión vuelve a entregar video.
 */
final class TvVooDeadVersions {
    static final long DEAD_FOR_MILLIS = 10L * 60_000L;
    static final int MAX_ENTRIES = 256;
    private static final Map<String, Long> DEAD_UNTIL = new ConcurrentHashMap<>();

    private TvVooDeadVersions() {}

    static void markDead(String stableId, String alias, long nowMillis) {
        if (alias == null || alias.isEmpty()) return;
        DEAD_UNTIL.put(key(stableId, alias), nowMillis + DEAD_FOR_MILLIS);
        if (DEAD_UNTIL.size() > MAX_ENTRIES) purge(nowMillis);
    }

    /**
     * Primero olvida las versiones ya vencidas. Si aun así pasa el tope, descarta las que
     * vencerían antes: solo se pierde el recuerdo de que estaban muertas, nunca el orden ni
     * el significado de {@link #isDead} o {@link #order}.
     */
    private static void purge(long nowMillis) {
        DEAD_UNTIL.entrySet().removeIf(entry -> entry.getValue() <= nowMillis);
        if (DEAD_UNTIL.size() <= MAX_ENTRIES) return;
        List<Map.Entry<String, Long>> entries = new ArrayList<>(DEAD_UNTIL.entrySet());
        entries.sort(Comparator.comparingLong(Map.Entry::getValue));
        int excess = entries.size() - MAX_ENTRIES;
        for (int index = 0; index < excess; index++) {
            DEAD_UNTIL.remove(entries.get(index).getKey());
        }
    }

    static void markAlive(String stableId, String alias) {
        if (alias != null) DEAD_UNTIL.remove(key(stableId, alias));
    }

    static boolean isDead(String stableId, String alias, long nowMillis) {
        Long until = DEAD_UNTIL.get(key(stableId, alias));
        if (until == null) return false;
        if (until <= nowMillis) {
            DEAD_UNTIL.remove(key(stableId, alias));
            return false;
        }
        return true;
    }

    /** Mismo orden, con las muertas al final, y como máximo {@code max} versiones. */
    static List<String> order(String stableId, List<String> aliases, int max, long nowMillis) {
        List<String> alive = new ArrayList<>();
        List<String> dead = new ArrayList<>();
        for (String alias : aliases) {
            (isDead(stableId, alias, nowMillis) ? dead : alive).add(alias);
        }
        alive.addAll(dead);
        return new ArrayList<>(alive.subList(0, Math.min(Math.max(1, max), alive.size())));
    }

    static int sizeForTests() {
        return DEAD_UNTIL.size();
    }

    static void resetForTests() {
        DEAD_UNTIL.clear();
    }

    private static String key(String stableId, String alias) {
        return (stableId == null ? "" : stableId) + "\n" + alias;
    }
}
