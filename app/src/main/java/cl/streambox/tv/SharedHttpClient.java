package cl.streambox.tv;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;

/** Process-wide OkHttp configuration shared with Media3 and resolver requests. */
public final class SharedHttpClient {
    /** Same DNS strategy identity preserves OkHttp pooling across resolution contexts. */
    private static final class ScopedDns implements okhttp3.Dns {
        private final ResolutionContext context;
        ScopedDns(ResolutionContext context) { this.context = context; }
        @Override public java.util.List<java.net.InetAddress> lookup(String host) throws java.net.UnknownHostException {
            if (context == null) return okhttp3.Dns.SYSTEM.lookup(host);
            try { return context.lookupDns(host, okhttp3.Dns.SYSTEM); }
            catch (java.io.IOException failed) {
                throw new java.net.UnknownHostException("DNS del resolutor no disponible.");
            }
        }
        @Override public boolean equals(Object other) { return other instanceof ScopedDns; }
        @Override public int hashCode() { return ScopedDns.class.hashCode(); }
    }
    private static final OkHttpClient INSTANCE = new OkHttpClient.Builder()
            .dns(new ScopedDns(null))
            // Media3 follows redirects itself through the supplied client. The
            // resolver path derives a client with both flags disabled so it can
            // validate every hop before opening it.
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .connectTimeout(12_000L, TimeUnit.MILLISECONDS)
            .readTimeout(20_000L, TimeUnit.MILLISECONDS)
            .writeTimeout(20_000L, TimeUnit.MILLISECONDS)
            .build();

    private SharedHttpClient() {}

    /** Returns the singleton client intended for {@code OkHttpDataSource.Factory}. */
    public static OkHttpClient get() {
        return INSTANCE;
    }

    /** Alias useful to code that reads as a factory rather than a singleton accessor. */
    public static OkHttpClient client() {
        return INSTANCE;
    }

    /**
     * Releases process-wide HTTP work during an explicit app exit. This must
     * not be called from a normal activity recreation because the singleton is
     * reused by the next activity in the same process.
     */
    static void shutdownForProcessExit() {
        INSTANCE.dispatcher().cancelAll();
        // Cerrar conexiones TLS escribe en el socket: fuera del hilo principal, o Android
        // lanza NetworkOnMainThreadException y la salida termina en cierre forzado (0.5.92).
        Thread closer = new Thread(() -> {
            INSTANCE.connectionPool().evictAll();
            INSTANCE.dispatcher().executorService().shutdownNow();
        }, "VibeM3U-http-exit");
        closer.setDaemon(true);
        closer.start();
        try {
            closer.join(500L);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Descarta las conexiones ociosas del pool compartido (issue #107). Cerrar un socket TLS
     * escribe en él, así que se hace en un hilo daemon de fondo y no se espera: el llamador
     * (primer plano tras un segundo plano largo) nunca bloquea el hilo principal.
     */
    static void evictIdleConnections() {
        Thread evictor = new Thread(
                () -> INSTANCE.connectionPool().evictAll(), "VibeM3U-http-evict");
        evictor.setDaemon(true);
        evictor.start();
    }

    /**
     * Creates a short-lived client sharing the singleton's dispatcher, pool,
     * cache and TLS configuration while applying a per-attempt deadline.
     */
    static OkHttpClient forResolution(
            ResolutionContext context,
            int connectTimeoutMs,
            int readTimeoutMs,
            int writeTimeoutMs,
            boolean followRedirects
    ) {
        OkHttpClient.Builder builder = INSTANCE.newBuilder()
                .followRedirects(followRedirects)
                .followSslRedirects(followRedirects)
                .connectTimeout(Math.max(1L, connectTimeoutMs), TimeUnit.MILLISECONDS)
                .readTimeout(Math.max(1L, readTimeoutMs), TimeUnit.MILLISECONDS)
                .writeTimeout(Math.max(1L, writeTimeoutMs), TimeUnit.MILLISECONDS);
        if (context != null) {
            builder.callTimeout(Math.max(1L, context.remainingMillis()), TimeUnit.MILLISECONDS);
            // Connect to the same per-attempt addresses checked by PublicStreamPolicy.
            builder.dns(new ScopedDns(context));
        }
        return builder.build();
    }
}
