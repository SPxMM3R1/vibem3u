package cl.streambox.tv;

/** Decide si una resolución lleva demasiado tiempo sin terminar y hay que rescatarla. */
final class ResolutionWatchdog {
    private ResolutionWatchdog() {}

    /**
     * Verdadero cuando la resolución se envió hace al menos {@code timeoutMs}. El plazo del
     * {@link ResolutionContext} es cooperativo y no actúa si el hilo quedó bloqueado en una
     * lectura HTTP que no responde a la interrupción (issue #107).
     */
    static boolean isHung(long startedAtElapsedRealtime, long nowElapsedRealtime, long timeoutMs) {
        return startedAtElapsedRealtime >= 0L
                && timeoutMs > 0L
                && nowElapsedRealtime >= startedAtElapsedRealtime
                && nowElapsedRealtime - startedAtElapsedRealtime >= timeoutMs;
    }

    /**
     * Verdadero cuando la app estuvo en segundo plano al menos {@code thresholdMs}: al volver
     * conviene descartar las conexiones ociosas del pool compartido (issue #107).
     */
    static boolean shouldEvictAfterBackground(
            long backgroundSinceElapsedRealtime, long nowElapsedRealtime, long thresholdMs) {
        return backgroundSinceElapsedRealtime >= 0L
                && thresholdMs > 0L
                && nowElapsedRealtime >= backgroundSinceElapsedRealtime
                && nowElapsedRealtime - backgroundSinceElapsedRealtime >= thresholdMs;
    }
}
