package cl.streambox.tv;

import android.content.Context;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class PlaylistRepository {
    private static final int MAX_PLAYLIST_BYTES = 8 * 1024 * 1024;
    private static final String USER_AGENT = AppUserAgent.VALUE;
    private static final String ACCEPT =
            "application/vnd.apple.mpegurl, audio/x-mpegurl, text/plain, */*";

    private final HttpResourceCache cache;

    public PlaylistRepository(Context context) {
        cache = new HttpResourceCache(
                context,
                "playlist_cache",
                4,
                16L * 1024L * 1024L,
                false
        );
    }

    /**
     * Hash del contenido ya revisado por {@link M3uCacheSanitizer} en esta sesión (0.6.17): la
     * lectura de disco y el refresco de red leían y saneaban la misma lista dos veces al abrir.
     */
    private final java.util.Map<String, Integer> verifiedCacheHashes =
            java.util.Collections.synchronizedMap(new java.util.HashMap<>());

    public Playlist loadCached(String url) throws IOException {
        URI playlistUri = parseUri(url);
        HttpResourceCache.CachedResource resource = readSanitizedCached(url);
        if (resource == null) return null;
        return parseCachedOrRemove(url, resource, playlistUri);
    }

    public LoadResult downloadIfChanged(String url) throws IOException {
        URI playlistUri = parseUri(url);
        HttpResourceCache.CachedResource cached = readSanitizedCached(url);
        HttpResourceCache.FetchResult fetched = cache.fetch(
                url,
                MAX_PLAYLIST_BYTES,
                USER_AGENT,
                ACCEPT
        );
        Playlist playlist;
        try {
            playlist = parseAndValidate(fetched.getResource().getBytes(), playlistUri);
        } catch (IOException error) {
            if (fetched.isChanged()) throw error;

            // A partially written or obsolete cached file must not block a
            // fresh request forever after a 304 or a temporary network error.
            cache.remove(url);
            cached = null;
            fetched = cache.fetch(url, MAX_PLAYLIST_BYTES, USER_AGENT, ACCEPT);
            playlist = parseAndValidate(fetched.getResource().getBytes(), playlistUri);
        }

        byte[] diskContent;
        if (!fetched.isChanged() && cached != null
                && Arrays.equals(cached.getBytes(), fetched.getResource().getBytes())) {
            // 304: lo guardado ya está saneado (readSanitizedCached); no se rehace.
            diskContent = cached.getBytes();
        } else {
            String content = new String(
                    fetched.getResource().getBytes(),
                    StandardCharsets.UTF_8
            );
            diskContent = M3uCacheSanitizer
                    .forDisk(content)
                    .getBytes(StandardCharsets.UTF_8);
        }
        cache.commit(url, fetched, diskContent);
        verifiedCacheHashes.put(url, Arrays.hashCode(diskContent));
        boolean changed = cached == null || !Arrays.equals(cached.getBytes(), diskContent);
        return new LoadResult(playlist, changed);
    }

    /**
     * Reads and migrates old playlist entries before HttpResourceCache can
     * answer a conditional request with them. This closes the 304 path for
     * entries written by older builds that may still contain a provider token.
     */
    private HttpResourceCache.CachedResource readSanitizedCached(String url)
            throws IOException {
        HttpResourceCache.CachedResource cached = cache.readCached(url, MAX_PLAYLIST_BYTES);
        if (cached == null) return null;

        int hash = Arrays.hashCode(cached.getBytes());
        Integer verified = verifiedCacheHashes.get(url);
        if (verified != null && verified == hash) return cached;
        String content = new String(cached.getBytes(), StandardCharsets.UTF_8);
        String sanitized = M3uCacheSanitizer.forDisk(content);
        if (content.equals(sanitized)) {
            verifiedCacheHashes.put(url, hash);
            return cached;
        }

        byte[] sanitizedBytes = sanitized.getBytes(StandardCharsets.UTF_8);
        try {
            cache.rewriteCached(url, sanitizedBytes);
        } catch (IOException error) {
            // Never return the unsanitized legacy entry if migration fails.
            cache.remove(url);
            return null;
        }
        return new HttpResourceCache.CachedResource(
                sanitizedBytes,
                cached.getEtag(),
                cached.getLastModified(),
                cached.getCheckedAtMillis()
        );
    }

    private Playlist parseCachedOrRemove(
            String url,
            HttpResourceCache.CachedResource resource,
            URI playlistUri
    ) {
        try {
            return parseAndValidate(resource.getBytes(), playlistUri);
        } catch (IOException error) {
            cache.remove(url);
            return null;
        }
    }

    /** Compatibility entry point for callers that do not need change metadata. */
    public Playlist download(String url) throws IOException {
        return downloadIfChanged(url).getPlaylist();
    }

    static Playlist parseAndValidate(byte[] bytes, URI playlistUri) throws IOException {
        String content = new String(bytes, StandardCharsets.UTF_8);
        Playlist playlist = M3uParser.parsePlaylist(content, playlistUri);
        if (playlist.getChannels().isEmpty() && !isIntentionallyEmpty(content)) {
            throw new IOException("La lista no contiene canales reproducibles.");
        }
        return playlist;
    }

    /**
     * Lista publicada vacía a propósito: solo el encabezado {@code #EXTM3U}, sin ninguna
     * línea {@code #EXTINF}. Reemplaza la caché (así la TV deja de mostrar canales viejos);
     * cualquier otro contenido sin canales (HTML, texto truncado, {@code #EXTINF} sin URL)
     * sigue rechazándose en {@link #parseAndValidate}.
     */
    private static boolean isIntentionallyEmpty(String content) {
        int start = 0;
        while (start < content.length()) {
            char c = content.charAt(start);
            if (c != '\uFEFF' && !Character.isWhitespace(c)) break;
            start++;
        }
        if (!content.regionMatches(true, start, "#EXTM3U", 0, 7)) return false;
        for (String rawLine : content.split("\\r?\\n")) {
            if (rawLine.trim().regionMatches(true, 0, "#EXTINF", 0, 7)) return false;
        }
        return true;
    }

    private static URI parseUri(String url) throws IOException {
        try {
            URI playlistUri = URI.create(url);
            if (playlistUri.getScheme() == null) throw new IllegalArgumentException();
            return playlistUri;
        } catch (IllegalArgumentException ex) {
            throw new IOException("La URL de la lista no es válida.", ex);
        }
    }

    public static final class LoadResult {
        private final Playlist playlist;
        private final boolean changed;

        LoadResult(Playlist playlist, boolean changed) {
            this.playlist = playlist;
            this.changed = changed;
        }

        public Playlist getPlaylist() {
            return playlist;
        }

        public boolean isChanged() {
            return changed;
        }
    }
}
