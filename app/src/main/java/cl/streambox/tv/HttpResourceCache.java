package cl.streambox.tv;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Small disk cache for remote resources that supports HTTP revalidation.
 *
 * <p>The cache never treats a local file as permanently fresh. When metadata
 * is available, callers can ask the server for a conditional response and a
 * 304 keeps the existing bytes without downloading the body again. If a
 * server does not expose validators, the response body is compared before it
 * replaces the cached copy.</p>
 */
final class HttpResourceCache {
    static final class CachedResource {
        private final byte[] bytes;
        private final String etag;
        private final String lastModified;
        private final long checkedAtMillis;
        private final long fetchSequence;

        CachedResource(byte[] bytes, String etag, String lastModified) {
            this(bytes, etag, lastModified, 0L);
        }

        CachedResource(byte[] bytes, String etag, String lastModified, long checkedAtMillis) {
            this(bytes, etag, lastModified, checkedAtMillis, 0L);
        }

        CachedResource(
                byte[] bytes,
                String etag,
                String lastModified,
                long checkedAtMillis,
                long fetchSequence
        ) {
            this.bytes = bytes;
            this.etag = etag == null ? "" : etag;
            this.lastModified = lastModified == null ? "" : lastModified;
            this.checkedAtMillis = checkedAtMillis;
            this.fetchSequence = fetchSequence;
        }

        byte[] getBytes() {
            return bytes;
        }

        String getEtag() {
            return etag;
        }

        String getLastModified() {
            return lastModified;
        }

        long getCheckedAtMillis() {
            return checkedAtMillis;
        }

        /**
         * Monotonic sequence assigned to a network response by this cache.
         * Test and migration entries use zero and are always accepted by
         * {@link HttpResourceCache#commit(String, FetchResult, byte[])}.
         */
        long getFetchSequence() {
            return fetchSequence;
        }

        boolean isFresh(long nowMillis, long maxAgeMillis) {
            if (checkedAtMillis <= 0L || maxAgeMillis <= 0L) return false;
            if (AppStrings.isBlank(etag) && AppStrings.isBlank(lastModified)) return false;
            return nowMillis >= checkedAtMillis
                    && nowMillis - checkedAtMillis < maxAgeMillis;
        }
    }

    static final class FetchResult {
        private final CachedResource resource;
        private final boolean changed;
        private final boolean networkResponse;

        FetchResult(CachedResource resource, boolean changed, boolean networkResponse) {
            this.resource = resource;
            this.changed = changed;
            this.networkResponse = networkResponse;
        }

        CachedResource getResource() {
            return resource;
        }

        boolean isChanged() {
            return changed;
        }

        boolean hasNetworkResponse() {
            return networkResponse;
        }
    }

    private static final long CONNECT_TIMEOUT_MS = 12_000L;
    private static final long READ_TIMEOUT_MS = 25_000L;
    /**
     * Tope total por pedido (issue #112), vía {@code callTimeout} de OkHttp: corta el
     * pedido completo aunque el servidor siga entregando de a poco. 60 s texto/JSON/M3U,
     * 20 s logos y 180 s EPG (la que va a archivo).
     */
    static final long TEXT_CALL_TIMEOUT_MS = 60_000L;
    static final long LOGO_CALL_TIMEOUT_MS = 20_000L;
    static final long EPG_CALL_TIMEOUT_MS = 180_000L;
    /**
     * Un cliente por tope, creado una sola vez al cargar la clase (#119): antes
     * {@link #newCall} derivaba un cliente nuevo en cada pedido. Todos comparten el
     * pool, el dispatcher y el DNS de {@link SharedHttpClient} vía {@code newBuilder()}.
     */
    private static final OkHttpClient TEXT_CLIENT = buildClient(TEXT_CALL_TIMEOUT_MS);
    private static final OkHttpClient LOGO_CLIENT = buildClient(LOGO_CALL_TIMEOUT_MS);
    private static final OkHttpClient EPG_CLIENT = buildClient(EPG_CALL_TIMEOUT_MS);
    /** Gracia sobre el tope total para los hilos que esperan una descarga compartida (#109). */
    private static final long AWAIT_GRACE_MS = 5_000L;
    /**
     * Tope de los mapas de sesión. Cada logo o lista distinta suma una URL; sin tope la
     * memoria de la app crecía durante días aunque cada entrada sea chica.
     */
    private static final int MAX_TRACKED_URLS = 512;

