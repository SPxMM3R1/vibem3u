package cl.streambox.tv;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Cliente en memoria del índice público live2 de Vavoo y su resolución sin firma. */
final class VavooSessionClient {
    private static final int MAX_RESOLVE_BYTES = 512 * 1024;
    private static final int DEFAULT_RESOLUTION_BUDGET_MS = 10_000;
    /*
     * Índice público live2 y resolución sin firma /live/resolve (vía que TvVoo sumó el
     * 2026-11-19); los mismos datos se sirven desde varios dominios, que se prueban en orden.
     */
    private static final String[] LIVE2_BASES = {"https://vavoo.to", "https://voltop.net", "https://vavoo.net"};
    private static final String[] V2_BASES = {"https://voltop.net", "https://vavoo.net", "https://kool.to", "https://geil.to"};
    private static final Set<String> LIVE2_HOSTS = setOf("vavoo.to", "voltop.net", "vavoo.net");
    private static final Set<String> V2_HOSTS = setOf("voltop.net", "vavoo.net", "kool.to", "geil.to");
    private static final int MAX_LIVE2_INDEX_BYTES = 8 * 1024 * 1024;
    /** Índice «fresco»: se usa sin más. */
    private static final long LIVE2_REUSE_MS = 60 * 60 * 1000L;
    /**
     * Índice viejo pero usable (0.6.83): se abre con él y se renueva en segundo plano. Si
     * ninguna copia suya resuelve, se baja el índice nuevo y se prueba una vez más.
     */
    private static final long LIVE2_STALE_MS = 24L * 60L * 60L * 1000L;
    /**
     * Si un dominio no contesta en este tiempo se le pregunta al siguiente a la vez (0.6.83).
     * Medición 2026-11-29: /live/resolve contesta en ~1 s; antes un dominio lento retenía la
     * apertura hasta su timeout antes de probar el siguiente.
     */
    static final long HEDGE_DELAY_MS = 800L;
    /** Dominio de /live/resolve que contestó primero la última vez: se le pregunta primero. */
    private static volatile int preferredV2Base = 0;
    private static final java.util.concurrent.ThreadPoolExecutor WORKERS =
            // Sin cola: un pedido colgado no debe dejar esperando a la consulta de respaldo.
            // Los hilos se crean al pedirlos y mueren a los 30 s sin uso.
            new java.util.concurrent.ThreadPoolExecutor(0, 32, 30, java.util.concurrent.TimeUnit.SECONDS,
                    new java.util.concurrent.SynchronousQueue<>(), runnable -> {
                        Thread thread = new Thread(runnable, "vibem3u-vavoo");
                        thread.setDaemon(true);
                        thread.setPriority(Thread.NORM_PRIORITY - 1);
                        return thread;
                    });
    private static final java.util.regex.Pattern PLAY3_ID =
            java.util.regex.Pattern.compile("/live2/play3/(\\d+)");
    private static final java.util.regex.Pattern COPY_SUFFIX =
            java.util.regex.Pattern.compile("\\s*\\(\\d+\\)\\s*$");

    private final ResolverDefinition definition;
    private final TokenHttpClient httpClient;
    private final boolean exactAliasOnly;
    private final Object stateLock = new Object();

    private final Map<String, String> winningIdentityByChannel = new LinkedHashMap<>();
    // De todo el proceso: el resolvedor crea un cliente por alias y así no se pierde entre
    // aperturas. Es el índice público y una marca de tiempo, nada secreto.
    private static final Object LIVE2_LOCK = new Object();
    private static final Object LIVE2_DOWNLOAD_LOCK = new Object();
    private static final Object LIVE2_DISK_LOCK = new Object();
    private static List<CatalogEntry> live2Entries;
    private static long live2LoadedAt;
    private static boolean live2Refreshing;

    VavooSessionClient(ResolverDefinition definition) {
        this(definition, new TokenHttpClient());
    }

    VavooSessionClient(ResolverDefinition definition, TokenHttpClient httpClient) {
        this(definition, httpClient, false);
    }

    VavooSessionClient(ResolverDefinition definition, TokenHttpClient httpClient, boolean exactAliasOnly) {
        this.definition = definition;
        this.httpClient = httpClient;
        this.exactAliasOnly = exactAliasOnly;
    }

    /** Receives a fresh resolved URL and its stable catalogue identity. */
    interface CandidateSink {
        /** Return true to stop the catalogue walk after this candidate. */
        boolean onCandidate(URI candidate, String stableIdentity) throws IOException;
    }

