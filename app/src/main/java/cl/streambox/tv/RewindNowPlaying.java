package cl.streambox.tv;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collections;
import java.text.Normalizer;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Tema en vivo de RWND (`RewindTV.cl@SD`, #86): parser puro de su media playlist pública.
 *
 * <p>La EPG publicada de este canal solo trae bloques {@code Live} (la programación se arma con
 * pedidos, sin parrilla fija). La playlist que ya reproduce el canal trae por segmento el slug del
 * video ({@code .../hls/videos/<slug>/gc/seg_NNNNN.ts}), la duración ({@code #EXTINF}) y, de vez
 * en cuando, el instante exacto ({@code #EXT-X-PROGRAM-DATE-TIME}, al inicio de la ventana y en cada
 * {@code #EXT-X-DISCONTINUITY}). Los demás inicios se derivan acumulando las duraciones desde el
 * último PDT. Las cortinas ({@code cortinas/rewind-ident-*}) se ignoran: el tema anterior sigue
 * hasta que empieza el siguiente. Las APIs del sitio exigen sesión: no se usan.
 *
 * <p>Clase pura, sin Android, para probarla en JVM ({@code RewindNowPlayingTest}). Produce bloques
 * {@link EpgProgramme} sintéticos solo para {@link #CHANNEL_ID}; si la consulta falla o los bloques
 * vencen, el OSD y la Guía vuelven al {@code Live} de la EPG.
 */
final class RewindNowPlaying {
    private RewindNowPlaying() {}

    /**
     * Lo que se sabe de un video aparte de la playlist en vivo (0.7.03): la duración de cada
     * segmento según su playlist VOD pública ({@code .../videos/<slug>/gc/index.m3u8}, sin token) y
     * el nombre oficial «Artista – Tema» de la búsqueda pública de iTunes. Con la duración, el tema
     * empieza y termina a su hora real (no donde termina lo ya descargado).
     */
    static final class Video {
        /** Duración de cada segmento del VOD, en orden; null si no se pudo leer. */
        final long[] segmentDurationsMs;
        /** «Artista – Tema» oficial; vacío si no hubo coincidencia exacta; null si no se consultó. */
        final String title;

        Video(long[] segmentDurationsMs, String title) {
            this.segmentDurationsMs = segmentDurationsMs;
            this.title = title;
        }

        long totalMs() {
            if (segmentDurationsMs == null) return -1L;
            long total = 0L;
            for (long value : segmentDurationsMs) total += value;
            return total;
        }

        /** Desde el inicio del video hasta el segmento {@code index}; -1 si no se conoce. */
        long offsetMs(int index) {
            if (segmentDurationsMs == null || index < 0 || index > segmentDurationsMs.length) return -1L;
            long offset = 0L;
            for (int i = 0; i < index; i++) offset += segmentDurationsMs[i];
            return offset;
        }
    }

    /** Consulta de datos por video (la app la llena en segundo plano; null = solo la playlist). */
    interface VideoLookup {
        Video find(String slug);
    }

    /** Búsqueda pública de iTunes (tienda de Chile) para el nombre oficial del tema. */
    static final String ITUNES_SEARCH_URL = "https://itunes.apple.com/search?entity=song&limit=25&country=CL&term=";

    private static final Pattern SEGMENT_INDEX = Pattern.compile("seg_(\\d{1,7})\\.ts$");
    /** Palabras que unen artistas («Pete Yorn & Scarlett Johansson», «feat.», «y»…). */
    private static final java.util.Set<String> ARTIST_JOINERS = new java.util.HashSet<>(
            java.util.Arrays.asList("and", "y", "feat", "ft", "featuring", "x", "con", "with", "vs"));

    /** Identidad estable del canal (tvg-id publicado). */
    static final String CHANNEL_ID = "RewindTV.cl@SD";
    /** Media playlist pública, sin token, que ya reproduce el canal. */
    static final String PLAYLIST_URL = "https://www.rewindmusic.cl/senal/m3u/playlist.m3u8";
    /** Datos vencidos a partir de este tiempo desde la última consulta exitosa. */
    static final long STALE_MS = 20_000L;
    /** Cortesía entre intentos (también tras un fallo): una sola consulta en vuelo. */
    static final long RETRY_MS = 25_000L;
    /** Cada cuánto se revisa si RWND suena o la Guía está abierta y los datos vencieron. */
    static final long REFRESH_TICK_MS = 10_000L;

    private static final String PROGRAM_DATE_TIME_PREFIX = "#EXT-X-PROGRAM-DATE-TIME:";
    private static final String EXTINF_PREFIX = "#EXTINF:";
    private static final String TARGET_DURATION_PREFIX = "#EXT-X-TARGETDURATION:";
    private static final String DISCONTINUITY = "#EXT-X-DISCONTINUITY";

    private static final DateTimeFormatter[] DATE_TIME_FORMATS = {
            DateTimeFormatter.ISO_OFFSET_DATE_TIME,
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.ROOT),
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.ROOT),
    };

    private static final class Segment {
        final String uri;
        final long durationMs;
        final long programDateTimeMs;
        final boolean discontinuity;
        long startMs = -1L;

        Segment(String uri, long durationMs, long programDateTimeMs, boolean discontinuity) {
            this.uri = uri;
            this.durationMs = durationMs;
            this.programDateTimeMs = programDateTimeMs;
            this.discontinuity = discontinuity;
        }

        long effectiveDurationMs(long targetDurationMs) {
            return durationMs > 0L ? durationMs : targetDurationMs;
        }
    }

    private static final class BlockDraft {
        final String slug;
        final String title;
        final long startMs;
        long totalMs = -1L;
        long lastSegmentStartMs;
        long lastSegmentDurationMs;

        BlockDraft(String slug, String title, long startMs) {
            this.slug = slug;
            this.title = title;
            this.startMs = startMs;
        }
    }

    static boolean isRewind(String tvgId) {
        return CHANNEL_ID.equals(tvgId);
    }

    static boolean isRewind(Channel channel) {
        return channel != null && CHANNEL_ID.equals(channel.getTvgId());
    }

    /**
     * Convierte la media playlist en bloques para {@link #CHANNEL_ID}, en orden de inicio. Cada
     * bloque termina cuando empieza el siguiente (así una cortina entre temas queda dentro del
     * anterior); el último termina al final de su último segmento (o de la ventana si cortinas la
     * cierran). Lista vacía si la playlist no trae segmentos aprovechables.
     */
    static List<EpgProgramme> parse(String playlist) {
        return parse(playlist, null);
    }

    /**
     * Como {@link #parse(String)}, con datos por video: el nombre oficial reemplaza al del slug y,
     * con la duración del VOD, cada tema empieza y termina a su hora real (el inicio se calcula con
     * el número del primer segmento visto; el último tema llega hasta su final aunque la ventana
     * en vivo todavía no lo traiga entero).
     */
    static List<EpgProgramme> parse(String playlist, VideoLookup lookup) {
        if (playlist == null || playlist.isEmpty()) return Collections.emptyList();
        List<Segment> segments = new ArrayList<>();
        long targetDurationMs = -1L;
        long pendingDurationMs = -1L;
        long pendingProgramDateTimeMs = -1L;
        boolean pendingDiscontinuity = false;
        try (BufferedReader reader = new BufferedReader(new StringReader(playlist))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) continue;
                if (trimmed.startsWith(PROGRAM_DATE_TIME_PREFIX)) {
                    pendingProgramDateTimeMs = parseProgramDateTime(
                            trimmed.substring(PROGRAM_DATE_TIME_PREFIX.length()));
                } else if (trimmed.startsWith(EXTINF_PREFIX)) {
                    pendingDurationMs = parseExtinfMs(trimmed.substring(EXTINF_PREFIX.length()));
                } else if (trimmed.startsWith(TARGET_DURATION_PREFIX)) {
                    targetDurationMs = parseTargetDurationMs(
                            trimmed.substring(TARGET_DURATION_PREFIX.length()));
                } else if (trimmed.equals(DISCONTINUITY)) {
                    // Exacta: #EXT-X-DISCONTINUITY-SEQUENCE del encabezado no marca un corte.
                    pendingDiscontinuity = true;
                } else if (trimmed.startsWith("#")) {
                    // #EXTM3U, versiones, secuencia de medios: sin datos para el tema.
                } else {
                    segments.add(new Segment(trimmed, pendingDurationMs,
                            pendingProgramDateTimeMs, pendingDiscontinuity));
                    pendingDurationMs = -1L;
                    pendingProgramDateTimeMs = -1L;
                    pendingDiscontinuity = false;
                }
            }
        } catch (IOException impossible) {
            return Collections.emptyList();
        }
        if (segments.isEmpty()) return Collections.emptyList();

        // Inicios: el PDT cuando viene; el resto, acumulando duraciones desde el último conocido
        // (las cortinas también avanzan la cadena: pueden preceder al tema que sigue).
        long previousStartMs = -1L;
        long previousDurationMs = -1L;
        long windowEndMs = -1L;
        for (Segment segment : segments) {
            if (segment.programDateTimeMs >= 0L) {
                segment.startMs = segment.programDateTimeMs;
            } else if (previousStartMs >= 0L && previousDurationMs > 0L) {
                segment.startMs = previousStartMs + previousDurationMs;
            }
            long durationMs = segment.effectiveDurationMs(targetDurationMs);
            if (segment.startMs >= 0L) {
                previousStartMs = segment.startMs;
                previousDurationMs = durationMs;
                if (durationMs > 0L) windowEndMs = segment.startMs + durationMs;
            }
        }

        // Grupos por slug consecutivo. Una discontinuidad con el mismo slug no parte el tema
        // (reinicio del empaquetador); el cambio de video real cambia el slug.
        List<BlockDraft> drafts = new ArrayList<>();
        for (Segment segment : segments) {
            if (segment.startMs < 0L) continue;
            String slug = slugFromUri(segment.uri);
            if (slug == null) continue;
            BlockDraft current = drafts.isEmpty() ? null : drafts.get(drafts.size() - 1);
            if (current == null || !current.slug.equals(slug)) {
                Video video = lookup == null ? null : lookup.find(slug);
                String title = video != null && !AppStrings.isBlank(video.title)
                        ? video.title : titleFromSlug(slug);
                long startMs = segment.startMs;
                long offsetMs = video == null ? -1L : video.offsetMs(segmentIndex(segment.uri));
                if (offsetMs > 0L) startMs = segment.startMs - offsetMs;
                current = new BlockDraft(slug, title, startMs);
                current.totalMs = video == null ? -1L : video.totalMs();
                drafts.add(current);
            }
            current.lastSegmentStartMs = segment.startMs;
            current.lastSegmentDurationMs = segment.effectiveDurationMs(targetDurationMs);
        }
        if (drafts.isEmpty()) return Collections.emptyList();

        List<EpgProgramme> programmes = new ArrayList<>(drafts.size());
        for (int index = 0; index < drafts.size(); index++) {
            BlockDraft draft = drafts.get(index);
            long stopMs;
            if (index + 1 < drafts.size()) {
                stopMs = drafts.get(index + 1).startMs;
            } else if (windowEndMs > draft.lastSegmentStartMs) {
                stopMs = windowEndMs;
            } else {
                stopMs = draft.lastSegmentStartMs + Math.max(0L, draft.lastSegmentDurationMs);
            }
            // Con la duración real, el último tema termina en su final (no en lo ya descargado).
            if (index + 1 == drafts.size() && draft.totalMs > 0L) {
                stopMs = Math.max(stopMs, draft.startMs + draft.totalMs);
            }
            if (stopMs <= draft.startMs || AppStrings.isBlank(draft.title)) continue;
            programmes.add(new EpgProgramme(CHANNEL_ID, draft.title, draft.startMs, stopMs));
        }
        programmes.sort(Comparator.comparingLong(EpgProgramme::getStartMillis));
        return Collections.unmodifiableList(programmes);
    }

    /** Slug del video en la URI del segmento; null en cortinas y en rutas que no son de un tema. */
    static String slugFromUri(String uri) {
        if (uri == null) return null;
        String value = uri.trim();
        int query = value.indexOf('?');
        if (query >= 0) value = value.substring(0, query);
        int fragment = value.indexOf('#');
        if (fragment >= 0) value = value.substring(0, fragment);
        if (value.isEmpty()) return null;
        String lower = value.toLowerCase(Locale.ROOT);
        if (lower.contains("/cortinas/") || lower.startsWith("cortinas/")
                || lower.contains("rewind-ident")) {
            return null;
        }
        String rest = null;
        int videos = lower.indexOf("/videos/");
        if (videos >= 0) {
            rest = value.substring(videos + "/videos/".length());
        } else if (lower.startsWith("videos/")) {
            rest = value.substring("videos/".length());
        }
        if (rest == null) return null;
        int slash = rest.indexOf('/');
        String slug = slash >= 0 ? rest.substring(0, slash) : rest;
        return slug.isEmpty() ? null : slug;
    }

    /**
     * Cuánto va atrasado lo que se ve respecto de los horarios de la playlist: lo que la
     * ventana todavía no alcanza ({@code ahora − fin de la ventana}) más lo que el reproductor se
     * queda atrás del borde en vivo (tres segmentos, como ExoPlayer por defecto). Con ese corrimiento
     * el tema cambia en el OSD y la Guía cuando cambia en pantalla, y una cortina entre temas no
     * deja el OSD en «Live». 0 si la playlist no trae horarios.
     */
    static long viewerDelayMs(String playlist, long nowMs) {
        if (playlist == null) return 0L;
        long targetMs = 6_000L;
        long cursor = -1L;
        long pending = -1L;
        long edge = -1L;
        for (String line : playlist.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith(TARGET_DURATION_PREFIX)) {
                long parsed = parseTargetDurationMs(trimmed.substring(TARGET_DURATION_PREFIX.length()));
                if (parsed > 0L) targetMs = parsed;
            } else if (trimmed.startsWith(PROGRAM_DATE_TIME_PREFIX)) {
                long pdt = parseProgramDateTime(trimmed.substring(PROGRAM_DATE_TIME_PREFIX.length()));
                if (pdt >= 0L) cursor = pdt;
            } else if (trimmed.startsWith(EXTINF_PREFIX)) {
                pending = parseExtinfMs(trimmed.substring(EXTINF_PREFIX.length()));
            } else if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                if (cursor >= 0L) {
                    cursor += pending > 0L ? pending : targetMs;
                    edge = cursor;
                }
                pending = -1L;
            }
        }
        if (edge < 0L) return 0L;
        long behindEdge = Math.max(0L, nowMs - edge);
        // Tope razonable: un reloj de la TV muy corrido no debe mover los temas horas.
        return Math.min(behindEdge + 3L * targetMs, 5L * 60_000L);
    }

    /** Los mismos bloques corridos {@code delayMs} (lo que tarda en verse lo de la playlist). */
    static List<EpgProgramme> shifted(List<EpgProgramme> programmes, long delayMs) {
        if (programmes == null || programmes.isEmpty() || delayMs == 0L) {
            return programmes == null ? Collections.emptyList() : programmes;
        }
        List<EpgProgramme> result = new ArrayList<>(programmes.size());
        for (EpgProgramme programme : programmes) {
            result.add(new EpgProgramme(programme.getChannelId(), programme.getTitle(),
                    programme.getStartMillis() + delayMs, programme.getStopMillis() + delayMs,
                    programme.getDescription()));
        }
        return Collections.unmodifiableList(result);
    }

    /** Número del segmento ({@code seg_00017.ts} → 17); -1 si la URI no lo trae. */
    static int segmentIndex(String uri) {
        if (uri == null) return -1;
        String value = uri;
        int query = value.indexOf('?');
        if (query >= 0) value = value.substring(0, query);
        Matcher matcher = SEGMENT_INDEX.matcher(value);
        if (!matcher.find()) return -1;
        try {
            return Integer.parseInt(matcher.group(1));
        } catch (NumberFormatException invalid) {
            return -1;
        }
    }

    /**
     * Playlist VOD de cada tema de la ventana, en orden de aparición: la carpeta del primer
     * segmento visto + {@code index.m3u8} (la misma que sirve esos segmentos, sin token).
     */
    static Map<String, String> vodPlaylistUrls(String playlist) {
        Map<String, String> result = new LinkedHashMap<>();
        if (playlist == null) return result;
        for (String line : playlist.split("\n")) {
            String uri = line.trim();
            if (uri.isEmpty() || uri.startsWith("#")) continue;
            String slug = slugFromUri(uri);
            if (slug == null || result.containsKey(slug)) continue;
            int query = uri.indexOf('?');
            String path = query >= 0 ? uri.substring(0, query) : uri;
            int slash = path.lastIndexOf('/');
            if (slash <= 0 || !path.startsWith("https://")) continue;
            result.put(slug, path.substring(0, slash + 1) + "index.m3u8");
        }
        return result;
    }

    /** Duración de cada segmento de una playlist VOD completa; null si no lo es. */
    static long[] parseVodSegmentDurations(String vod) {
        if (vod == null || !vod.contains("#EXT-X-ENDLIST")) return null;
        List<Long> durations = new ArrayList<>();
        long pending = -1L;
        for (String line : vod.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith(EXTINF_PREFIX)) {
                pending = parseExtinfMs(trimmed.substring(EXTINF_PREFIX.length()));
            } else if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                if (pending <= 0L) return null;
                durations.add(pending);
                pending = -1L;
            }
        }
        if (durations.isEmpty()) return null;
        long[] result = new long[durations.size()];
        for (int i = 0; i < result.length; i++) result[i] = durations.get(i);
        return result;
    }

    /** Palabras del slug para buscar en iTunes («bandalos+chinos+sin+senal»). */
    static String itunesTerm(String slug) {
        return String.join("+", words(slug));
    }

    /**
     * «Artista – Tema» del resultado de iTunes que calza exacto con el slug: el tema debe ser el
     * final del slug, palabra por palabra, y el artista el resto (en cualquier orden, sin «&», «y»,
     * «feat»…). Sin coincidencia exacta, vacío: se queda el nombre del slug, nunca uno parecido.
     */
    static String titleFromItunesJson(String slug, String json) {
        if (slug == null || json == null) return "";
        List<String> slugWords = words(slug);
        if (slugWords.size() < 2) return "";
        JSONArray results;
        try {
            results = new JSONObject(json).optJSONArray("results");
        } catch (JSONException invalid) {
            return "";
        }
        if (results == null) return "";
        String fallback = "";
        for (int index = 0; index < results.length(); index++) {
            JSONObject result = results.optJSONObject(index);
            if (result == null) continue;
            String artist = result.optString("artistName", "").trim();
            String track = result.optString("trackName", "").trim();
            if (artist.isEmpty() || track.isEmpty()) continue;
            List<String> trackWords = words(track);
            int artistCount = slugWords.size() - trackWords.size();
            if (trackWords.isEmpty() || artistCount <= 0
                    || !slugWords.subList(artistCount, slugWords.size()).equals(trackWords)) {
                continue;
            }
            List<String> slugArtist = withoutJoiners(slugWords.subList(0, artistCount));
            List<String> artistWords = withoutJoiners(words(artist));
            if (!sameWords(slugArtist, artistWords)) continue;
            String title = artist + " – " + track;
            // Mismo orden de artistas que el slug: ese es el nombre del video.
            if (slugArtist.equals(artistWords)) return title;
            if (fallback.isEmpty()) fallback = title;
        }
        return fallback;
    }

    /** Palabras en minúsculas y sin tildes; cualquier otro signo separa. */
    static List<String> words(String value) {
        List<String> result = new ArrayList<>();
        if (value == null) return result;
        String ascii = Normalizer.normalize(value, Normalizer.Form.NFKD)
                .replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
        for (String word : ascii.split("[^a-z0-9]+")) {
            if (!word.isEmpty()) result.add(word);
        }
        return result;
    }

    private static List<String> withoutJoiners(List<String> words) {
        List<String> result = new ArrayList<>();
        for (String word : words) if (!ARTIST_JOINERS.contains(word)) result.add(word);
        return result;
    }

    private static boolean sameWords(List<String> first, List<String> second) {
        if (first.size() != second.size() || first.isEmpty()) return false;
        List<String> a = new ArrayList<>(first);
        List<String> b = new ArrayList<>(second);
        Collections.sort(a);
        Collections.sort(b);
        return a.equals(b);
    }

    /** Título compuesto y capitalizado desde el slug, sin separar artista de tema. */
    static String titleFromSlug(String slug) {
        if (slug == null) return "";
        StringBuilder title = new StringBuilder();
        int wordStart = -1;
        for (int index = 0; index <= slug.length(); index++) {
            boolean separator = index == slug.length()
                    || slug.charAt(index) == '-'
                    || slug.charAt(index) == '_';
            if (!separator) {
                if (wordStart < 0) wordStart = index;
                continue;
            }
            if (wordStart < 0) continue;
            if (title.length() > 0) title.append(' ');
            title.append(Character.toUpperCase(slug.charAt(wordStart)));
            for (int offset = wordStart + 1; offset < index; offset++) {
                title.append(Character.toLowerCase(slug.charAt(offset)));
            }
            wordStart = -1;
        }
        return title.toString();
    }

    /** Bloque vigente en {@code nowMillis}, o null (la EPG vuelve a mandar: {@code Live}). */
    static EpgProgramme findCurrent(List<EpgProgramme> programmes, long nowMillis) {
        if (programmes == null) return null;
        for (EpgProgramme programme : programmes) {
            if (programme.getStartMillis() > nowMillis) break;
            if (programme.getStartMillis() <= nowMillis && nowMillis < programme.getStopMillis()) {
                return programme;
            }
        }
        return null;
    }

    /** Primer bloque que empieza en o después de {@code millis} (el «DESPUÉS» del OSD). */
    static EpgProgramme findNextAfter(List<EpgProgramme> programmes, long millis) {
        if (programmes == null) return null;
        for (EpgProgramme programme : programmes) {
            if (programme.getStartMillis() >= millis) return programme;
        }
        return null;
    }

    /** Título del único bloque de continuidad que publica la EPG de RWND. */
    static final String LIVE_TITLE = "Live";

    /** Bloque de continuidad de la EPG ({@code Live}), no un tema observado en la playlist. */
    static boolean isLiveBlock(EpgProgramme programme) {
        if (programme == null) return false;
        String title = programme.getTitle();
        return title != null && LIVE_TITLE.equalsIgnoreCase(title.trim());
    }

    /** Tema observado vigente en {@code nowMillis}, o null si ahora manda el {@code Live} de la EPG. */
    static EpgProgramme findCurrentTheme(List<EpgProgramme> programmes, long nowMillis) {
        EpgProgramme current = findCurrent(programmes, nowMillis);
        return current != null && !isLiveBlock(current) ? current : null;
    }

    /**
     * Bloques que la fila de RWND muestra en la Guía: si hay un tema observado vigente, la tira
     * empieza en ese tema (se descartan el {@code Live} y los temas anteriores) y conserva los
     * temas observados posteriores y el {@code Live} residual, con sus horas reales. El {@code Live}
     * previo ya pasó y no aporta a la fila; sin tema vigente se devuelve la lista intacta.
     */
    static List<EpgProgramme> guideRow(List<EpgProgramme> programmes, long nowMillis) {
        if (programmes == null || programmes.isEmpty()) return Collections.emptyList();
        int start = -1;
        for (int index = 0; index < programmes.size(); index++) {
            EpgProgramme programme = programmes.get(index);
            if (isLiveBlock(programme)) continue;
            if (programme.getStartMillis() <= nowMillis && nowMillis < programme.getStopMillis()) {
                start = index;
                break;
            }
        }
        if (start <= 0) return programmes;
        return Collections.unmodifiableList(new ArrayList<>(programmes.subList(start, programmes.size())));
    }

    /** Vigente y siguientes con {@code stop > nowMillis}, en orden, hasta {@code limit}. */
    static List<EpgProgramme> upcoming(List<EpgProgramme> programmes, long nowMillis, int limit) {
        if (programmes == null || limit <= 0) return Collections.emptyList();
        List<EpgProgramme> result = new ArrayList<>(Math.min(limit, programmes.size()));
        for (EpgProgramme programme : programmes) {
            if (programme.getStopMillis() <= nowMillis) continue;
            result.add(programme);
            if (result.size() >= limit) break;
        }
        return Collections.unmodifiableList(result);
    }

    /**
     * Fusiona los bloques observados sobre la EPG de la ventana {@code [fromMillis, toMillis)}:
     * lo que un sintético solapa reemplaza a la EPG (recorta el bloque {@code Live} a los lados que
     * quedan); el resto sigue viniendo de la EPG. Los bloques EPG intactos se devuelven tal cual
     * (la Guía cachea por identidad); los recortados son copias con el mismo título y canal.
     */
    static List<EpgProgramme> mergeWindow(List<EpgProgramme> epgProgrammes,
            List<EpgProgramme> synthetic, long fromMillis, long toMillis) {
        if (synthetic == null || synthetic.isEmpty() || toMillis <= fromMillis) {
            return epgProgrammes == null ? Collections.emptyList() : epgProgrammes;
        }
        List<EpgProgramme> relevant = new ArrayList<>();
        for (EpgProgramme programme : synthetic) {
            if (programme != null && programme.getStopMillis() > fromMillis
                    && programme.getStartMillis() < toMillis) {
                relevant.add(programme);
            }
        }
        if (relevant.isEmpty()) {
            return epgProgrammes == null ? Collections.emptyList() : epgProgrammes;
        }
        relevant.sort(Comparator.comparingLong(EpgProgramme::getStartMillis));
        List<EpgProgramme> merged = new ArrayList<>();
        if (epgProgrammes != null) {
            for (EpgProgramme programme : epgProgrammes) {
                if (programme == null) continue;
                long cursor = programme.getStartMillis();
                for (EpgProgramme observed : relevant) {
                    if (observed.getStopMillis() <= cursor) continue;
                    if (observed.getStartMillis() >= programme.getStopMillis()) break;
                    if (observed.getStartMillis() > cursor) {
                        merged.add(piece(programme, cursor,
                                Math.min(observed.getStartMillis(), programme.getStopMillis())));
                    }
                    cursor = Math.max(cursor, observed.getStopMillis());
                    if (cursor >= programme.getStopMillis()) break;
                }
                if (cursor < programme.getStopMillis()) {
                    merged.add(piece(programme, cursor, programme.getStopMillis()));
                }
            }
        }
        merged.addAll(relevant);
        merged.sort(Comparator.comparingLong(EpgProgramme::getStartMillis)
                .thenComparingLong(EpgProgramme::getStopMillis));
        return Collections.unmodifiableList(merged);
    }

    private static EpgProgramme piece(EpgProgramme programme, long startMs, long stopMs) {
        if (startMs == programme.getStartMillis() && stopMs == programme.getStopMillis()) {
            return programme;
        }
        return new EpgProgramme(programme.getChannelId(), programme.getTitle(), startMs, stopMs,
                programme.getDescription());
    }

    private static long parseExtinfMs(String value) {
        if (value == null) return -1L;
        int comma = value.indexOf(',');
        String seconds = (comma >= 0 ? value.substring(0, comma) : value).trim();
        if (seconds.isEmpty()) return -1L;
        try {
            double parsed = Double.parseDouble(seconds);
            if (!Double.isFinite(parsed) || parsed <= 0.0d || parsed > 3_600.0d) return -1L;
            return Math.round(parsed * 1_000.0d);
        } catch (NumberFormatException invalid) {
            return -1L;
        }
    }

    private static long parseTargetDurationMs(String value) {
        if (value == null) return -1L;
        try {
            long seconds = Long.parseLong(value.trim());
            return seconds > 0L && seconds <= 3_600L ? seconds * 1_000L : -1L;
        } catch (NumberFormatException invalid) {
            return -1L;
        }
    }

    private static long parseProgramDateTime(String value) {
        if (value == null) return -1L;
        String trimmed = value.trim();
        if (trimmed.isEmpty()) return -1L;
        for (DateTimeFormatter formatter : DATE_TIME_FORMATS) {
            try {
                return OffsetDateTime.parse(trimmed, formatter).toInstant().toEpochMilli();
            } catch (DateTimeParseException ignored) {
                // Se prueban los formatos conocidos de PDT (con/sin milisegundos, con Z o con offset).
            }
        }
        // Offset sin dos puntos (-0300): se normaliza a -03:00 y se reintenta una vez.
        int sign = Math.max(trimmed.lastIndexOf('+'), trimmed.lastIndexOf('-'));
        if (sign > 0 && trimmed.length() - sign == 5) {
            String normalized = trimmed.substring(0, sign + 3) + ":"
                    + trimmed.substring(sign + 3);
            try {
                return OffsetDateTime.parse(normalized, DateTimeFormatter.ISO_OFFSET_DATE_TIME)
                        .toInstant().toEpochMilli();
            } catch (DateTimeParseException ignored) {
                return -1L;
            }
        }
        return -1L;
    }
}