    private final File directory;
    private final File legacyDirectory;
    private final int maxFiles;
    private final long maxBytes;
    /**
     * Un bloqueo por URL, en un LRU. Al expulsar uno ocioso no se rompe la exclusión: el
     * hilo que ya lo tenía sigue sincronizando sobre su propia referencia. Solo se pierde
     * la exclusión si 512 URLs nuevas entran mientras otro hilo espera entre {@link #lockFor}
     * y el {@code synchronized}, un caso que no afecta la corrección del disco.
     */
    private final Map<String, Object> urlLocks = boundedLruMap();
    private final ConcurrentMap<String, FutureTask<FetchResult>> inFlight =
            new ConcurrentHashMap<>();
    /**
     * Última secuencia publicada por URL, en un LRU de {@link #MAX_TRACKED_URLS}. Si una
     * URL sale del mapa, una respuesta vieja puede volver a publicarse; el orden de
     * secuencias sigue protegiendo las respuestas que sí comparten entrada.
     */
    private final Map<String, Long> committedSequences = boundedLruMap();
    private final AtomicLong fetchSequence = new AtomicLong();
    private final Object trimLock = new Object();

    private static <V> Map<String, V> boundedLruMap() {
        return Collections.synchronizedMap(new LinkedHashMap<String, V>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, V> eldest) {
                return size() > MAX_TRACKED_URLS;
            }
        });
    }

    HttpResourceCache(Context context, String directoryName, int maxFiles, long maxBytes) {
        this(context, directoryName, maxFiles, maxBytes, true);
    }

    HttpResourceCache(
            Context context,
            String directoryName,
            int maxFiles,
            long maxBytes,
            boolean migrateLegacy
    ) {
        this(
                new File(context.getFilesDir(), directoryName),
                migrateLegacy ? new File(context.getCacheDir(), directoryName) : null,
                maxFiles,
                maxBytes
        );
    }

    HttpResourceCache(File directory, int maxFiles, long maxBytes) {
        this(directory, null, maxFiles, maxBytes);
    }

    private HttpResourceCache(
            File directory,
            File legacyDirectory,
            int maxFiles,
            long maxBytes
    ) {
        this.directory = directory;
        this.legacyDirectory = legacyDirectory;
        this.maxFiles = maxFiles;
        this.maxBytes = maxBytes;
        if (!directory.exists()) {
            //noinspection ResultOfMethodCallIgnored
            directory.mkdirs();
        }
    }

    CachedResource readCached(String url, int maxResourceBytes) throws IOException {
        synchronized (lockFor(url)) {
            return readCachedLocked(url, maxResourceBytes);
        }
    }

    private CachedResource readCachedLocked(String url, int maxResourceBytes) throws IOException {
        File sourceDirectory = directory;
        File bodyFile = bodyFile(directory, url);
        if (!bodyFile.isFile() && legacyDirectory != null) {
            File legacyBodyFile = bodyFile(legacyDirectory, url);
            if (legacyBodyFile.isFile()) {
                sourceDirectory = legacyDirectory;
                bodyFile = legacyBodyFile;
            }
        }
        if (!bodyFile.isFile()) return null;
        if (bodyFile.length() <= 0 || bodyFile.length() > maxResourceBytes) {
            remove(url);
            return null;
        }

        try {
            byte[] bytes = readLimited(new FileInputStream(bodyFile), maxResourceBytes);
            Properties metadata = readMetadata(metadataFile(sourceDirectory, url));
            if (sourceDirectory != directory) {
                migrateLegacy(url, bytes, metadata);
            }
            bodyFile.setLastModified(System.currentTimeMillis());
            return new CachedResource(
                    bytes,
                    metadata.getProperty("etag", ""),
                    metadata.getProperty("last_modified", ""),
                    parseLong(metadata.getProperty("checked_at", "0"))
            );
        } catch (IOException error) {
            remove(url);
            return null;
        }
    }

    FetchResult fetch(
            String url,
            int maxResourceBytes,
            String userAgent,
            String accept
    ) throws IOException {
        return fetch(url, maxResourceBytes, userAgent, accept, TEXT_CALL_TIMEOUT_MS);
    }

    FetchResult fetch(
            String url,
            int maxResourceBytes,
            String userAgent,
            String accept,
            long callTimeoutMs
    ) throws IOException {
        long timeoutMs = Math.max(1L, callTimeoutMs);
        AtomicReference<Call> activeCall = new AtomicReference<>();
        FutureTask<FetchResult> task = new FutureTask<>(
                () -> fetchNetwork(url, maxResourceBytes, userAgent, accept, timeoutMs, activeCall)
        );
        FutureTask<FetchResult> active = inFlight.putIfAbsent(url, task);
        if (active != null) {
            return awaitFetch(active, false, timeoutMs, activeCall);
        }

        try {
            task.run();
            return awaitFetch(task, true, timeoutMs, activeCall);
        } finally {
            removeInFlight(url, task);
        }
    }

    /**
     * Performs one request after taking a short cache snapshot. The network is
     * intentionally outside every cache lock: a retained server must not stop
     * a cached read for this URL (or any other local cache operation).
     */
    private FetchResult fetchNetwork(
            String url,
            int maxResourceBytes,
            String userAgent,
            String accept,
            long callTimeoutMs,
            AtomicReference<Call> activeCall
    ) throws IOException {
        CachedResource cached = readCached(url, maxResourceBytes);
        try {
            Call call = newCall(
                    url,
                    userAgent,
                    accept,
                    cached == null ? "" : cached.getEtag(),
                    cached == null ? "" : cached.getLastModified(),
                    callTimeoutMs
            );
            if (activeCall != null) activeCall.set(call);
            try (Response response = call.execute()) {
                int responseCode = response.code();
                if (responseCode == 304 && cached != null) {
                    CachedResource validated = new CachedResource(
                            cached.getBytes(),
                            cached.getEtag(),
                            cached.getLastModified(),
                            System.currentTimeMillis()
                    );
                    try {
                        synchronized (lockFor(url)) {
                            writeMetadata(url, metadataFor(validated));
                        }
                    } catch (IOException ignored) {
                        // The validated body remains usable even if only the
                        // freshness marker could not be persisted.
                    }
                    return new FetchResult(validated, false, false);
                }
                if (responseCode < 200 || responseCode >= 300) {
                    throw new IOException("El servidor respondió HTTP " + responseCode + ".");
                }

                ResponseBody body = response.body();
                if (body == null) throw new IOException("El servidor no entregó el recurso.");
                byte[] bytes = readLimited(body.byteStream(), maxResourceBytes);
                String etag = valueOrEmpty(response.header("ETag"));
                String lastModified = valueOrEmpty(response.header("Last-Modified"));
                CachedResource fresh = new CachedResource(
                        bytes,
                        etag,
                        lastModified,
                        System.currentTimeMillis(),
                        fetchSequence.incrementAndGet()
                );
                boolean changed = cached == null || !Arrays.equals(cached.getBytes(), bytes);
                return new FetchResult(fresh, changed, true);
            }
        } catch (IOException error) {
            if (cached != null) {
                // A stale-but-valid copy is preferable to a blank screen when
                // the source is temporarily unavailable.
                return new FetchResult(cached, false, false);
            }
            throw error;
        }
    }

    /**
     * Arma un pedido sobre el cliente del tope, derivado del cliente compartido
     * (mismo pool, dispatcher y DNS), con los tiempos de conexión/lectura de siempre
     * y el tope total del pedido como {@code callTimeout}. Sin {@code Accept-Encoding}
     * manual, OkHttp transparenta gzip igual que antes.
     */
    private static Call newCall(
            String url,
            String userAgent,
            String accept,
            String etag,
            String lastModified,
            long callTimeoutMs
    ) throws IOException {
        try {
            Request.Builder builder = new Request.Builder().url(url).get();
            if (accept != null) builder.header("Accept", accept);
            builder.header("Cache-Control", "no-cache");
            builder.header("Pragma", "no-cache");
            if (userAgent != null) builder.header("User-Agent", userAgent);
            if (!AppStrings.isBlank(etag)) builder.header("If-None-Match", etag);
            if (!AppStrings.isBlank(lastModified)) builder.header("If-Modified-Since", lastModified);
            return clientFor(callTimeoutMs).newCall(builder.build());
        } catch (IllegalArgumentException error) {
            throw new IOException("La URL del recurso no es válida.", error);
        }
    }

    /** Cliente reutilizable del tope; un tope sin cliente propio (p. ej. en pruebas) deriva uno en el momento. */
    private static OkHttpClient clientFor(long callTimeoutMs) {
        long timeoutMs = Math.max(1L, callTimeoutMs);
        if (timeoutMs == TEXT_CALL_TIMEOUT_MS) return TEXT_CLIENT;
        if (timeoutMs == LOGO_CALL_TIMEOUT_MS) return LOGO_CLIENT;
        if (timeoutMs == EPG_CALL_TIMEOUT_MS) return EPG_CLIENT;
        return buildClient(timeoutMs);
    }

    private static OkHttpClient buildClient(long callTimeoutMs) {
        return SharedHttpClient.get().newBuilder()
                .connectTimeout(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .readTimeout(READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .callTimeout(Math.max(1L, callTimeoutMs), TimeUnit.MILLISECONDS)
                .build();
    }

    private static FetchResult awaitFetch(
            FutureTask<FetchResult> task,
            boolean owner,
            long callTimeoutMs,
            AtomicReference<Call> activeCall
    ) throws IOException {
        long awaitTimeoutMs = Math.max(1L, callTimeoutMs) + AWAIT_GRACE_MS;
        try {
            return task.get(awaitTimeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            if (owner) cancelTask(task, activeCall);
            throw new IOException("La solicitud de caché fue interrumpida.", error);
        } catch (TimeoutException error) {
            // Solo el dueño de la descarga puede cancelar la tarea compartida.
            if (owner) cancelTask(task, activeCall);
            throw new IOException("La solicitud de caché tardó demasiado.", error);
        } catch (CancellationException error) {
            cancelCall(activeCall);
            throw new IOException("La solicitud de caché fue cancelada.", error);
        } catch (ExecutionException error) {
            Throwable cause = error.getCause();
            if (cause instanceof IOException) throw (IOException) cause;
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            if (cause instanceof Error) throw (Error) cause;
            throw new IOException("No se pudo consultar el recurso.", cause);
        }
    }

    private static void cancelTask(FutureTask<FetchResult> task, AtomicReference<Call> activeCall) {
        task.cancel(true);
        cancelCall(activeCall);
    }

    private static void cancelCall(AtomicReference<Call> activeCall) {
        Call call = activeCall == null ? null : activeCall.get();
        if (call != null) call.cancel();
    }

    void commit(String url, FetchResult result, byte[] bytes) throws IOException {
        synchronized (lockFor(url)) {
            commitLocked(url, result, bytes);
        }
    }

    private void commitLocked(String url, FetchResult result, byte[] bytes) throws IOException {
        if (result == null || !result.hasNetworkResponse()) return;
        CachedResource resource = result.getResource();
        if (resource == null || bytes == null || bytes.length == 0) return;

        long sequence = resource.getFetchSequence();
        Long committed = committedSequences.get(url);
        if (sequence > 0L && committed != null && sequence < committed) {
            // A slower parser/decoder must not publish an older response after
            // a newer response has already reached disk.
            return;
        }

        writeBody(url, bytes);

        writeMetadata(url, metadataFor(resource));
        if (sequence > 0L) committedSequences.put(url, sequence);
        trim();
    }

    /**
     * Replaces only the cached body while preserving its HTTP validators.
     *
     * <p>This is used to migrate entries written by an older version before
     * they can be parsed or returned to the player. It deliberately does not
     * create a network result, so it cannot manufacture or persist resolver
     * credentials as if they were a fresh response.</p>
     */
    void rewriteCached(String url, byte[] bytes) throws IOException {
        synchronized (lockFor(url)) {
            rewriteCachedLocked(url, bytes);
        }
    }

    private void rewriteCachedLocked(String url, byte[] bytes) throws IOException {
        if (bytes == null || bytes.length == 0) {
            removeLocked(url);
            return;
        }
        writeBody(url, bytes);
        trim();
    }

    void remove(String url) {
        synchronized (lockFor(url)) {
            removeLocked(url);
        }
    }

    private void removeLocked(String url) {
        //noinspection ResultOfMethodCallIgnored
        bodyFile(directory, url).delete();
        //noinspection ResultOfMethodCallIgnored
        metadataFile(directory, url).delete();
        if (legacyDirectory != null) {
            //noinspection ResultOfMethodCallIgnored
            bodyFile(legacyDirectory, url).delete();
            //noinspection ResultOfMethodCallIgnored
            metadataFile(legacyDirectory, url).delete();
        }
    }

    private static File bodyFile(File directory, String url) {
        return new File(directory, cacheKey(url) + ".body");
    }

    private static File metadataFile(File directory, String url) {
        return new File(directory, cacheKey(url) + ".properties");
    }

    private void writeBody(String url, byte[] bytes) throws IOException {
        ensureDirectory();
        File target = bodyFile(directory, url);
        File temporary = temporaryFile(target);
        try (FileOutputStream output = new FileOutputStream(temporary)) {
            output.write(bytes);
            output.getFD().sync();
        }
        replaceFile(temporary, target);
        target.setLastModified(System.currentTimeMillis());
    }

    private void writeMetadata(String url, Properties metadata) throws IOException {
        ensureDirectory();
        File metadataTarget = metadataFile(directory, url);
        File metadataTemporary = temporaryFile(metadataTarget);
        try (FileOutputStream output = new FileOutputStream(metadataTemporary);
             OutputStreamWriter writer = new OutputStreamWriter(output, StandardCharsets.UTF_8)) {
            metadata.store(writer, "VibeM3U resource cache");
            writer.flush();
            output.getFD().sync();
        }
        replaceFile(metadataTemporary, metadataTarget);
    }

    private void ensureDirectory() throws IOException {
        if (directory.isDirectory()) return;
        if (!directory.exists() && directory.mkdirs()) return;
        throw new IOException("No se pudo crear la caché local.");
    }

    private static File temporaryFile(File target) {
        return new File(
                target.getParentFile(),
                target.getName()
                        + ".tmp-"
                        + Long.toHexString(System.nanoTime())
                        + "-"
                        + Long.toHexString(Thread.currentThread().getId())
        );
    }

    // ---- Recursos grandes en archivo (EPG, 0.6.26) -----------------------------------
    // La guía de Lista 2 pesa ~47 MB: leerla entera a un byte[] (y copiarla al crecer el
    // búfer) dejaba picos de 150+ MB. Estas rutas la descargan al disco calculando su
    // huella SHA-256 en el camino, sin tener nunca el cuerpo en memoria.

    static final class EntryInfo {
        final File body;
        final String etag;
        final String lastModified;
        final long checkedAtMillis;
        final String sha256;

        EntryInfo(File body, String etag, String lastModified, long checkedAtMillis, String sha256) {
            this.body = body;
            this.etag = etag == null ? "" : etag;
            this.lastModified = lastModified == null ? "" : lastModified;
            this.checkedAtMillis = checkedAtMillis;
            this.sha256 = sha256 == null ? "" : sha256;
        }

        boolean isFresh(long nowMillis, long maxAgeMillis) {
            if (checkedAtMillis <= 0L || maxAgeMillis <= 0L) return false;
            if (AppStrings.isBlank(etag) && AppStrings.isBlank(lastModified)) return false;
            return nowMillis >= checkedAtMillis && nowMillis - checkedAtMillis < maxAgeMillis;
        }
    }

    static final class StreamFetch {
        /** Cuerpo nuevo aún sin publicar; null si no cambió. */
        final File temporary;
        final String etag;
        final String lastModified;
        final String sha256;

        StreamFetch(File temporary, String etag, String lastModified, String sha256) {
            this.temporary = temporary;
            this.etag = etag;
            this.lastModified = lastModified;
            this.sha256 = sha256;
        }

        boolean isChanged() {
            return temporary != null;
        }
    }

    private static final StreamFetch UNCHANGED = new StreamFetch(null, "", "", "");

    /** Datos de la entrada guardada sin leer su cuerpo; calcula la huella una vez si falta. */
    EntryInfo entryInfo(String url, long maxResourceBytes) {
        synchronized (lockFor(url)) {
            File body = bodyFile(directory, url);
            if (!body.isFile()) return null;
            if (body.length() <= 0 || body.length() > maxResourceBytes) {
                removeLocked(url);
                return null;
            }
            Properties metadata;
            try {
                metadata = readMetadata(metadataFile(directory, url));
            } catch (IOException error) {
                metadata = new Properties();
            }
            String sha = metadata.getProperty("sha256", "");
            if (sha.isEmpty()) {
                try {
                    sha = digestFile(body);
                    metadata.setProperty("sha256", sha);
                    writeMetadata(url, metadata);
                } catch (IOException error) {
                    return null;
                }
            }
            return new EntryInfo(
                    body,
                    metadata.getProperty("etag", ""),
                    metadata.getProperty("last_modified", ""),
                    parseLong(metadata.getProperty("checked_at", "0")),
                    sha
            );
        }
    }

    /**
     * Pide el recurso con los validadores guardados y deja la respuesta en un archivo
     * temporal. Si el servidor responde 304, o el cuerpo tiene la misma huella, no hay
     * nada nuevo que procesar. Sin red, con copia guardada, también cuenta como sin cambio.
     */
    StreamFetch fetchToFile(String url, long maxResourceBytes, String userAgent, String accept)
            throws IOException {
        return fetchToFile(url, maxResourceBytes, userAgent, accept, EPG_CALL_TIMEOUT_MS);
    }

    StreamFetch fetchToFile(
            String url,
            long maxResourceBytes,
            String userAgent,
            String accept,
            long callTimeoutMs
    ) throws IOException {
        EntryInfo cached = entryInfo(url, maxResourceBytes);
        File temporary = null;
        try {
            Call call = newCall(
                    url,
                    userAgent,
                    accept,
                    cached == null ? "" : cached.etag,
                    cached == null ? "" : cached.lastModified,
                    callTimeoutMs
            );
            try (Response response = call.execute()) {
                int responseCode = response.code();
                if (responseCode == 304 && cached != null) {
                    touchChecked(url, cached.etag, cached.lastModified, cached.sha256);
                    return UNCHANGED;
                }
                if (responseCode < 200 || responseCode >= 300) {
                    throw new IOException("El servidor respondió HTTP " + responseCode + ".");
                }
                ResponseBody body = response.body();
                if (body == null) throw new IOException("El servidor no entregó el recurso.");
                ensureDirectory();
                temporary = temporaryFile(bodyFile(directory, url));
                MessageDigest digest = sha256();
                long total = 0;
                try (InputStream input = body.byteStream();
                     FileOutputStream output = new FileOutputStream(temporary)) {
                    byte[] buffer = new byte[64 * 1024];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        total += count;
                        if (total > maxResourceBytes) {
                            throw new IOException("El recurso supera el límite de caché.");
                        }
                        digest.update(buffer, 0, count);
                        output.write(buffer, 0, count);
                    }
                    output.getFD().sync();
                }
                String sha = hex(digest.digest());
                String etag = valueOrEmpty(response.header("ETag"));
                String lastModified = valueOrEmpty(response.header("Last-Modified"));
                if (cached != null && sha.equals(cached.sha256)) {
                    //noinspection ResultOfMethodCallIgnored
                    temporary.delete();
                    temporary = null;
                    touchChecked(url, etag, lastModified, sha);
                    return UNCHANGED;
                }
                File fresh = temporary;
                temporary = null;
                return new StreamFetch(fresh, etag, lastModified, sha);
            }
        } catch (IOException error) {
            if (cached != null) return UNCHANGED;
            throw error;
        } finally {
            if (temporary != null) {
                //noinspection ResultOfMethodCallIgnored
                temporary.delete();
            }
        }
    }

    /** Publica el cuerpo descargado por {@link #fetchToFile} con sus validadores y huella. */
    void commitFile(String url, StreamFetch fetch) throws IOException {
        if (fetch == null || fetch.temporary == null) return;
        synchronized (lockFor(url)) {
            File target = bodyFile(directory, url);
            replaceFile(fetch.temporary, target);
            target.setLastModified(System.currentTimeMillis());
            Properties metadata = new Properties();
            if (!AppStrings.isBlank(fetch.etag)) metadata.setProperty("etag", fetch.etag);
            if (!AppStrings.isBlank(fetch.lastModified)) metadata.setProperty("last_modified", fetch.lastModified);
            metadata.setProperty("checked_at", Long.toString(System.currentTimeMillis()));
            metadata.setProperty("sha256", fetch.sha256);
            writeMetadata(url, metadata);
        }
        trim();
    }

    static void discard(StreamFetch fetch) {
        if (fetch != null && fetch.temporary != null) {
            //noinspection ResultOfMethodCallIgnored
            fetch.temporary.delete();
        }
    }

    private void touchChecked(String url, String etag, String lastModified, String sha) {
        synchronized (lockFor(url)) {
            Properties metadata = new Properties();
            if (!AppStrings.isBlank(etag)) metadata.setProperty("etag", etag);
            if (!AppStrings.isBlank(lastModified)) metadata.setProperty("last_modified", lastModified);
            metadata.setProperty("checked_at", Long.toString(System.currentTimeMillis()));
            if (!AppStrings.isBlank(sha)) metadata.setProperty("sha256", sha);
            try {
                writeMetadata(url, metadata);
            } catch (IOException ignored) {
                // El cuerpo sigue siendo válido aunque no se pudo marcar la revisión.
            }
        }
    }

    private static String digestFile(File file) throws IOException {
        MessageDigest digest = sha256();
        try (InputStream input = new FileInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) digest.update(buffer, 0, count);
        }
        return hex(digest.digest());
    }

    private static MessageDigest sha256() throws IOException {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException error) {
            throw new IOException("SHA-256 no está disponible.", error);
        }
    }

    static String hex(byte[] bytes) {
        char[] digits = "0123456789abcdef".toCharArray();
        char[] result = new char[bytes.length * 2];
        for (int index = 0; index < bytes.length; index++) {
            result[index * 2] = digits[(bytes[index] >> 4) & 0x0f];
            result[index * 2 + 1] = digits[bytes[index] & 0x0f];
        }
        return new String(result);
    }

    private static Properties metadataFor(CachedResource resource) {
        Properties metadata = new Properties();
        if (!AppStrings.isBlank(resource.getEtag())) metadata.setProperty("etag", resource.getEtag());
        if (!AppStrings.isBlank(resource.getLastModified())) {
            metadata.setProperty("last_modified", resource.getLastModified());
        }
        long checkedAtMillis = resource.getCheckedAtMillis() > 0L
                ? resource.getCheckedAtMillis()
                : System.currentTimeMillis();
        metadata.setProperty("checked_at", Long.toString(checkedAtMillis));
        return metadata;
    }

    private void migrateLegacy(String url, byte[] bytes, Properties metadata) {
        try {
            writeMetadata(url, metadata);
            writeBody(url, bytes);
            trim();
        } catch (IOException ignored) {
            // The legacy copy remains usable for this read. A later successful
            // network response will recreate the persistent entry.
        }
    }

    private static Properties readMetadata(File file) throws IOException {
        Properties properties = new Properties();
        if (!file.isFile()) return properties;
        try (InputStreamReader reader = new InputStreamReader(
                new FileInputStream(file),
                StandardCharsets.UTF_8
        )) {
            properties.load(reader);
        }
        return properties;
    }

    private void trim() {
        synchronized (trimLock) {
            trimLocked();
        }
    }

    private void trimLocked() {
        File[] files = directory.listFiles((dir, name) -> name.endsWith(".body"));
        if (files == null || files.length == 0) return;
        // lastModified es una llamada nativa: el comparador la repetía en cada comparación y en
        // Windows el recorte de 512 archivos tardaba minutos. Se lee una vez por archivo.
        final Map<File, Long> modified = new LinkedHashMap<>();
        for (File file : files) modified.put(file, file.lastModified());
        Arrays.sort(files, new Comparator<>() {
            @Override
            public int compare(File first, File second) {
                return Long.compare(modified.get(second), modified.get(first));
            }
        });

        long totalBytes = 0;
        for (int index = 0; index < files.length; index++) {
            File file = files[index];
            totalBytes += file.length();
            if (index >= maxFiles || totalBytes > maxBytes) {
                String name = file.getName();
                String key = name.substring(0, name.length() - ".body".length());
                //noinspection ResultOfMethodCallIgnored
                file.delete();
                //noinspection ResultOfMethodCallIgnored
                new File(directory, key + ".properties").delete();
            }
        }
    }

    private static void replaceFile(File temporary, File target) throws IOException {
        // renameTo is an atomic replacement on the Android/Linux filesystem
        // used by the app. The delete-and-retry path is kept for JVM tests and
        // filesystems that refuse to replace an existing file in place.
        if (temporary.renameTo(target)) return;
        if (target.exists() && !target.delete()) {
            //noinspection ResultOfMethodCallIgnored
            temporary.delete();
            throw new IOException("No se pudo reemplazar una entrada de caché.");
        }
        if (!temporary.renameTo(target)) {
            //noinspection ResultOfMethodCallIgnored
            temporary.delete();
            throw new IOException("No se pudo guardar una entrada de caché.");
        }
    }

    private Object lockFor(String url) {
        String key = url == null ? "" : url;
        Object existing = urlLocks.get(key);
        if (existing != null) return existing;
        Object created = new Object();
        Object raced = urlLocks.putIfAbsent(key, created);
        return raced == null ? created : raced;
    }

    int trackedSequenceCountForTests() {
        return committedSequences.size();
    }

    private void removeInFlight(String url, FutureTask<FetchResult> task) {
        if (inFlight.get(url) == task) inFlight.remove(url);
    }

    private static byte[] readLimited(InputStream input, int maxBytes) throws IOException {
        try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[16 * 1024];
            int total = 0;
            int count;
            while ((count = stream.read(buffer)) != -1) {
                total += count;
                if (total > maxBytes) {
                    throw new IOException("El recurso supera el límite de caché.");
                }
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
        }
    }

    private static String valueOrEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private static long parseLong(String value) {
        try {
            return Long.parseLong(value == null ? "" : value.trim());
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    private static String cacheKey(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder result = new StringBuilder(digest.length * 2);
            for (byte item : digest) {
                result.append(String.format(Locale.ROOT, "%02x", item & 0xff));
            }
            return result.toString();
        } catch (NoSuchAlgorithmException ignored) {
            return Integer.toHexString(value.hashCode());
        }
    }
}