    /**
     * Busca el canal en el índice público live2 y resuelve cada copia con /live/resolve,
     * entregándolas al llamador a medida que llegan.
     *
     * <p>Es la única vía de Vavoo desde la 0.6.77. La firmada (ping + {@code mediahubmx-catalog}
     * + {@code mediahubmx-resolve}) se quitó: desde el 2026-11-22 el catálogo responde 500
     * «Internal error» y la resolución firmada «No resolver found» en todos los dominios
     * (comprobado otra vez el 2026-11-28). Cada búsqueda la intentaba primero y perdía
     * segundos antes de llegar aquí.</p>
     *
     * <p>Orden (0.6.83, pedido «que abran rápido y con pocos recursos»):</p>
     * <ol>
     *   <li>ids guardados de la versión ({@link VavooLive2Store}): sin índice;</li>
     *   <li>índice en memoria o en disco, aunque tenga horas (se renueva en segundo plano);</li>
     *   <li>si ninguna copia del índice viejo resuelve, el índice recién bajado.</li>
     * </ol>
     *
     * <p>Si {@code sink} devuelve {@code false} se siguen resolviendo las demás copias (el
     * índice trae varias por nombre, a veces de distinta calidad); la búsqueda de calidad
     * las necesita todas. Con alguna copia entregada no se lanza error aunque otras fallen.</p>
     */
    boolean streamCandidates(
            Channel channel,
            List<String> aliases,
            ResolutionProgressListener listener,
            ResolutionDeadline deadline,
            CandidateSink sink
    ) throws IOException {
        if (channel == null) throw new IOException("Canal Vavoo ausente.");
        if (deadline == null) throw new IOException("Presupuesto de resolución ausente.");
        if (sink == null) throw new IOException("Destino de candidato ausente.");
        ResolutionProgressListener progress = listener == null
                ? ResolutionProgressListener.NONE
                : listener;
        deadline.check();
        int maximum = definition.getIntConfig("maxResolveCandidates", 8, 1, 12);
        VavooLive2Store store = VavooLive2Store.active();
        // El atajo es por versión: solo cuando se resuelve un alias exacto (TvVoo).
        String learnKey = store != null && exactAliasOnly && aliases != null && aliases.size() == 1
                ? VavooLive2Store.aliasKey(aliases.get(0))
                : "";
        IOException firstError = null;

        if (!learnKey.isEmpty()) {
            List<String> remembered = store.ids(learnKey, System.currentTimeMillis());
            if (!remembered.isEmpty()) {
                progress.onProgress(ResolutionProgress.of(
                        ResolutionStage.CATALOG_MATCHING,
                        "live2 · ids guardados=" + remembered.size()
                ));
                Attempt attempt = resolveIds(channel, remembered, maximum, progress, deadline, sink);
                if (attempt.winner != null) store.promoteId(learnKey, attempt.winner);
                if (attempt.finished) return true;
                if (attempt.delivered > 0) return false;
                // Ninguno sirvió: la versión cambió de id. Se busca en el índice.
                store.forgetIds(learnKey);
                firstError = attempt.error;
            }
        }

        progress.onProgress(ResolutionProgress.of(
                ResolutionStage.CATALOG_REQUEST,
                "Índice live2 de Vavoo"
        ));
        Live2Snapshot snapshot = live2Index(deadline, false);
        List<CatalogEntry> matches = rankedMatches(channel, aliases, snapshot.entries);
        Attempt attempt = attemptMatches(channel, matches, snapshot, maximum, progress, deadline, sink);
        if (attempt.delivered == 0 && !snapshot.downloadedNow
                && System.currentTimeMillis() - snapshot.loadedAt >= LIVE2_REUSE_MS) {
            // Índice viejo: puede que el canal haya cambiado de id. Una vez más con el nuevo.
            if (attempt.error != null && firstError == null) firstError = attempt.error;
            snapshot = live2Index(deadline, true);
            matches = rankedMatches(channel, aliases, snapshot.entries);
            attempt = attemptMatches(channel, matches, snapshot, maximum, progress, deadline, sink);
        }
        if (attempt.delivered > 0 && !learnKey.isEmpty()) {
            List<String> learned = new ArrayList<>();
            if (attempt.winner != null) learned.add(attempt.winner);
            for (CatalogEntry match : matches) {
                if (learned.size() >= maximum) break;
                if (!learned.contains(match.id)) learned.add(match.id);
            }
            store.rememberIds(learnKey, learned, System.currentTimeMillis());
        }
        if (attempt.finished) return true;
        if (attempt.delivered > 0) return false;
        if (matches.isEmpty()) throw new IOException("El canal no aparece en el índice live2.");
        throw new IOException("Vavoo no entregó una fuente reproducible.",
                attempt.error != null ? attempt.error : firstError);
    }

    private Attempt attemptMatches(
            Channel channel,
            List<CatalogEntry> matches,
            Live2Snapshot snapshot,
            int maximum,
            ResolutionProgressListener progress,
            ResolutionDeadline deadline,
            CandidateSink sink
    ) throws IOException {
        progress.onProgress(ResolutionProgress.of(
                ResolutionStage.CATALOG_MATCHING,
                "live2 · coincidencias=" + matches.size() + " de " + snapshot.entries.size()
        ));
        if (matches.isEmpty()) return new Attempt();
        List<String> ids = new ArrayList<>();
        for (CatalogEntry match : matches) ids.add(match.id);
        return resolveIds(channel, ids, maximum, progress, deadline, sink);
    }

    /** Resuelve las copias en orden y las entrega al {@code sink}. */
    private Attempt resolveIds(
            Channel channel,
            List<String> ids,
            int maximum,
            ResolutionProgressListener progress,
            ResolutionDeadline deadline,
            CandidateSink sink
    ) throws IOException {
        Attempt attempt = new Attempt();
        int attempted = 0;
        int total = Math.min(ids.size(), maximum);
        for (String id : ids) {
            if (attempted++ >= maximum) break;
            deadline.check();
            progress.onProgress(ResolutionProgress.counted(
                    ResolutionStage.SOURCE_REQUEST,
                    attempted,
                    total,
                    "live2 · resolución " + attempted + " · id=" + id
            ));
            try {
                URI candidate = resolveLive2(id, deadline);
                if (candidate == null) continue;
                attempt.delivered++;
                if (attempt.winner == null) attempt.winner = id;
                if (sink.onCandidate(candidate, id)) {
                    attempt.winner = id;
                    attempt.finished = true;
                    rememberWinningIdentity(channel, id);
                    return attempt;
                }
            } catch (IOException error) {
                if (attempt.error == null) attempt.error = error;
            }
        }
        return attempt;
    }

