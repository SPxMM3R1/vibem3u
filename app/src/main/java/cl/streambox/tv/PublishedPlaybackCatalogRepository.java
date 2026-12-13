package cl.streambox.tv;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import android.content.Context;

/**
 * Reads the public playback configuration; redirects stay pinned to raw GitHub.
 *
 * <p>Desde la 0.5.85 cada documento descargado bien se guarda en disco: la app arranca al
 * instante con el último catálogo conocido y lo renueva en segundo plano. Solo se guarda la
 * configuración pública publicada por Lista M3U (sin tokens ni URLs firmadas).</p>
 */
final class PublishedPlaybackCatalogRepository {
    /**
     * Catálogo liviano (0.6.72): el layout del editor sin sus ~16 mil filas borradas. Leer el
     * completo costaba segundos de CPU en cada arranque y en cada renovación; mientras tanto la
     * TV mostraba la numeración y la guía anteriores.
     */
    static final String LAYOUT_URL =
            "https://raw.githubusercontent.com/SPxMM3R1/lista-m3u/main/data/app-layout.json";
    /** Layout completo del editor: solo si el liviano no se puede leer. */
    static final String FULL_LAYOUT_URL =
            "https://raw.githubusercontent.com/SPxMM3R1/lista-m3u/main/data/channel-editor-layout.json";
    /** Enlaces directos Highfly que el runner renueva cada 30 minutos. */
    static final String HIGHFLY_LINKS_URL =
            "https://raw.githubusercontent.com/SPxMM3R1/lista-m3u/main/data/highfly-live.json";
    static final String TVVOO_VARIANTS_URL =
            "https://raw.githubusercontent.com/SPxMM3R1/lista-m3u/main/data/tvvoo-variantes.json";
    /** Copias de Lista 2 que respaldan a canales de Lista 1 (backups.json, en la raiz). */
    static final String BACKUPS_URL =
            "https://raw.githubusercontent.com/SPxMM3R1/lista-m3u/main/backups.json";
    static final String LAYOUT_FILE = "layout.json";
    static final String HIGHFLY_LINKS_FILE = "highfly-live.json";
    static final String TVVOO_VARIANTS_FILE = "tvvoo-variantes.json";
    static final String BACKUPS_FILE = "backups.json";
    /** Canales de adultos que se ocultan sin la clave (adultos.json, en la raiz). */
    static final String ADULT_URL =
            "https://raw.githubusercontent.com/SPxMM3R1/lista-m3u/main/adultos.json";
    static final String ADULT_FILE = "adultos.json";
    private static final String CACHE_DIR = "published_catalog";
    private static final Set<String> ALLOWED_HOSTS = Collections.unmodifiableSet(
            new HashSet<>(Collections.singletonList("raw.githubusercontent.com"))
    );
    private final TokenHttpClient httpClient;
    /** Null en pruebas sin almacenamiento: entonces no se guarda nada. */
    private final File cacheDir;

    PublishedPlaybackCatalogRepository(Context context) {
        this(context, new TokenHttpClient(6_000, 15_000));
    }

    PublishedPlaybackCatalogRepository(Context context, TokenHttpClient httpClient) {
        if (context == null) throw new IllegalArgumentException("context");
        this.httpClient = httpClient == null ? new TokenHttpClient(6_000, 15_000) : httpClient;
        Context application = context.getApplicationContext();
        File filesDir = (application == null ? context : application).getFilesDir();
        this.cacheDir = filesDir == null ? null : new File(filesDir, CACHE_DIR);
    }

    /** Solo para pruebas: la carpeta es la de caché de documentos, sin Context. */
    PublishedPlaybackCatalogRepository(File cacheDir, TokenHttpClient httpClient) {
        this.httpClient = httpClient == null ? new TokenHttpClient(6_000, 15_000) : httpClient;
        this.cacheDir = cacheDir;
    }

