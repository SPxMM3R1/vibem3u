package cl.streambox.tv;

/** Decide si un regreso al primer plano vuelve a consultar GitHub por una actualización. */
final class UpdateRecheckPolicy {
    private UpdateRecheckPolicy() {
    }

    /**
     * @param lastCheckElapsedMs última consulta automática, o -1 si nunca hubo
     * @param lastCheckFailed si esa última consulta falló (se reintenta sin esperar el tope)
     * @param nowElapsedMs reloj monótono actual
     * @param minIntervalMs tope entre consultas exitosas (60 s)
     */
    static boolean shouldRecheck(
            long lastCheckElapsedMs, boolean lastCheckFailed, long nowElapsedMs, long minIntervalMs) {
        if (lastCheckElapsedMs < 0L || lastCheckFailed) return true;
        return nowElapsedMs - lastCheckElapsedMs >= minIntervalMs;
    }
}