    private static final class Attempt {
        int delivered;
        boolean finished;
        String winner;
        IOException error;
    }

    static final class Live2Snapshot {
        final List<CatalogEntry> entries;
        final long loadedAt;
        /** Bajado de la red durante esta búsqueda (no vale la pena volver a bajarlo). */
        final boolean downloadedNow;

        Live2Snapshot(List<CatalogEntry> entries, long loadedAt, boolean downloadedNow) {
            this.entries = entries;
            this.loadedAt = loadedAt;
            this.downloadedNow = downloadedNow;
        }
    }

    /**
     * Índice live2: memoria, si no disco, si no red. Uno de menos de una hora se usa tal cual;
     * uno de menos de un día también, y se renueva en segundo plano. {@code forceNetwork}
     * baja uno nuevo (salvo que otro hilo lo haya bajado mientras se esperaba).
     */
    private Live2Snapshot live2Index(ResolutionDeadline deadline, boolean forceNetwork) throws IOException {
        Live2Snapshot snapshot = memorySnapshot();
        if (snapshot == null) snapshot = diskSnapshot();
        if (!forceNetwork && snapshot != null) {
            long age = System.currentTimeMillis() - snapshot.loadedAt;
            if (age >= 0 && age < LIVE2_REUSE_MS) return snapshot;
            if (age >= 0 && age < LIVE2_STALE_MS) {
                refreshInBackground();
                return snapshot;
            }
        }
        long seen = snapshot == null ? 0L : snapshot.loadedAt;
        // Un solo hilo baja el índice (~1,4 MB); los alias en paralelo esperan y lo reutilizan.
        synchronized (LIVE2_DOWNLOAD_LOCK) {
            Live2Snapshot again = memorySnapshot();
            if (again != null && again.loadedAt > seen
                    && System.currentTimeMillis() - again.loadedAt < LIVE2_REUSE_MS) {
                return new Live2Snapshot(again.entries, again.loadedAt, true);
            }
            return downloadLive2(deadline);
        }
    }

    private static Live2Snapshot memorySnapshot() {
        synchronized (LIVE2_LOCK) {
            return live2Entries == null ? null : new Live2Snapshot(live2Entries, live2LoadedAt, false);
        }
    }

    /** Índice del disco; un solo hilo lo lee y los demás lo toman de memoria. */
    private static Live2Snapshot diskSnapshot() {
        VavooLive2Store store = VavooLive2Store.active();
        if (store == null) return null;
        synchronized (LIVE2_DISK_LOCK) {
            Live2Snapshot loaded = memorySnapshot();
            if (loaded != null) return loaded;
            VavooLive2Store.Snapshot disk = store.readIndex();
            if (disk == null) return null;
            synchronized (LIVE2_LOCK) {
                if (live2Entries == null) {
                    live2Entries = disk.entries;
                    live2LoadedAt = disk.loadedAt;
                }
                return new Live2Snapshot(live2Entries, live2LoadedAt, false);
            }
        }
    }