    static void clearRetiredLocalSelections(Context context) {
        if (context == null) throw new IllegalArgumentException("context");
        Context application = context.getApplicationContext();
        if (application == null) application = context;
        for (String preferenceName : new String[] {
                "tvvoo_selection",
                "highfly_selection",
                "published_playback_catalog"
        }) {
            application.getSharedPreferences(preferenceName, Context.MODE_PRIVATE)
                    .edit()
                    .clear()
                    .apply();
        }
    }

    /** Descarga el catálogo (layout del editor), lo guarda y devuelve el documento crudo. */
    String fetchLayoutDocument() throws IOException {
        Download downloaded;
        try {
            downloaded = download(LAYOUT_URL, PublishedPlaybackCatalog.MAX_BYTES, LAYOUT_FILE);
            PublishedPlaybackCatalog.parse(downloaded.document);
        } catch (IOException light) {
            downloaded = download(FULL_LAYOUT_URL, PublishedPlaybackCatalog.MAX_BYTES, LAYOUT_FILE);
            // Solo se guarda un documento válido: uno roto no reemplaza al último bueno.
            PublishedPlaybackCatalog.parse(downloaded.document);
        }
        if (!downloaded.notModified) {
            store(LAYOUT_FILE, downloaded.document, downloaded.etag);
        }
        return downloaded.document;
    }

    PublishedPlaybackCatalog refresh() throws IOException {
        return PublishedPlaybackCatalog.parse(fetchLayoutDocument());
    }

    /** Descarga los enlaces directos Highfly; un fallo solo deja el resolutor de siempre. */
    String fetchHighflyLinks() throws IOException {
        Download downloaded = download(
                HIGHFLY_LINKS_URL, PublishedHighflyLinks.MAX_BYTES, HIGHFLY_LINKS_FILE);
        if (!downloaded.notModified) {
            store(HIGHFLY_LINKS_FILE, downloaded.document, downloaded.etag);
        }
        return downloaded.document;
    }

    String fetchTvVooVariants() throws IOException {
        Download downloaded = download(
                TVVOO_VARIANTS_URL, PublishedTvVooVariants.MAX_BYTES, TVVOO_VARIANTS_FILE);
        if (!downloaded.notModified) {
            store(TVVOO_VARIANTS_FILE, downloaded.document, downloaded.etag);
        }
        return downloaded.document;
    }

    /** Copias de respaldo de Lista 2: un fallo solo deja los canales sin respaldo directo. */
    String fetchDirectBackups() throws IOException {
        Download downloaded = download(
                BACKUPS_URL, PublishedDirectBackups.MAX_BYTES, BACKUPS_FILE);
        if (!downloaded.notModified) {
            store(BACKUPS_FILE, downloaded.document, downloaded.etag);
        }
        return downloaded.document;
    }

    /** Lista de canales de adultos; un fallo deja la última guardada. */
    String fetchAdultChannels() throws IOException {
        Download downloaded = download(ADULT_URL, AdultChannels.MAX_BYTES, ADULT_FILE);
        if (!downloaded.notModified
                && !AdultChannels.parse(downloaded.document).isEmpty()) {
            store(ADULT_FILE, downloaded.document, downloaded.etag);
        }
        return downloaded.document;
    }

