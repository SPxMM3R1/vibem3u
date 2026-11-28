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
    private static final long LIVE2_REUSE_MS = 60 * 60 * 1000L;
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
    private static List<CatalogEntry> live2Entries;
    private static long live2LoadedAt;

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
        progress.onProgress(ResolutionProgress.of(
                ResolutionStage.CATALOG_REQUEST,
                "Índice live2 de Vavoo"
        ));
        List<CatalogEntry> entries = live2Index(deadline);
        List<CatalogEntry> matches = rankedMatches(channel, aliases, entries);
        progress.onProgress(ResolutionProgress.of(
                ResolutionStage.CATALOG_MATCHING,
                "live2 · coincidencias=" + matches.size() + " de " + entries.size()
        ));
        if (matches.isEmpty()) throw new IOException("El canal no aparece en el índice live2.");
        int maximum = definition.getIntConfig("maxResolveCandidates", 8, 1, 12);
        int attempted = 0;
        int delivered = 0;
        IOException firstError = null;
        for (CatalogEntry match : matches) {
            if (attempted++ >= maximum) break;
            deadline.check();
            progress.onProgress(ResolutionProgress.counted(
                    ResolutionStage.SOURCE_REQUEST,
                    attempted,
                    Math.min(matches.size(), maximum),
                    "live2 · resolución " + attempted + " · id=" + match.id
            ));
            try {
                URI candidate = resolveLive2(match.id, deadline);
                if (candidate == null) continue;
                delivered++;
                if (sink.onCandidate(candidate, match.id)) {
                    rememberWinningIdentity(channel, match.id);
                    return true;
                }
            } catch (IOException error) {
                if (firstError == null) firstError = error;
            }
        }
        if (delivered > 0) return false;
        throw new IOException("Vavoo no entregó una fuente reproducible.", firstError);
    }

    private List<CatalogEntry> live2Index(ResolutionDeadline deadline) throws IOException {
        // Un solo hilo baja el índice (~1,4 MB); los alias en paralelo esperan y lo reutilizan.
        synchronized (LIVE2_DOWNLOAD_LOCK) {
            return live2IndexLocked(deadline);
        }
    }

    private List<CatalogEntry> live2IndexLocked(ResolutionDeadline deadline) throws IOException {
        synchronized (LIVE2_LOCK) {
            if (live2Entries != null && System.currentTimeMillis() - live2LoadedAt < LIVE2_REUSE_MS) {
                return live2Entries;
            }
        }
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
                synchronized (LIVE2_LOCK) {
                    live2Entries = immutable;
                    live2LoadedAt = System.currentTimeMillis();
                }
                return immutable;
            } catch (IOException error) {
                failure = error;
            }
        }
        throw new IOException("No se pudo leer el índice live2 de Vavoo.", failure);
    }

    /**
     * Entradas play3 del índice, sin el sufijo « (n)» del nombre.
     *
     * <p>Se recorre el array objeto por objeto en vez de construir un
     * {@code JSONArray} completo. El índice real ronda 1,4 MB y 9.500
     * entradas; el árbol JSON completo se sumaba a la lista final y podía
     * provocar GC intenso en una TV de 2 GB. Aquí el árbol solo contiene un
     * objeto a la vez.</p>
     */
    static List<CatalogEntry> parseLive2(String text) throws IOException {
        if (text == null) throw new IOException("Índice live2 vacío.");
        String source = text.replace("\uFEFF", "").trim();
        int arrayStart = source.indexOf('[');
        if (arrayStart < 0 || !source.endsWith("]")) {
            throw new IOException("Índice live2 inválido.");
        }
        List<CatalogEntry> result = new ArrayList<>();
        int index = arrayStart + 1;
        int end = source.length() - 1;
        try {
            while (index < end) {
                while (index < end
                        && (Character.isWhitespace(source.charAt(index))
                        || source.charAt(index) == ',')) {
                    index++;
                }
                if (index >= end) break;
                if (source.charAt(index) != '{') {
                    throw new JSONException("objeto live2 esperado");
                }
                int objectStart = index;
                int depth = 0;
                boolean inString = false;
                boolean escaped = false;
                for (; index < end; index++) {
                    char current = source.charAt(index);
                    if (inString) {
                        if (escaped) escaped = false;
                        else if (current == '\\') escaped = true;
                        else if (current == '"') inString = false;
                    } else if (current == '"') {
                        inString = true;
                    } else if (current == '{') {
                        depth++;
                    } else if (current == '}') {
                        depth--;
                        if (depth == 0) {
                            index++;
                            break;
                        }
                    }
                }
                if (depth != 0) throw new JSONException("objeto live2 incompleto");
                JSONObject item = new JSONObject(source.substring(objectStart, index));
                java.util.regex.Matcher matcher = PLAY3_ID.matcher(item.optString("url", ""));
                if (!matcher.find()) continue;
                String name = COPY_SUFFIX.matcher(item.optString("name", ""))
                        .replaceFirst("")
                        .trim();
                String group = item.optString("group", "").trim();
                if (AppStrings.isBlank(name)) continue;
                result.add(new CatalogEntry(matcher.group(1), name, baseCountry(group), group));
            }
            return result;
        } catch (JSONException error) {
            throw new IOException("Índice live2 inválido.", error);
        }
    }

    /** Libera el índice estático cuando Android avisa de presión de memoria. */
    static void clearMemoryCaches() {
        synchronized (LIVE2_LOCK) {
            live2Entries = null;
            live2LoadedAt = 0L;
        }
    }

    private URI resolveLive2(String id, ResolutionDeadline deadline) throws IOException {
        if (!id.matches("\\d{1,20}")) throw new IOException("Id live2 inválido.");
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("User-Agent", "MediaHubMX/2");
        headers.put("Accept", "application/json");
        IOException failure = null;
        for (String base : V2_BASES) {
            deadline.check();
            try {
                String url = base + "/live/resolve?url="
                        + java.net.URLEncoder.encode(base + "/live/play/" + id, StandardCharsets.UTF_8.name());
                byte[] body = withDeadline(deadline, () -> httpClient.getPublicOnHosts(
                        url, headers, MAX_RESOLVE_BYTES, null, V2_HOSTS).getBody());
                JSONObject object = new JSONObject(new String(body, StandardCharsets.UTF_8).trim());
                String candidate = object.optString("url", "").trim();
                URI uri = AppStrings.isBlank(candidate) ? null : URI.create(candidate);
                if (uri != null && uri.getHost() != null
                        && ("https".equalsIgnoreCase(uri.getScheme())
                        || "http".equalsIgnoreCase(uri.getScheme()))) {
                    return uri;
                }
            } catch (IOException error) {
                failure = error;
            } catch (JSONException | IllegalArgumentException error) {
                failure = new IOException("Vavoo devolvió una fuente inválida.", error);
            }
        }
        throw new IOException("La vía live2 no resolvió el canal.", failure);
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
        return declaredNumber.replaceAll("[^0-9]", "");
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
                || declaredNumber.replaceAll("[^0-9]", "")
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

    private static String baseCountry(String group) {
        if (group == null) return "";
        String result = group.trim();
        for (String separator : new String[]{"➾", "⟾", "->", "→", "»", "›"}) {
            int position = result.indexOf(separator);
            if (position >= 0) result = result.substring(0, position).trim();
        }
        return result;
    }

    private static String normalizedName(String value, boolean relaxed) {
        if (value == null) return "";
        String result = Normalizer.normalize(value, Normalizer.Form.NFD)
                .replaceAll("\\p{M}+", "")
                .replaceAll("(?i)\\s*\\.[bcs]\\s*$", "")
                .toLowerCase(Locale.ROOT);
        if (relaxed) {
            result = result
                    .replaceAll("(?i)\\([^)]*(backup|local|event)[^)]*\\)", " ")
                    .replaceAll("(?i)\\b(fhd|uhd|hd|sd|hevc|h265|raw|4k|backup|local)\\b", " ");
        }
        return result.replaceAll("[^a-z0-9]+", "").trim();
    }

    private static String extractNumber(String value) {
        if (value == null) return "";
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("(?:^|\\D)(\\d+)(?:\\D|$)")
                .matcher(value);
        return matcher.find() ? matcher.group(1) : "";
    }

    private static String countryKey(String value) {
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
                    : number.replaceAll("[^0-9]", "");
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