    private void refreshInBackground() {
        synchronized (LIVE2_LOCK) {
            if (live2Refreshing) return;
            live2Refreshing = true;
        }
        try {
            WORKERS.execute(() -> {
                ResolutionDeadline budget = new ResolutionDeadline(20_000);
                try (ResolutionContext.Scope ignored = new ResolutionContext(20_000).activate()) {
                    synchronized (LIVE2_DOWNLOAD_LOCK) {
                        Live2Snapshot current = memorySnapshot();
                        if (current == null
                                || System.currentTimeMillis() - current.loadedAt >= LIVE2_REUSE_MS) {
                            downloadLive2(budget);
                        }
                    }
                } catch (IOException | RuntimeException ignored) {
                    // Se usa el índice viejo; la próxima apertura lo intentará de nuevo.
                } finally {
                    synchronized (LIVE2_LOCK) {
                        live2Refreshing = false;
                    }
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException error) {
            synchronized (LIVE2_LOCK) {
                live2Refreshing = false;
            }
        }
    }

    /** Llamar con {@code LIVE2_DOWNLOAD_LOCK} tomado. */
    private Live2Snapshot downloadLive2(ResolutionDeadline deadline) throws IOException {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("User-Agent", "VAVOO/2.6");
        headers.put("Accept", "application/json");
        IOException failure = null;
        for (String base : LIVE2_BASES) {
            deadline.check();
            try {
                String url = base + "/live2/index?output=json";
                byte[] body = withDeadline(deadline, () -> httpClient.getPublicOnHosts(
                        url, headers, MAX_LIVE2_INDEX_BYTES, null, LIVE2_HOSTS).getBody());
                List<CatalogEntry> parsed = parseLive2(new String(body, StandardCharsets.UTF_8));
                if (parsed.isEmpty()) continue;
                List<CatalogEntry> immutable = Collections.unmodifiableList(parsed);
                long now = System.currentTimeMillis();
                synchronized (LIVE2_LOCK) {
                    live2Entries = immutable;
                    live2LoadedAt = now;
                }
                VavooLive2Store store = VavooLive2Store.active();
                if (store != null) {
                    try {
                        WORKERS.execute(() -> store.writeIndex(immutable, now));
                    } catch (java.util.concurrent.RejectedExecutionException ignored) {
                        // Solo se pierde la copia en disco.
                    }
                }
                return new Live2Snapshot(immutable, now, true);
            } catch (IOException error) {
                failure = error;
            }
        }
        throw new IOException("No se pudo leer el índice live2 de Vavoo.", failure);
    }

    /**
     * Entradas play3 del índice, sin el sufijo « (n)» del nombre.
     *
     * <p>Lectura directa de los campos {@code url}, {@code name} y {@code group} de cada objeto
     * (0.6.83). Antes se armaba un {@code JSONObject} por cada una de las ~10.000 entradas, y
     * antes aún el árbol completo; en una TV de 2 GB eso era CPU y GC al abrir.</p>
     */
    static List<CatalogEntry> parseLive2(String text) throws IOException {
        if (text == null) throw new IOException("Índice live2 vacío.");
        String source = text.replace("\uFEFF", "").trim();
        int arrayStart = source.indexOf('[');
        if (arrayStart < 0 || !source.endsWith("]")) {
            throw new IOException("Índice live2 inválido.");
        }
        List<CatalogEntry> result = new ArrayList<>();
        int end = source.length() - 1;
        int[] cursor = {arrayStart + 1};
        while (true) {
            skipSeparators(source, cursor, end);
            if (cursor[0] >= end) break;
            if (source.charAt(cursor[0]) != '{') throw new IOException("Índice live2 inválido.");
            cursor[0]++;
            String url = "";
            String name = "";
            String group = "";
            while (true) {
                skipSeparators(source, cursor, end);
                if (cursor[0] >= end) throw new IOException("Índice live2 inválido.");
                char current = source.charAt(cursor[0]);
                if (current == '}') {
                    cursor[0]++;
                    break;
                }
                if (current != '"') throw new IOException("Índice live2 inválido.");
                String key = readJsonString(source, cursor, end);
                skipWhitespace(source, cursor, end);
                if (cursor[0] >= end || source.charAt(cursor[0]) != ':') {
                    throw new IOException("Índice live2 inválido.");
                }
                cursor[0]++;
                skipWhitespace(source, cursor, end);
                if (cursor[0] < end && source.charAt(cursor[0]) == '"') {
                    String value = readJsonString(source, cursor, end);
                    if ("url".equals(key)) url = value;
                    else if ("name".equals(key)) name = value;
                    else if ("group".equals(key)) group = value;
                } else {
                    skipJsonValue(source, cursor, end);
                }
            }
            java.util.regex.Matcher matcher = PLAY3_ID.matcher(url);
            if (!matcher.find()) continue;
            String cleanName = COPY_SUFFIX.matcher(name).replaceFirst("").trim();
            if (AppStrings.isBlank(cleanName)) continue;
            String cleanGroup = group.trim();
            result.add(new CatalogEntry(matcher.group(1), cleanName, baseCountry(cleanGroup), cleanGroup));
        }
        return result;
    }

    private static void skipWhitespace(String source, int[] cursor, int end) {
        while (cursor[0] < end && Character.isWhitespace(source.charAt(cursor[0]))) cursor[0]++;
    }

    private static void skipSeparators(String source, int[] cursor, int end) {
        while (cursor[0] < end
                && (Character.isWhitespace(source.charAt(cursor[0])) || source.charAt(cursor[0]) == ',')) {
            cursor[0]++;
        }
    }

    /** Lee una cadena JSON que empieza en el cursor (en la comilla) y deja el cursor después. */
    private static String readJsonString(String source, int[] cursor, int end) throws IOException {
        int index = cursor[0] + 1;
        StringBuilder value = null;
        int runStart = index;
        while (index < end) {
            char current = source.charAt(index);
            if (current == '"') {
                cursor[0] = index + 1;
                if (value == null) return source.substring(runStart, index);
                return value.append(source, runStart, index).toString();
            }
            if (current != '\\') {
                index++;
                continue;
            }
            if (value == null) value = new StringBuilder();
            value.append(source, runStart, index);
            if (index + 1 >= end) break;
            char escape = source.charAt(index + 1);
            index += 2;
            switch (escape) {
                case 'n': value.append('\n'); break;
                case 't': value.append('\t'); break;
                case 'r': value.append('\r'); break;
                case 'b': value.append('\b'); break;
                case 'f': value.append('\f'); break;
                case 'u':
                    if (index + 4 > end) throw new IOException("Índice live2 inválido.");
                    try {
                        value.append((char) Integer.parseInt(source.substring(index, index + 4), 16));
                    } catch (NumberFormatException error) {
                        throw new IOException("Índice live2 inválido.", error);
                    }
                    index += 4;
                    break;
                default: value.append(escape); break;
            }
            runStart = index;
        }
        throw new IOException("Índice live2 inválido.");
    }

    /** Salta un valor que no es cadena (número, literal u objeto/array anidado). */
    private static void skipJsonValue(String source, int[] cursor, int end) throws IOException {
        int depth = 0;
        while (cursor[0] < end) {
            char current = source.charAt(cursor[0]);
            if (current == '"') {
                readJsonString(source, cursor, end);
                continue;
            }
            if (current == '{' || current == '[') depth++;
            else if (current == '}' || current == ']') {
                if (depth == 0) return;
                depth--;
            } else if (current == ',' && depth == 0) {
                return;
            }
            cursor[0]++;
        }
        throw new IOException("Índice live2 inválido.");
    }

    /**
     * Libera el índice en memoria cuando Android avisa de presión de memoria. La copia en
     * disco y los ids guardados quedan: la próxima apertura no vuelve a la red por esto.
     */
    static void clearMemoryCaches() {
        synchronized (LIVE2_LOCK) {
            live2Entries = null;
            live2LoadedAt = 0L;
        }
    }

    /** Solo pruebas: vuelve al primer dominio de /live/resolve. */
    static void resetPreferredBaseForTests() {
        preferredV2Base = 0;
    }

    /**
     * Pide el enlace de una copia. Empieza por el dominio que contestó primero la última vez;
     * si no contesta en {@link #HEDGE_DELAY_MS} (o falla), se pregunta al siguiente a la vez y
     * gana el primero que entregue una URL válida. Los demás se cancelan.
     */
    private URI resolveLive2(String id, ResolutionDeadline deadline) throws IOException {
        if (!id.matches("\\d{1,20}")) throw new IOException("Id live2 inválido.");
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("User-Agent", "MediaHubMX/2");
        headers.put("Accept", "application/json");
        int count = V2_BASES.length;
        int first = Math.floorMod(preferredV2Base, count);
        ResolutionContext parent = ResolutionContext.current();
        java.util.concurrent.ExecutorCompletionService<Hedge> done =
                new java.util.concurrent.ExecutorCompletionService<>(WORKERS);
        List<ResolutionContext> children = new ArrayList<>();
        int launched = 0;
        int finished = 0;
        IOException failure = null;
        try {
            launched = launchResolve(done, children, parent, deadline, id, headers, (first + launched) % count, launched);
            while (finished < launched) {
                deadline.check();
                long wait = launched < count
                        ? Math.min(HEDGE_DELAY_MS, deadline.remainingMillis())
                        : deadline.remainingMillis();
                java.util.concurrent.Future<Hedge> next =
                        done.poll(Math.max(1L, wait), java.util.concurrent.TimeUnit.MILLISECONDS);
                if (next == null) {
                    if (launched < count) {
                        launched = launchResolve(done, children, parent, deadline, id, headers,
                                (first + launched) % count, launched);
                    }
                    continue;
                }
                finished++;
                Hedge result = next.get();
                if (result.uri != null) {
                    preferredV2Base = result.base;
                    return result.uri;
                }
                if (failure == null) failure = result.error;
                if (launched < count) {
                    launched = launchResolve(done, children, parent, deadline, id, headers,
                            (first + launched) % count, launched);
                }
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IOException("Solicitud cancelada.", interrupted);
        } catch (java.util.concurrent.ExecutionException error) {
            throw new IOException("No se pudo completar la solicitud Vavoo.", error.getCause());
        } finally {
            for (ResolutionContext child : children) child.cancel();
        }
        throw new IOException("La vía live2 no resolvió el canal.", failure);
    }

    private int launchResolve(
            java.util.concurrent.ExecutorCompletionService<Hedge> done,
            List<ResolutionContext> children,
            ResolutionContext parent,
            ResolutionDeadline deadline,
            String id,
            Map<String, String> headers,
            int baseIndex,
            int launched
    ) throws IOException {
        deadline.check();
        long remaining = Math.max(1L, deadline.remainingMillis());
        ResolutionContext context = parent == null ? new ResolutionContext(remaining) : parent.child(remaining);
        children.add(context);
        String base = V2_BASES[baseIndex];
        java.util.concurrent.Callable<Hedge> task = () -> {
            try (ResolutionContext.Scope ignored = context.activate()) {
                context.check();
                String url = base + "/live/resolve?url="
                        + java.net.URLEncoder.encode(base + "/live/play/" + id, StandardCharsets.UTF_8.name());
                byte[] body = httpClient.getPublicOnHosts(
                        url, headers, MAX_RESOLVE_BYTES, null, V2_HOSTS).getBody();
                JSONObject object = new JSONObject(new String(body, StandardCharsets.UTF_8).trim());
                String candidate = object.optString("url", "").trim();
                URI uri = AppStrings.isBlank(candidate) ? null : URI.create(candidate);
                if (uri != null && uri.getHost() != null
                        && ("https".equalsIgnoreCase(uri.getScheme())
                        || "http".equalsIgnoreCase(uri.getScheme()))) {
                    return new Hedge(baseIndex, uri, null);
                }
                return new Hedge(baseIndex, null, new IOException("Vavoo no entregó un enlace."));
            } catch (IOException error) {
                return new Hedge(baseIndex, null, error);
            } catch (Exception error) {
                return new Hedge(baseIndex, null, new IOException("Vavoo devolvió una fuente inválida.", error));
            }
        };
        try {
            done.submit(task);
        } catch (java.util.concurrent.RejectedExecutionException error) {
            throw new IOException("Sin hilos libres para consultar Vavoo.", error);
        }
        return launched + 1;
    }

    private static final class Hedge {
        final int base;
        final URI uri;
        final IOException error;

        Hedge(int base, URI uri, IOException error) {
            this.base = base;
            this.uri = uri;
            this.error = error;
        }
    }
    void clear() {
        synchronized (stateLock) {
            winningIdentityByChannel.clear();
        }
    }

    /** Runs one network operation in a child context bounded by the shared deadline. */
    private <T> T withDeadline(
            ResolutionDeadline deadline,
            IoOperation<T> operation
    ) throws IOException {
        deadline.check();
        ResolutionContext parent = ResolutionContext.current();
        ResolutionContext context = parent == null
                ? new ResolutionContext(deadline.remainingMillis())
                : parent.child(deadline.remainingMillis());
        try (ResolutionContext.Scope ignored = context.activate()) {
            deadline.check();
            context.check();
            try {
                return operation.call();
            } catch (IOException error) {
                throw error;
            } catch (Exception error) {
                throw new IOException("No se pudo completar la solicitud Vavoo.", error);
            }
        }
    }

    private interface IoOperation<T> {
        T call() throws Exception;
    }

    List<CatalogEntry> rankedMatches(
            Channel channel,
            List<String> aliases,
            List<CatalogEntry> entries
    ) {
        List<Target> targets = targets(channel, aliases);
        List<ScoredEntry> scored = new ArrayList<>();
        String explicitId = attribute(channel, "x-resolver-id");
        String rememberedId = rememberedWinningIdentity(channel);
        // Los datos del canal no cambian dentro del recorrido: se calculan una
        // vez. Antes se normalizaban de nuevo por cada una de las ~9.500
        // entradas del índice, con regex y Normalizer, en cada alias.
        String channelCountry = countryKey(attribute(channel, "tvg-country"));
        String declaredNumber = declaredNumber(channel);
        for (CatalogEntry entry : entries) {
            if (exactAliasOnly && targets.stream().noneMatch(target ->
                    target.exactName.equals(entry.exactName)
                            && strictCompatible(target, entry))) continue;
            if (!channelCountry.isEmpty() && !channelCountry.equals(entry.countryKey)) continue;
            if (!declaredNumber.isEmpty() && !declaredNumber.equals(entry.number)) continue;
            if (!strictTargetsCompatible(targets, entry)) continue;
            int best = -1;
            // A stable identity is authoritative for the name lookup. The
            // channel-level country/number guard above still applies, so an
            // ID can rescue a renamed catalogue entry without crossing a
            // declared regional or numeric boundary.
            if (!AppStrings.isBlank(explicitId) && explicitId.equalsIgnoreCase(entry.id)) {
                best = 2_000;
            }
            if (!AppStrings.isBlank(rememberedId) && rememberedId.equalsIgnoreCase(entry.id)) {
                best = 3_000;
            }
            for (Target target : targets) {
                int score = score(target, entry);
                if (score > best) best = score;
            }
            if (best >= 100) scored.add(new ScoredEntry(entry, best));
        }
        Collections.sort(scored, new Comparator<ScoredEntry>() {
            @Override
            public int compare(ScoredEntry left, ScoredEntry right) {
                int byScore = Integer.compare(right.score, left.score);
                if (byScore != 0) return byScore;
                int byId = left.entry.id.compareToIgnoreCase(right.entry.id);
                return byId != 0 ? byId : left.entry.name.compareTo(right.entry.name);
            }
        });
        List<CatalogEntry> result = new ArrayList<>();
        for (ScoredEntry value : scored) result.add(value.entry);
        return result;
    }

    private static int score(Target target, CatalogEntry entry) {
        if (!strictCompatible(target, entry)) return -1;

        String exactEntry = entry.exactName;
        String relaxedEntry = entry.relaxedName;
        int score;
        if (target.exactName.equals(exactEntry)) {
            score = 180;
        } else if (target.relaxedName.equals(relaxedEntry)) {
            score = 140;
        } else if (relaxedEntry.startsWith(target.relaxedName)
                || target.relaxedName.startsWith(relaxedEntry)) {
            score = 105;
        } else {
            return -1;
        }
        if (target.countryDeclared) score += 80;
        if (target.numberDeclared) score += 80;
        if (entry.backupOrLocal) score -= 10;
        if (entry.hd) score += 4;
        return score;
    }

    private static boolean strictCompatible(Target target, CatalogEntry entry) {
        if (target == null || entry == null) return false;
        if (target.numberDeclared && !target.number.equals(entry.number)) return false;
        return !target.countryDeclared || target.country.equals(entry.countryKey);
    }

    /**
     * Do not let a relaxed target silently widen a declared alias constraint.
     * Multiple aliases may intentionally declare different countries or
     * numbers, so an entry is accepted when it matches at least one declared
     * value of each kind.
     */
    private static boolean strictTargetsCompatible(
            List<Target> targets,
            CatalogEntry entry
    ) {
        boolean countryDeclared = false;
        boolean countryMatched = false;
        boolean numberDeclared = false;
        boolean numberMatched = false;
        for (Target target : targets) {
            if (target.countryDeclared) {
                countryDeclared = true;
                if (target.country.equals(entry.countryKey)) countryMatched = true;
            }
            if (target.numberDeclared) {
                numberDeclared = true;
                if (target.number.equals(entry.number)) numberMatched = true;
            }
        }
        return (!countryDeclared || countryMatched)
                && (!numberDeclared || numberMatched);
    }

    /**
     * Número declarado por el canal (atributo o nombre), solo dígitos.
     * Se calcula una vez por búsqueda y no por cada entrada del catálogo.
     */
    private static String declaredNumber(Channel channel) {
        String name = attribute(channel, "tvg-name");
        if (AppStrings.isBlank(name) && channel != null) name = channel.getName();
        String declaredNumber = firstNonBlank(
                attribute(channel, "tvg-number"),
                attribute(channel, "channel-number"),
                attribute(channel, "x-resolver-number")
        );
        if (AppStrings.isBlank(declaredNumber)) declaredNumber = extractNumber(name);
        return digitsOnly(declaredNumber);
    }

    /** Package-visible for resolver contract tests; uses the same production rule. */
    static boolean strictChannelCompatible(
            String channelName,
            String channelCountry,
            String channelNumber,
            String candidateName,
            String candidateCountry
    ) {
        String country = countryKey(channelCountry);
        if (!AppStrings.isBlank(country) && !country.equals(countryKey(candidateCountry))) return false;
        String declaredNumber = channelNumber == null ? "" : channelNumber.trim();
        if (AppStrings.isBlank(declaredNumber)) declaredNumber = extractNumber(channelName);
        return AppStrings.isBlank(declaredNumber)
                || digitsOnly(declaredNumber)
                .equals(extractNumber(candidateName));
    }

    private static List<Target> targets(Channel channel, List<String> aliases) {
        LinkedHashMap<String, Target> targets = new LinkedHashMap<>();
        if (aliases != null) {
            for (String alias : aliases) {
                Target target = targetFromAlias(alias);
                if (target != null) targets.put(target.key(), target);
            }
        }
        // A valid stable alias wins over a mutable display name. Do not spend
        // the resolution budget searching a user-renamed title or another region.
        if (!targets.isEmpty()) return new ArrayList<>(targets.values());
        String name = attribute(channel, "tvg-name");
        if (AppStrings.isBlank(name)) name = channel.getName();
        String country = countryKey(attribute(channel, "tvg-country"));
        String declaredNumber = firstNonBlank(
                attribute(channel, "tvg-number"),
                attribute(channel, "channel-number"),
                attribute(channel, "x-resolver-number")
        );
        Target channelTarget = new Target(
                name,
                country,
                AppStrings.isBlank(declaredNumber) ? extractNumber(name) : declaredNumber
        );
        if (!AppStrings.isBlank(channelTarget.relaxedName)) targets.put(channelTarget.key(), channelTarget);
        return new ArrayList<>(targets.values());
    }

    static Target targetFromAlias(String alias) {
        if (alias == null || AppStrings.isBlank(alias)) return null;
        try {
            String decoded = URLDecoder.decode(alias.trim(), StandardCharsets.UTF_8.name());
            if (decoded.regionMatches(true, 0, "vavoo_", 0, 6)) {
                decoded = decoded.substring(6);
            }
            String[] parts = decoded.split("\\|");
            String name = parts.length == 0 ? "" : parts[0];
            String country = "";
            String number = "";
            for (int index = 1; index < parts.length; index++) {
                String part = parts[index].trim();
                int separator = part.indexOf(':');
                if (separator <= 0) continue;
                String key = part.substring(0, separator).trim().toLowerCase(Locale.ROOT);
                String value = part.substring(separator + 1).trim();
                if ("group".equals(key) || "country".equals(key)) {
                    country = countryKey(value);
                } else if ("number".equals(key)
                        || "channel".equals(key)
                        || "channelnumber".equals(key)
                        || "num".equals(key)) {
                    number = value;
                }
            }
            Target target = new Target(name, country, number);
            return AppStrings.isBlank(target.relaxedName) ? null : target;
        } catch (Exception ignored) {
            return null;
        }
    }

    private void rememberWinningIdentity(Channel channel, String identity) {
        if (identity == null || AppStrings.isBlank(identity)) return;
        synchronized (stateLock) {
            winningIdentityByChannel.put(channelIdentity(channel), identity.trim());
        }
    }

    private String rememberedWinningIdentity(Channel channel) {
        synchronized (stateLock) {
            String value = winningIdentityByChannel.get(channelIdentity(channel));
            return value == null ? "" : value;
        }
    }

    private static String channelIdentity(Channel channel) {
        String configured = attribute(channel, "x-resolver-id");
        if (!AppStrings.isBlank(configured)) return "id:" + configured.toLowerCase(Locale.ROOT);
        String tvgId = channel == null ? "" : channel.getTvgId();
        if (tvgId != null && !AppStrings.isBlank(tvgId)) {
            return "tvg:" + tvgId.trim().toLowerCase(Locale.ROOT);
        }
        return "name:" + (channel == null || channel.getName() == null
                ? ""
                : channel.getName().trim().toLowerCase(Locale.ROOT));
    }

    static String baseCountry(String group) {
        if (group == null) return "";
        String result = group.trim();
        for (String separator : new String[]{"➾", "⟾", "->", "→", "»", "›"}) {
            int position = result.indexOf(separator);
            if (position >= 0) result = result.substring(0, position).trim();
        }
        return result;
    }

    /*
     * Expresiones compiladas una sola vez (0.6.83). Antes {@code String.replaceAll} compilaba
     * cada una en cada llamada: ~10.000 entradas × 2 nombres × 5 expresiones al preparar el
     * índice, ~11 s en el emulador recién abierto (medido: 14 s para resolver DAZN F1 con el
     * índice ya en disco).
     */
    private static final java.util.regex.Pattern MARKS = java.util.regex.Pattern.compile("\\p{M}+");
    private static final java.util.regex.Pattern SOURCE_SUFFIX =
            java.util.regex.Pattern.compile("(?i)\\s*\\.[bcs]\\s*$");
    private static final java.util.regex.Pattern RELAXED_GROUP =
            java.util.regex.Pattern.compile("(?i)\\([^)]*(backup|local|event)[^)]*\\)");
    private static final java.util.regex.Pattern RELAXED_WORDS =
            java.util.regex.Pattern.compile("(?i)\\b(fhd|uhd|hd|sd|hevc|h265|raw|4k|backup|local)\\b");
    private static final java.util.regex.Pattern NON_ALNUM = java.util.regex.Pattern.compile("[^a-z0-9]+");
    private static final java.util.regex.Pattern NON_DIGIT = java.util.regex.Pattern.compile("[^0-9]");
    private static final java.util.regex.Pattern FIRST_NUMBER =
            java.util.regex.Pattern.compile("(?:^|\\D)(\\d+)(?:\\D|$)");
    /** Pocos países distintos en el índice: se normalizan una vez. */
    private static final java.util.concurrent.ConcurrentHashMap<String, String> COUNTRY_KEYS =
            new java.util.concurrent.ConcurrentHashMap<>();

    static String digitsOnly(String value) {
        return value == null ? "" : NON_DIGIT.matcher(value).replaceAll("");
    }

    private static String normalizedName(String value, boolean relaxed) {
        if (value == null) return "";
        // En ASCII la forma NFD es la misma y no hay marcas: se evita Normalizer.
        String result = isAscii(value)
                ? value
                : MARKS.matcher(Normalizer.normalize(value, Normalizer.Form.NFD)).replaceAll("");
        result = SOURCE_SUFFIX.matcher(result).replaceAll("").toLowerCase(Locale.ROOT);
        if (relaxed) {
            result = RELAXED_GROUP.matcher(result).replaceAll(" ");
            result = RELAXED_WORDS.matcher(result).replaceAll(" ");
        }
        return NON_ALNUM.matcher(result).replaceAll("").trim();
    }

    private static boolean isAscii(String value) {
        for (int index = 0; index < value.length(); index++) {
            if (value.charAt(index) > 127) return false;
        }
        return true;
    }

    private static String extractNumber(String value) {
        if (value == null) return "";
        java.util.regex.Matcher matcher = FIRST_NUMBER.matcher(value);
        return matcher.find() ? matcher.group(1) : "";
    }

    private static String countryKey(String value) {
        if (value == null) return "";
        String cached = COUNTRY_KEYS.get(value);
        if (cached != null) return cached;
        String computed = computeCountryKey(value);
        if (COUNTRY_KEYS.size() < 512) COUNTRY_KEYS.put(value, computed);
        return computed;
    }

    private static String computeCountryKey(String value) {
        String key = normalizedName(value, false);
        return switch (key) {
            case "uk", "gb", "greatbritain", "unitedkingdom" -> "unitedkingdom";
            case "us", "usa", "unitedstates" -> "unitedstates";
            case "ar", "argentina" -> "argentina";
            case "es", "spain", "espana" -> "spain";
            case "fr", "france" -> "france";
            case "de", "germany", "deutschland" -> "germany";
            case "it", "italy", "italia" -> "italy";
            case "pt", "portugal" -> "portugal";
            case "nl", "netherlands" -> "netherlands";
            case "pl", "poland" -> "poland";
            case "tr", "turkey", "turkiye" -> "turkey";
            case "ie", "ireland" -> "ireland";
            default -> key;
        };
    }

    private static String attribute(Channel channel, String key) {
        if (channel == null || channel.getAttributes() == null) return "";
        String value = channel.getAttributes().get(key);
        return value == null ? "" : value.trim();
    }

    private static String firstNonBlank(String... values) {
        if (values == null) return "";
        for (String value : values) {
            if (value != null && !AppStrings.isBlank(value)) return value.trim();
        }
        return "";
    }

    private static Set<String> setOf(String... values) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        Collections.addAll(result, values);
        return Collections.unmodifiableSet(result);
    }

    static final class Target {
        final String searchName;
        final String exactName;
        final String relaxedName;
        final String country;
        final String number;
        final boolean countryDeclared;
        final boolean numberDeclared;

        Target(String name, String country) {
            this(name, country, "");
        }

        Target(String name, String country, String number) {
            this.searchName = name == null ? "" : name.trim();
            this.exactName = normalizedName(name, false);
            this.relaxedName = normalizedName(name, true);
            this.country = country == null ? "" : countryKey(country);
            this.number = number == null || AppStrings.isBlank(number)
                    ? extractNumber(name)
                    : digitsOnly(number);
            this.countryDeclared = !AppStrings.isBlank(this.country);
            this.numberDeclared = !AppStrings.isBlank(this.number);
        }

        String key() {
            return exactName + "|" + country + "|" + number;
        }

    }

    static final class CatalogEntry {
        final String id;
        final String name;
        final String country;
        final String group;
        /*
         * Campos derivados del nombre/país. Se calculan al leer el catálogo
         * (una vez por entrada) para que cada búsqueda no repita Normalizer y
         * regex sobre las ~9.500 entradas del índice live2. En una TV el
         * recorrido completo pasaba de decenas de ms a ~1 ms.
         */
        final String exactName;
        final String relaxedName;
        final String countryKey;
        final String number;
        final boolean backupOrLocal;
        final boolean hd;

        /** Entrada del disco con los campos ya calculados ({@link VavooLive2Store}). */
        CatalogEntry(String id, String name, String country, String group, String exactName,
                String relaxedName, String countryKey, String number, boolean backupOrLocal, boolean hd) {
            this.id = id;
            this.name = name;
            this.country = country;
            this.group = group;
            this.exactName = exactName;
            this.relaxedName = relaxedName;
            this.countryKey = countryKey;
            this.number = number;
            this.backupOrLocal = backupOrLocal;
            this.hd = hd;
        }

        CatalogEntry(String id, String name, String country, String group) {
            this.id = id;
            this.name = name;
            this.country = country;
            this.group = group;
            this.exactName = normalizedName(name, false);
            this.relaxedName = normalizedName(name, true);
            this.countryKey = countryKey(country);
            this.number = extractNumber(name);
            String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
            this.backupOrLocal = lower.contains("backup") || lower.contains("local");
            this.hd = lower.contains("hd") || lower.contains("fhd");
        }
    }

    private static final class ScoredEntry {
        final CatalogEntry entry;
        final int score;

        ScoredEntry(CatalogEntry entry, int score) {
            this.entry = entry;
            this.score = score;
        }
    }
}