    /** Último documento guardado con ese nombre, o null si no hay. */
    String cached(String name) {
        if (cacheDir == null) return null;
        File file = new File(cacheDir, name);
        if (!file.isFile() || file.length() <= 0L || file.length() > PublishedPlaybackCatalog.MAX_BYTES) {
            return null;
        }
        try {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (IOException | RuntimeException unreadable) {
            return null;
        }
    }

    /**
     * Pedido condicional: con documento y ETag guardados manda {@code If-None-Match} y un
     * {@code 304} devuelve lo guardado sin bajar el cuerpo otra vez.
     */
    private Download download(String url, int maxBytes, String name) throws IOException {
        String cached = cached(name);
        String etag = cached != null ? storedEtag(name) : null;
        try {
            TokenHttpClient.Response response = httpClient.getPublicOnHosts(
                    url,
                    requestHeaders(etag),
                    maxBytes,
                    null,
                    ALLOWED_HOSTS
            );
            return new Download(
                    new String(response.getBody(), StandardCharsets.UTF_8),
                    etagOf(response.getHeaders()),
                    false
            );
        } catch (TokenHttpClient.HttpStatusException error) {
            if (error.getStatusCode() != 304) throw error;
            if (cached != null) return new Download(cached, etag, true);
            // 304 sin copia guardada: repetir una vez sin validador.
            TokenHttpClient.Response response = httpClient.getPublicOnHosts(
                    url,
                    requestHeaders(null),
                    maxBytes,
                    null,
                    ALLOWED_HOSTS
            );
            return new Download(
                    new String(response.getBody(), StandardCharsets.UTF_8),
                    etagOf(response.getHeaders()),
                    false
            );
        }
    }

    /** ETag de la respuesta, sin distinguir mayúsculas (en HTTP/2 llega como {@code etag}). */
    static String etagOf(Map<String, String> headers) {
        if (headers == null) return null;
        for (Map.Entry<String, String> header : headers.entrySet()) {
            if (header.getKey() != null
                    && "ETag".equalsIgnoreCase(header.getKey())
                    && header.getValue() != null) {
                String value = header.getValue().trim();
                if (!value.isEmpty()) return value;
            }
        }
        return null;
    }

    /** Cabeceras del pedido: {@code If-None-Match} solo cuando hay ETag guardado. */
    static Map<String, String> requestHeaders(String etag) {
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Accept", "application/json");
        if (etag != null && !etag.trim().isEmpty()) {
            headers.put("If-None-Match", etag.trim());
        }
        return headers;
    }

    /** ETag guardado junto al documento {@code <name>}, o null si no hay. */
    private String storedEtag(String name) {
        if (cacheDir == null) return null;
        File file = new File(cacheDir, name + ".etag");
        if (!file.isFile() || file.length() <= 0L || file.length() > 8192L) return null;
        try {
            String value = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)
                    .trim();
            return value.isEmpty() ? null : value;
        } catch (IOException | RuntimeException unreadable) {
            return null;
        }
    }

    /**
     * Guarda documento y su ETag juntos; sin ETag se borra el anterior para que no
     * valide un documento distinto en la próxima revisión.
     */
    private void store(String name, String document, String etag) {
        if (!writeAtomically(name, document)) return;
        String value = etag == null ? "" : etag.trim();
        if (!value.isEmpty()) {
            writeAtomically(name + ".etag", value);
        } else if (cacheDir != null) {
            try {
                Files.deleteIfExists(new File(cacheDir, name + ".etag").toPath());
            } catch (IOException | RuntimeException ignored) {
                // Queda el ETag viejo: a lo sumo se vuelve a bajar el documento.
            }
        }
    }

    /** Escritura atómica: un corte de luz no deja un archivo a medias. */
    private boolean writeAtomically(String name, String document) {
        if (cacheDir == null || document == null) return false;
        try {
            if (!cacheDir.isDirectory() && !cacheDir.mkdirs()) return false;
            File temporary = new File(cacheDir, name + ".tmp");
            try (FileOutputStream output = new FileOutputStream(temporary)) {
                output.write(document.getBytes(StandardCharsets.UTF_8));
                output.getFD().sync();
            }
            File target = new File(cacheDir, name);
            if (temporary.renameTo(target)) return true;
            Files.deleteIfExists(target.toPath());
            if (temporary.renameTo(target)) return true;
            Files.deleteIfExists(temporary.toPath());
            return false;
        } catch (IOException | RuntimeException ignored) {
            // Sin caché la app funciona como antes: espera la red.
            return false;
        }
    }

    private static final class Download {
        private final String document;
        private final String etag;
        private final boolean notModified;

        Download(String document, String etag, boolean notModified) {
            this.document = document;
            this.etag = etag;
            this.notModified = notModified;
        }
    }
}
