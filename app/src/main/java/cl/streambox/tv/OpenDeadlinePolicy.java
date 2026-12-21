package cl.streambox.tv;

/**
 * Tope total por apertura sin primer cuadro: incluye todos los respaldos y
 * reintentos automáticos de la misma apertura del usuario. Vence solo si la
 * reproducción no empezó y no se está esperando la red.
 */
final class OpenDeadlinePolicy {
    private OpenDeadlinePolicy() {}

    static boolean isExpired(long openedAtMs, long nowMs, boolean started,
            boolean waitingForNetwork, long limitMs) {
        return openedAtMs >= 0L
                && !started
                && !waitingForNetwork
                && limitMs > 0L
                && nowMs >= openedAtMs
                && nowMs - openedAtMs >= limitMs;
    }
}
