package cl.streambox.tv.voice;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Emparejador puro de canales por nombre, número y categoría.
 *
 * <p>Recibe la lista de canales visibles que arma el llamador (nombre visible, {@code group} y
 * número) y no toca Android, red, catálogo ni EPG. <b>Los canales de adultos y cualquier otro
 * canal oculto deben quedar fuera de esa lista antes de construir el índice</b>: esta clase no
 * decide visibilidad y un canal que no se pasa no puede aparecer.
 *
 * <h2>Orden de coincidencias</h2>
 * <p>Las coincidencias se devuelven de mayor a menor puntaje y, a igual puntaje, en el orden de
 * la lista original (el índice del {@link Match} es la posición exacta en esa lista). Los
 * niveles son, de mejor a peor:
 * <ol>
 *   <li><b>Nombre exacto</b> (1000): se comparan sin espacios, guiones ni puntuación ni
 *       mayúsculas ni tildes, así que «ESPN 2» = «ESPN2» y «TVN 3» = «TVN3». Los artículos
 *       iniciales se conservan («La Red»): «la red» da 1000 a «La Red» y, si existiera, un
 *       «Red» a secas queda por debajo.</li>
 *   <li><b>Nombre exacto ignorando sufijo de calidad</b> (990): «TVN HD» = «TVN»,
 *       «ESPN 2 HD» = «ESPN 2».</li>
 *   <li><b>Número exacto</b> (980): solo si el número del candidato es exactamente el pedido;
 *       «canal 1» nunca empareja por número con el 10.</li>
 *   <li><b>Alias</b> (970 como máximo): «NatGeo» → «National Geographic» y
 *       «NatGeo Wild» → «National Geographic Wild».</li>
 *   <li><b>Prefijo de nombre</b> (850–880): «ESPN» → «ESPN», «ESPN 2», «ESPN Chile»,
 *       «ESPN Premium»… Gana el nombre exacto y, entre prefijos, el más cercano en largo y
 *       tokens (así «ESPN 2» queda antes que «ESPN Premium Chile»).</li>
 *   <li><b>Prefijo por palabras</b> (800–830): «espn chi» → «ESPN Chile»; «nat geo» →
 *       «National Geographic».</li>
 *   <li><b>Siglas por segmentos</b> (760–785): «natgeo» → «National Geographic» si no hubiera
 *       alias.</li>
 *   <li><b>Contiene palabras contiguas</b> (700–730): «sports» → «Sky Sports F1»,
 *       «geographic» → «National Geographic». Las palabras numéricas deben ser exactas
 *       («canal 1» no contiene a «Canal 13» ni a «Canal 10»).</li>
 * </ol>
 *
 * <h2>Números con «canal»</h2>
 * <ul>
 *   <li>{@code search("canal 1")} / {@code search("canal 104")} / {@code search("canal ciento
 *       cuatro")} / {@code search("canal uno cero cuatro")}: incluye al canal con ese número y
 *       a cualquier canal llamado exactamente «Canal N» (o «Canal 104»). Un nombre exacto gana
 *       al número: si existe el canal «Canal 13» y además hay un canal número 13, {@code
 *       search("canal 13")} devuelve primero a «Canal 13»; {@link #matchNumber(int)} devuelve
 *       solo al número 13.</li>
 *   <li>Para forzar el número: {@link #matchNumber(int)}. Para zapear por número desde un
 *       {@link VoiceIntent}, {@link #resolve(VoiceIntent)} usa {@code search(query)}; si se
 *       prefiere el número estricto, el llamador puede usar {@code matchNumber} cuando
 *       {@code channelNumber >= 0}.</li>
 *   <li>Sin «canal» («5», «trece»), el número manda: solo se emparejan canales con ese número
 *       (el nombre parecido queda como candidato de menor puntaje si coincide por palabra).</li>
 *   <li>Un nombre con número («ESPN 2», «TVN 3») no se confunde con un canal por número: solo
 *       se extrae número si la consulta es un número o empieza con «canal»/«número».</li>
 * </ul>
 *
 * <h2>Categorías</h2>
 * <p>{@link #matchCategory(String)} compara contra el {@code group} del canal, no contra su
 * nombre. Acepta un slug o alias de {@link VoiceCategories} («música», «deportes»,
 * «películas»/«cine», «noticias») o el nombre de un grupo nuevo («promociones»); «noticias»
 * incluye «Noticias nacionales» y «Noticias internacionales», pero «nacionales» no incluye
 * noticias. Los canales de un mismo grupo se devuelven en el orden original. Si el grupo no es
 * conocido, se compara por palabras (prefijo) contra el nombre del grupo.
 *
 * <h2>Uso con el parser</h2>
 * <pre>
 * VoiceIntent intent = VoiceCommandParser.parse(texto);
 * List&lt;Match&gt; matches = index.resolve(intent);   // ZAP_CHANNEL y FILTER_CATEGORY
 * </pre>
 * {@link #resolve(VoiceIntent)} implementa la política: en {@code ZAP_CHANNEL} con categoría,
 * primero {@link #matchCategory(String)} y, si no hay, {@link #search(String)}; si no hay
 * categoría, {@code search(query)} (canal, número o nombre) y, en su defecto,
 * {@code matchNumber(channelNumber)}. En {@code FILTER_CATEGORY} usa {@code category} o
 * {@code query} con {@code matchCategory}. El resto de acciones devuelve lista vacía (la EPG se
 * resuelve aparte).
 *
 * <p>Es inmutable y segura para usar desde varios hilos. La lista de candidatos se copia; los
 * objetos {@link Candidate} no se modifican.
 */
public final class VoiceChannelIndex {
    private static final int SCORE_EXACT = 1000;
    private static final int SCORE_QUALITY = 990;
    private static final int SCORE_NUMBER = 980;
    private static final int SCORE_ALIAS = 970;
    private static final int SCORE_PREFIX = 850;
    private static final int SCORE_WORD_PREFIX = 800;
    private static final int SCORE_SEGMENT = 760;
    private static final int SCORE_SUBSEQUENCE = 700;

    private static final Set<String> START_NOISE = Set.of(
            "el", "la", "los", "las", "un", "una", "unos", "unas", "lo", "al", "a", "en", "por",
            "de", "del");
    private static final Set<String> SEARCH_NUMBER_NOISE = Set.of(
            "el", "la", "los", "las", "lo", "al", "a", "en", "por", "de", "del", "numero", "n");
    private static final Set<String> CATEGORY_NOISE = Set.of(
            "el", "la", "los", "las", "un", "una", "unos", "unas", "lo", "canal", "canales",
            "de", "del", "al", "a", "en", "por", "para", "filtro", "filtros", "categoria",
            "categorias", "solo", "tipo");

    private static final Map<String, String> NAME_ALIASES = Map.of(
            "natgeo", "national geographic",
            "nationalgeo", "national geographic",
            "natgeographic", "national geographic",
            "natgeowild", "national geographic wild",
            "natgeographicwild", "national geographic wild");

    private final List<Entry> entries;

    /** Canal visible que ve el llamador. */
    public static final class Candidate {
        private final String name;
        private final String group;
        private final int number;

        public Candidate(String name, String group, int number) {
            this.name = name == null ? "" : name;
            this.group = group == null ? "" : group;
            this.number = number;
        }

        public String name() {
            return name;
        }

        public String group() {
            return group;
        }

        public int number() {
            return number;
        }

        @Override
        public String toString() {
            return "Candidate{name=" + name + ", group=" + group + ", number=" + number + "}";
        }
    }

    /** Coincidencia: posición en la lista original, canal y puntaje. */
    public static final class Match {
        private final int index;
        private final Candidate candidate;
        private final int score;

        private Match(int index, Candidate candidate, int score) {
            this.index = index;
            this.candidate = candidate;
            this.score = score;
        }

        /** Posición (base 0) del candidato en la lista entregada al índice. */
        public int index() {
            return index;
        }

        public Candidate candidate() {
            return candidate;
        }

        /** Puntaje relativo; mayor es mejor. Ver los niveles en la documentación de la clase. */
        public int score() {
            return score;
        }

        @Override
        public String toString() {
            return "Match{index=" + index + ", score=" + score + ", name=" + candidate.name()
                    + ", number=" + candidate.number() + "}";
        }
    }

    /**
     * Construye el índice. La posición de cada candidato en {@code candidates} es el
     * {@link Match#index()} que se devuelve; los {@code null} se tratan como candidatos vacíos
     * para no correr los índices. {@code null} equivale a lista vacía.
     */
    public VoiceChannelIndex(List<Candidate> candidates) {
        List<Entry> built = new ArrayList<>();
        if (candidates != null) {
            for (Candidate candidate : candidates) {
                Candidate safe = candidate == null ? new Candidate("", "", -1) : candidate;
                built.add(new Entry(safe, NameProfile.of(safe.name()), NameProfile.of(safe.group()),
                        VoiceCategories.forGroup(safe.group())));
            }
        }
        entries = Collections.unmodifiableList(built);
    }

    /** Cantidad de candidatos (incluye los que tengan nombre vacío). */
    public int size() {
        return entries.size();
    }

    /**
     * Empareja una consulta libre: nombre de canal, nombre con número («canal 13»), número
     * («104») o alias («NatGeo»). Devuelve todos los candidatos que superan algún nivel,
     * ordenados por puntaje y luego por índice de la lista original. Nunca lanza; una consulta
     * vacía o solo con puntuación devuelve lista vacía.
     */
    public List<Match> search(String query) {
        if (entries.isEmpty()) return Collections.emptyList();
        String normalized = VoiceText.normalize(query);
        if (normalized.isEmpty()) return Collections.emptyList();

        List<String> rawTokens = new ArrayList<>(Arrays.asList(normalized.split(" ")));
        List<String> strippedTokens = stripLeading(rawTokens, START_NOISE);
        String stripped = VoiceText.join(strippedTokens);
        NumberInfo numberInfo = extractNumber(stripped.isEmpty() ? normalized : stripped);
        List<NameVariant> variants = buildNameVariants(normalized, stripped, numberInfo);

        int[] best = new int[entries.size()];
        Arrays.fill(best, -1);
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            int score = -1;
            for (NameVariant variant : variants) {
                int candidateScore = nameScore(variant.profile, entry.profile);
                if (candidateScore < 0) continue;
                if (variant.cap > 0) candidateScore = Math.min(candidateScore, variant.cap);
                if (candidateScore > score) score = candidateScore;
            }
            if (numberInfo.number >= 0 && entry.candidate.number() == numberInfo.number) {
                score = Math.max(score, SCORE_NUMBER);
            }
            best[i] = score;
        }
        return collect(best);
    }

    /**
     * Canales cuyo número es exactamente {@code number}, en el orden original. Los números
     * negativos o inexistentes devuelven lista vacía. No mira nombres ni categorías.
     */
    public List<Match> matchNumber(int number) {
        if (number < 0 || entries.isEmpty()) return Collections.emptyList();
        List<Match> result = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            Candidate candidate = entries.get(i).candidate;
            if (candidate.number() == number) {
                result.add(new Match(i, candidate, SCORE_NUMBER));
            }
        }
        return Collections.unmodifiableList(result);
    }

    /**
     * Canales del grupo pedido: slug/alias de {@link VoiceCategories}, una frase («canal de
     * deportes», «canales de noticias») o el nombre de un grupo nuevo. Devuelve los del mismo
     * grupo y sus subgrupos conocidos (p. ej. «noticias» → «Noticias nacionales» e
     * «Noticias internacionales»), ordenados por cercanía y luego por índice. No mira nombres
     * de canales.
     */
    public List<Match> matchCategory(String categoryOrPhrase) {
        if (entries.isEmpty() || categoryOrPhrase == null) return Collections.emptyList();
        String normalizedRequest = VoiceText.normalize(categoryOrPhrase);
        if (normalizedRequest.isEmpty()) return Collections.emptyList();
        String canonicalRequest = VoiceCategories.lookup(categoryOrPhrase);
        List<String> requestTokens = stripLeading(
                new ArrayList<>(Arrays.asList(normalizedRequest.split(" "))), CATEGORY_NOISE);
        String requestText = VoiceText.join(requestTokens);
        if (requestText.isEmpty()) return Collections.emptyList();
        NameProfile requestProfile = NameProfile.of(requestText);

        int[] best = new int[entries.size()];
        Arrays.fill(best, -1);
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            if (entry.groupProfile.fullCompact.isEmpty()) continue;
            int score = -1;
            if (canonicalRequest != null && entry.groupCanonical != null
                    && VoiceCategories.matchesCanonical(canonicalRequest, entry.groupCanonical)) {
                score = entry.groupCanonical.equals(canonicalRequest) ? 1000 : 900;
            }
            if (score < 0 || score < SCORE_WORD_PREFIX) {
                int fallback = groupNameScore(requestProfile, entry.groupProfile);
                if (fallback > score) score = fallback;
            }
            best[i] = score;
        }
        return collect(best);
    }

    /**
     * Resuelve un {@link VoiceIntent} de zapeo o filtro contra este índice:
     * <ul>
     *   <li>{@code ZAP_CHANNEL} con {@code category != null}: {@link #matchCategory(String)}
     *       y, si no hay, {@link #search(String)} con {@code query} (por si existe un canal con
     *       ese nombre);</li>
     *   <li>{@code ZAP_CHANNEL} sin categoría: {@link #search(String)} con {@code query};
     *       si no hay consulta, {@link #matchNumber(int)} con {@code channelNumber};</li>
     *   <li>{@code FILTER_CATEGORY}: {@link #matchCategory(String)} con {@code category}, o
     *       {@code query} si {@code category} es {@code null}.</li>
     * </ul>
     * Cualquier otra acción devuelve lista vacía. Para zapear un número sin preferir un canal
     * homónimo («Canal 13»), el llamador puede usar {@link #matchNumber(int)} directamente.
     */
    public List<Match> resolve(VoiceIntent intent) {
        if (intent == null) return Collections.emptyList();
        if (intent.action() == VoiceIntent.Action.ZAP_CHANNEL) {
            if (intent.category() != null) {
                List<Match> byCategory = matchCategory(intent.category());
                if (!byCategory.isEmpty()) return byCategory;
                return intent.query() == null
                        ? Collections.emptyList() : search(intent.query());
            }
            if (intent.query() != null) return search(intent.query());
            if (intent.channelNumber() >= 0) return matchNumber(intent.channelNumber());
            return Collections.emptyList();
        }
        if (intent.action() == VoiceIntent.Action.FILTER_CATEGORY) {
            String category = intent.category() != null ? intent.category() : intent.query();
            return category == null ? Collections.emptyList() : matchCategory(category);
        }
        return Collections.emptyList();
    }

    // ---------------------------------------------------------------------------------------
    // Nombres
    // ---------------------------------------------------------------------------------------

    private static List<NameVariant> buildNameVariants(String normalized, String stripped,
                                                       NumberInfo numberInfo) {
        Map<String, Integer> caps = new LinkedHashMap<>();
        addVariant(caps, normalized, 0);
        if (!stripped.isEmpty() && !stripped.equals(normalized)) {
            addVariant(caps, stripped, SCORE_QUALITY);
        }
        String numberSource = stripped.isEmpty() ? normalized : stripped;
        if (numberInfo.number >= 0) {
            if (numberInfo.canalPrefix) {
                addVariant(caps, "canal " + numberInfo.number, 0);
            } else {
                String digits = String.valueOf(numberInfo.number);
                if (!digits.equals(normalized) && !digits.equals(stripped)) {
                    addVariant(caps, digits, 0);
                }
            }
        }
        addAliasVariant(caps, normalized);
        if (!stripped.isEmpty()) addAliasVariant(caps, stripped);
        String noQuality = VoiceText.stripQualitySuffix(numberSource);
        if (!noQuality.isEmpty()) addAliasVariant(caps, noQuality);

        List<NameVariant> variants = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : caps.entrySet()) {
            variants.add(new NameVariant(NameProfile.of(entry.getKey()), entry.getValue()));
        }
        return variants;
    }

    private static void addVariant(Map<String, Integer> caps, String text, int cap) {
        String normalized = VoiceText.normalize(text);
        if (normalized.isEmpty()) return;
        int effective = cap == 0 ? Integer.MAX_VALUE : cap;
        Integer previous = caps.get(normalized);
        if (previous == null || effective > previous) caps.put(normalized, effective);
    }

    private static void addAliasVariant(Map<String, Integer> caps, String text) {
        String normalized = VoiceText.normalize(text);
        if (normalized.isEmpty()) return;
        String target = NAME_ALIASES.get(normalized.replace(" ", ""));
        if (target != null) addVariant(caps, target, SCORE_ALIAS);
    }

    private static int nameScore(NameProfile query, NameProfile candidate) {
        if (query.fullCompact.isEmpty() || candidate.fullCompact.isEmpty()) return -1;
        if (query.fullCompact.equals(candidate.fullCompact)) return SCORE_EXACT;
        List<String> qs = query.strippedTokens;
        List<String> cs = candidate.strippedTokens;
        if (qs.isEmpty() || cs.isEmpty()) return -1;
        if (qs.equals(cs)) return SCORE_QUALITY;

        int diff = Math.max(0, candidate.strippedCompact.length()
                - query.strippedCompact.length());
        if (qs.size() < cs.size() && isExactPrefix(qs, cs)) {
            int extra = cs.size() - qs.size();
            return SCORE_PREFIX + clamp(30 - 4 * extra - diff, 0, 30);
        }
        if (qs.size() <= cs.size() && compatiblePrefix(qs, cs)) {
            return SCORE_WORD_PREFIX + clamp(30 - diff, 0, 30);
        }
        if (qs.size() == 1 && cs.size() >= 2 && segmentMatch(qs.get(0), cs)) {
            return SCORE_SEGMENT + clamp(25 - diff, 0, 25);
        }
        int penalty = subsequencePenalty(qs, cs);
        if (penalty >= 0) {
            return SCORE_SUBSEQUENCE + clamp(30 - 3 * penalty - diff, 0, 30);
        }
        return -1;
    }

    private static int groupNameScore(NameProfile request, NameProfile group) {
        if (request.fullCompact.isEmpty() || group.fullCompact.isEmpty()) return -1;
        if (request.fullCompact.equals(group.fullCompact)) return 1000;
        List<String> qs = request.strippedTokens;
        List<String> cs = group.strippedTokens;
        if (qs.isEmpty() || cs.isEmpty()) return -1;
        if (qs.size() <= cs.size() && compatiblePrefix(qs, cs)) {
            int extra = cs.size() - qs.size();
            int diff = Math.max(0, group.strippedCompact.length()
                    - request.strippedCompact.length());
            return SCORE_WORD_PREFIX + clamp(20 - extra - diff, 0, 20);
        }
        return -1;
    }

    private static boolean isExactPrefix(List<String> query, List<String> candidate) {
        for (int i = 0; i < query.size(); i++) {
            if (!query.get(i).equals(candidate.get(i))) return false;
        }
        return true;
    }

    private static boolean compatiblePrefix(List<String> query, List<String> candidate) {
        for (int i = 0; i < query.size(); i++) {
            if (!compatible(query.get(i), candidate.get(i))) return false;
        }
        return true;
    }

    /**
     * Token compatible para prefijos: igual, o prefijo de letras de al menos 3 letras. Las
     * palabras numéricas solo valen si son idénticas («1» no prefija «10»).
     */
    private static boolean compatible(String queryToken, String candidateToken) {
        if (queryToken.equals(candidateToken)) return true;
        if (isDigits(queryToken) || isDigits(candidateToken)) return false;
        return queryToken.length() >= 3 && candidateToken.startsWith(queryToken);
    }

    /** q compacto (un solo token) repartido como prefijos de los tokens del candidato. */
    private static boolean segmentMatch(String compact, List<String> candidateTokens) {
        return segmentFrom(compact, 0, candidateTokens, 0);
    }

    private static boolean segmentFrom(String compact, int position, List<String> candidateTokens,
                                       int candidateIndex) {
        if (candidateIndex == candidateTokens.size()) return position == compact.length();
        String token = candidateTokens.get(candidateIndex);
        if (isDigits(token)) {
            if (!compact.startsWith(token, position)) return false;
            return segmentFrom(compact, position + token.length(), candidateTokens,
                    candidateIndex + 1);
        }
        int max = Math.min(token.length(), compact.length() - position);
        int min = Math.min(2, token.length());
        for (int length = max; length >= min; length--) {
            if (!token.startsWith(compact.substring(position, position + length))) continue;
            if (segmentFrom(compact, position + length, candidateTokens, candidateIndex + 1)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Penalización si las palabras de la consulta aparecen contiguas en el candidato. La última
     * palabra puede ser prefix de la del candidato (≥3 letras); las demás deben ser idénticas.
     * Devuelve -1 si no aparece.
     */
    private static int subsequencePenalty(List<String> query, List<String> candidate) {
        int querySize = query.size();
        int candidateSize = candidate.size();
        if (querySize > candidateSize) return -1;
        for (int start = 0; start + querySize <= candidateSize; start++) {
            boolean match = true;
            for (int i = 0; i < querySize; i++) {
                String q = query.get(i);
                String c = candidate.get(start + i);
                boolean last = i == querySize - 1;
                if (last ? !compatible(q, c) : !q.equals(c)) {
                    match = false;
                    break;
                }
            }
            if (match) return (candidateSize - querySize) + start;
        }
        return -1;
    }

    // ---------------------------------------------------------------------------------------
    // Números y categorías
    // ---------------------------------------------------------------------------------------

    private static NumberInfo extractNumber(String text) {
        List<String> tokens = stripLeading(
                new ArrayList<>(Arrays.asList(text.split(" "))), SEARCH_NUMBER_NOISE);
        boolean canalPrefix = false;
        if (!tokens.isEmpty()
                && (tokens.get(0).equals("canal") || tokens.get(0).equals("canales"))) {
            canalPrefix = true;
            tokens = stripLeading(new ArrayList<>(tokens.subList(1, tokens.size())),
                    SEARCH_NUMBER_NOISE);
        }
        if (tokens.isEmpty()) return new NumberInfo(-1, false);
        int number = SpanishNumbers.parse(
                VoiceText.stripQualitySuffix(VoiceText.join(tokens)));
        if (number < 0) return new NumberInfo(-1, false);
        return new NumberInfo(number, canalPrefix);
    }

    private List<Match> collect(int[] best) {
        List<Match> result = new ArrayList<>();
        for (int i = 0; i < best.length; i++) {
            if (best[i] < 0) continue;
            result.add(new Match(i, entries.get(i).candidate, best[i]));
        }
        result.sort((left, right) -> {
            int byScore = Integer.compare(right.score, left.score);
            return byScore != 0 ? byScore : Integer.compare(left.index, right.index);
        });
        return Collections.unmodifiableList(result);
    }

    private static List<String> stripLeading(List<String> tokens, Set<String> stop) {
        int index = 0;
        while (index < tokens.size() && stop.contains(tokens.get(index))) index++;
        return new ArrayList<>(tokens.subList(index, tokens.size()));
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static boolean isDigits(String token) {
        if (token.isEmpty()) return false;
        for (int i = 0; i < token.length(); i++) {
            char value = token.charAt(i);
            if (value < '0' || value > '9') return false;
        }
        return true;
    }

    private static List<String> tokenizeRuns(String normalized) {
        List<String> tokens = new ArrayList<>();
        if (normalized == null || normalized.isEmpty()) return tokens;
        for (String word : normalized.split(" ")) {
            int start = 0;
            for (int i = 1; i <= word.length(); i++) {
                boolean boundary = i == word.length();
                if (!boundary) {
                    boolean digitBefore = isDigitsChar(word.charAt(i - 1));
                    boolean digitNow = isDigitsChar(word.charAt(i));
                    boundary = digitBefore != digitNow;
                }
                if (boundary) {
                    if (i > start) tokens.add(word.substring(start, i));
                    start = i;
                }
            }
        }
        return tokens;
    }

    private static boolean isDigitsChar(char value) {
        return value >= '0' && value <= '9';
    }

    private static final class Entry {
        final Candidate candidate;
        final NameProfile profile;
        final NameProfile groupProfile;
        final String groupCanonical;

        Entry(Candidate candidate, NameProfile profile, NameProfile groupProfile,
              String groupCanonical) {
            this.candidate = candidate;
            this.profile = profile;
            this.groupProfile = groupProfile;
            this.groupCanonical = groupCanonical;
        }
    }

    private static final class NameProfile {
        final String fullCompact;
        final List<String> strippedTokens;
        final String strippedCompact;

        private NameProfile(String fullCompact, List<String> strippedTokens,
                            String strippedCompact) {
            this.fullCompact = fullCompact;
            this.strippedTokens = strippedTokens;
            this.strippedCompact = strippedCompact;
        }

        static NameProfile of(String rawName) {
            String normalized = VoiceText.normalize(rawName);
            List<String> fullTokens = tokenizeRuns(normalized);
            String stripped = VoiceText.stripQualitySuffix(normalized);
            List<String> strippedTokens = tokenizeRuns(stripped);
            return new NameProfile(String.join("", fullTokens),
                    Collections.unmodifiableList(strippedTokens),
                    String.join("", strippedTokens));
        }
    }

    private static final class NameVariant {
        final NameProfile profile;
        final int cap;

        NameVariant(NameProfile profile, int cap) {
            this.profile = profile;
            this.cap = cap;
        }
    }

    private static final class NumberInfo {
        final int number;
        final boolean canalPrefix;

        NumberInfo(int number, boolean canalPrefix) {
            this.number = number;
            this.canalPrefix = canalPrefix;
        }
    }
}
