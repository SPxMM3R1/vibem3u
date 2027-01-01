package cl.streambox.tv;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Categorías y géneros de la EPG: limpieza de etiquetas XMLTV, equivalencias entre idiomas y
 * consulta por género/tipo desde texto natural o desde código.
 *
 * <p>Clase pura (sin Android): solo mira etiquetas {@code <category>}, nunca títulos ni
 * descripciones. Así una descripción deportiva que diga «acción» no convierte el partido en
 * una película de acción.
 */
public final class EpgCategories {
    public static final int MAX_CATEGORIES_PER_PROGRAMME = EpgProgramme.MAX_CATEGORIES;
    public static final int MAX_CATEGORY_CHARS = EpgProgramme.MAX_CATEGORY_CHARS;

    // Tipos de contenido (se pueden combinar con un género).
    public static final String MOVIE = "movie";
    public static final String SERIES = "series";

    // Géneros.
    public static final String ACTION = "action";
    public static final String ADULT = "adult";
    public static final String ADVENTURE = "adventure";
    public static final String ANIMATION = "animation";
    public static final String ANIME = "anime";
    public static final String ARTS = "arts";
    public static final String BIOGRAPHY = "biography";
    public static final String BUSINESS = "business";
    public static final String COMEDY = "comedy";
    public static final String COOKING = "cooking";
    public static final String CRIME = "crime";
    public static final String CULTURE = "culture";
    public static final String DANCE = "dance";
    public static final String DOCUMENTARY = "documentary";
    public static final String DRAMA = "drama";
    public static final String EDUCATIONAL = "educational";
    public static final String ENTERTAINMENT = "entertainment";
    public static final String FAMILY = "family";
    public static final String FANTASY = "fantasy";
    public static final String FASHION = "fashion";
    public static final String GAME_SHOW = "game_show";
    public static final String GAMING = "gaming";
    public static final String HEALTH = "health";
    public static final String HISTORY = "history";
    public static final String HOLIDAY = "holiday";
    public static final String HOME = "home";
    public static final String HORROR = "horror";
    public static final String LITERATURE = "literature";
    public static final String MARTIAL_ARTS = "martial_arts";
    public static final String MUSIC = "music";
    public static final String MYSTERY = "mystery";
    public static final String NATURE = "nature";
    public static final String NEWS = "news";
    public static final String POLITICS = "politics";
    public static final String REALITY = "reality";
    public static final String ROMANCE = "romance";
    public static final String SCIENCE = "science";
    public static final String SCIENCE_FICTION = "science_fiction";
    public static final String SPORTS = "sports";
    public static final String TALK = "talk";
    public static final String TECHNOLOGY = "technology";
    public static final String THRILLER = "thriller";
    public static final String TRAVEL = "travel";
    public static final String WESTERN = "western";

    // Subgéneros deportivos: etiquetan también SPORTS para que «deporte» los encuentre, pero una
    // consulta específica («fútbol») no se conforma con un «Deporte» genérico.
    public static final String AMERICAN_FOOTBALL = "american_football";
    public static final String BASEBALL = "baseball";
    public static final String BASKETBALL = "basketball";
    public static final String BOXING = "boxing";
    public static final String CYCLING = "cycling";
    public static final String ESPORTS = "esports";
    public static final String FOOTBALL = "football";
    public static final String HOCKEY = "hockey";
    public static final String MOTORSPORT = "motorsport";
    public static final String RUGBY = "rugby";
    public static final String TENNIS = "tennis";
    public static final String VOLLEYBALL = "volleyball";

    private static final String[] NO_TAGS = new String[0];
    private static final int MAX_COMPOSITION_DEPTH = 5;
    private static final Set<String> TYPE_TAGS = Collections.unmodifiableSet(
            new LinkedHashSet<>(Arrays.asList(MOVIE, SERIES)));
    /** subgénero → género del que forma parte; se usa al interpretar consultas. */
    private static final Map<String, String> BROADER = broaderMap();
    private static final Map<String, String[]> ALIASES = new HashMap<>();
    private static final Set<String> LABEL_ONLY_ALIASES = new HashSet<>();
    private static final Pattern DELIMITERS = Pattern.compile("[,;|/&+]");
    private static final Pattern CONNECTORS = Pattern.compile(
            "\\s+(?:y|e|o|u|and|or|et|und)\\s+", Pattern.CASE_INSENSITIVE);
    private static final Set<String> MOVIE_WORDS = wordSet(
            "pelicula", "peliculas", "cine", "cines", "movie", "movies", "film", "films",
            "filme", "filmes", "largometraje", "largometrajes", "cinema");
    private static final Set<String> SERIES_WORDS = wordSet(
            "serie", "series", "teleserie", "teleseries", "telenovela", "telenovelas");
    private static final Set<String> RELATION_WORDS = wordSet(
            "de", "del", "of", "sobre", "about", "sur", "do", "da", "d", "du", "des");
    private static final Set<String> SKIP_WORDS = wordSet(
            "de", "del", "of", "sobre", "about", "sur", "do", "da", "d", "du", "des",
            "el", "la", "los", "las", "un", "una", "unos", "unas", "the", "a", "an",
            "le", "les");
    private static final Map<String, List<Phrase>> PHRASES_BY_FIRST;

    static {
        registerAliases();
        PHRASES_BY_FIRST = buildPhrases();
    }

    private EpgCategories() {}

    /** Limpia una lista de categorías: recorta, colapsa espacios, quita duplicados y acota. */
    public static List<String> normalize(List<String> categories) {
        return EpgProgramme.normalizeCategories(categories);
    }

    /** Limpia una sola etiqueta; vacía si no queda texto. */
    public static String normalizeLabel(String label) {
        return EpgProgramme.normalizeCategory(label);
    }

    /** Une categorías de dos programas sin duplicar. */
    public static List<String> mergeCategories(List<String> first, List<String> second) {
        return EpgProgramme.mergeCategories(first, second);
    }

    /** Etiquetas canónicas de una categoría XMLTV; vacío si no se reconoce. */
    public static Set<String> tagsForLabel(String label) {
        return immutableSet(resolveText(label, 0));
    }

    /** Unión de etiquetas canónicas de varias categorías. */
    public static Set<String> tagsForCategories(Collection<String> categories) {
        if (categories == null || categories.isEmpty()) return Collections.emptySet();
        LinkedHashSet<String> union = new LinkedHashSet<>();
        for (String category : categories) {
            if (category == null) continue;
            Collections.addAll(union, resolveText(category, 0));
        }
        return union.isEmpty() ? Collections.emptySet() : Collections.unmodifiableSet(union);
    }

    /**
     * Consulta por tipo y/o géneros. Un programa cumple si alguna de sus categorías aporta el
     * tipo pedido (si lo hay) y alguno de los géneros pedidos (si los hay). Nunca se infiere por
     * título ni descripción.
     */
    public static final class Query {
        private final Set<String> types;
        private final Set<String> genres;

        private Query(Collection<String> types, Collection<String> genres) {
            this.types = copySet(types);
            this.genres = copySet(genres);
        }

        /**
         * Interpreta una frase natural o una categoría suelta: «¿qué películas de acción hay?»,
         * «series de drama», «deportes», «fútbol americano», «películas».
         */
        public static Query parse(CharSequence text) {
            if (text == null) return new Query(Collections.emptySet(), Collections.emptySet());
            String folded = EpgProgramme.fold(text.toString());
            if (folded.isEmpty()) return new Query(Collections.emptySet(), Collections.emptySet());
            String[] tokens = folded.split(" ");
            LinkedHashSet<String> types = new LinkedHashSet<>();
            LinkedHashSet<String> genres = new LinkedHashSet<>();
            int index = 0;
            while (index < tokens.length) {
                Phrase matched = null;
                List<Phrase> candidates = PHRASES_BY_FIRST.get(tokens[index]);
                if (candidates != null) {
                    for (Phrase phrase : candidates) {
                        if (matchesAt(tokens, index, phrase.words)) {
                            matched = phrase;
                            break;
                        }
                    }
                }
                if (matched == null) {
                    index++;
                    continue;
                }
                for (String type : matched.types) types.add(type);
                for (String genre : matched.genres) genres.add(genre);
                index += matched.words.length;
            }
            return new Query(types, genres);
        }

        /**
         * Construye la consulta con constantes de {@link EpgCategories} o con etiquetas/
         * frases reconocidas («Película», «Acción», «Fútbol»). El tipo puede ser null.
         */
        public static Query of(String type, String... genres) {
            LinkedHashSet<String> types = new LinkedHashSet<>();
            LinkedHashSet<String> genreSet = new LinkedHashSet<>();
            if (type != null && !type.trim().isEmpty()) {
                for (String tag : resolveText(type, 0)) {
                    if (TYPE_TAGS.contains(tag)) types.add(tag);
                }
            }
            if (genres != null) {
                for (String genre : genres) {
                    if (genre == null || genre.trim().isEmpty()) continue;
                    for (String tag : narrow(resolveText(genre, 0))) {
                        if (!TYPE_TAGS.contains(tag)) genreSet.add(tag);
                    }
                }
            }
            return new Query(types, genreSet);
        }

        public boolean isEmpty() { return types.isEmpty() && genres.isEmpty(); }
        public Set<String> getTypes() { return types; }
        public Set<String> getGenres() { return genres; }

        /** ¿El programa cumple el tipo y/o los géneros de esta consulta? */
        public boolean matches(EpgProgramme programme) {
            return programme != null && matchesCategories(programme.getCategories());
        }

        public boolean matchesCategories(Collection<String> categories) {
            if (isEmpty() || categories == null || categories.isEmpty()) return false;
            boolean typeMatched = types.isEmpty();
            boolean genreMatched = genres.isEmpty();
            for (String category : categories) {
                if (category == null) continue;
                for (String tag : resolveText(category, 0)) {
                    if (!typeMatched && types.contains(tag)) typeMatched = true;
                    if (!genreMatched && genres.contains(tag)) genreMatched = true;
                    if (typeMatched && genreMatched) return true;
                }
            }
            return typeMatched && genreMatched;
        }

        @Override
        public String toString() {
            return "Query{types=" + types + ", genres=" + genres + "}";
        }
    }

    private static final class Phrase {
        private final String[] words;
        private final String[] types;
        private final String[] genres;

        private Phrase(String[] words, String[] types, String[] genres) {
            this.words = words;
            this.types = types;
            this.genres = genres;
        }
    }

    private static boolean matchesAt(String[] tokens, int index, String[] words) {
        if (index + words.length > tokens.length) return false;
        for (int offset = 0; offset < words.length; offset++) {
            if (!words[offset].equals(tokens[index + offset])) return false;
        }
        return true;
    }

    private static Map<String, List<Phrase>> buildPhrases() {
        Map<String, List<Phrase>> mutable = new HashMap<>();
        for (Map.Entry<String, String[]> entry : ALIASES.entrySet()) {
            String key = entry.getKey();
            if (LABEL_ONLY_ALIASES.contains(key)) continue;
            String[] tags = entry.getValue();
            LinkedHashSet<String> types = new LinkedHashSet<>();
            LinkedHashSet<String> genres = new LinkedHashSet<>();
            for (String tag : tags) {
                if (TYPE_TAGS.contains(tag)) types.add(tag);
            }
            for (String tag : narrow(tags)) {
                if (!TYPE_TAGS.contains(tag)) genres.add(tag);
            }
            if (types.isEmpty() && genres.isEmpty()) continue;
            String[] words = key.split(" ");
            if (words.length == 0) continue;
            List<Phrase> bucket = mutable.get(words[0]);
            if (bucket == null) {
                bucket = new ArrayList<>();
                mutable.put(words[0], bucket);
            }
            bucket.add(new Phrase(
                    words,
                    types.toArray(new String[0]),
                    genres.toArray(new String[0])
            ));
        }
        Map<String, List<Phrase>> result = new HashMap<>(mutable.size());
        for (Map.Entry<String, List<Phrase>> entry : mutable.entrySet()) {
            List<Phrase> bucket = entry.getValue();
            bucket.sort((left, right) -> Integer.compare(right.words.length, left.words.length));
            result.put(entry.getKey(), Collections.unmodifiableList(bucket));
        }
        return Collections.unmodifiableMap(result);
    }

    /**
     * Resuelve una etiqueta o frase: primero el diccionario directo, luego separadores
     * («Acción / Aventura», «['documentary', 'food']»), y por último composiciones
     * («Película de acción», «Series de drama», «Documental de naturaleza»).
     */
    private static String[] resolveText(String text, int depth) {
        if (text == null || depth > MAX_COMPOSITION_DEPTH) return NO_TAGS;
        String folded = EpgProgramme.fold(text);
        if (folded.isEmpty()) return NO_TAGS;
        String[] direct = ALIASES.get(folded);
        if (direct != null) return direct;
        String[] parts = splitDelimited(text);
        if (parts != null) {
            LinkedHashSet<String> union = new LinkedHashSet<>();
            for (String part : parts) {
                String[] partTags = resolveText(part, depth + 1);
                if (partTags.length > 0) Collections.addAll(union, partTags);
            }
            return union.isEmpty() ? NO_TAGS : union.toArray(new String[0]);
        }
        return composeFolded(folded, depth + 1);
    }

    private static String[] resolveFoldedPhrase(String key, int depth) {
        if (key == null || key.isEmpty() || depth > MAX_COMPOSITION_DEPTH) return NO_TAGS;
        String[] direct = ALIASES.get(key);
        if (direct != null) return direct;
        return composeFolded(key, depth + 1);
    }

    private static String[] composeFolded(String key, int depth) {
        if (key.isEmpty() || depth > MAX_COMPOSITION_DEPTH) return NO_TAGS;
        String[] tokens = key.indexOf(' ') < 0 ? new String[]{key} : key.split(" ");
        if (tokens.length < 2) return NO_TAGS;
        if (MOVIE_WORDS.contains(tokens[0])) {
            int start = skipConnectors(tokens, 1);
            if (start < tokens.length) {
                String[] rest = resolveFoldedPhrase(join(tokens, start, tokens.length), depth + 1);
                if (rest.length > 0) return unite(new String[]{MOVIE}, rest);
            }
        }
        if (MOVIE_WORDS.contains(tokens[tokens.length - 1])) {
            int first = skipConnectors(tokens, 0);
            if (first < tokens.length - 1) {
                String[] prefix = resolveFoldedPhrase(
                        join(tokens, first, tokens.length - 1), depth + 1);
                if (prefix.length > 0) return unite(new String[]{MOVIE}, prefix);
            }
        }
        if (SERIES_WORDS.contains(tokens[0])) {
            int start = skipConnectors(tokens, 1);
            if (start < tokens.length) {
                String[] rest = resolveFoldedPhrase(join(tokens, start, tokens.length), depth + 1);
                if (rest.length > 0) return unite(new String[]{SERIES}, rest);
            }
        }
        if (SERIES_WORDS.contains(tokens[tokens.length - 1])) {
            int first = skipConnectors(tokens, 0);
            if (first < tokens.length - 1) {
                String[] prefix = resolveFoldedPhrase(
                        join(tokens, first, tokens.length - 1), depth + 1);
                if (prefix.length > 0) return unite(new String[]{SERIES}, prefix);
            }
        }
        int leading = skipConnectors(tokens, 0);
        for (int index = 1; index < tokens.length - 1; index++) {
            if (!RELATION_WORDS.contains(tokens[index])) continue;
            if (index <= leading) continue;
            String[] left = resolveFoldedPhrase(join(tokens, leading, index), depth + 1);
            if (left.length == 0) continue;
            int rightStart = skipConnectors(tokens, index + 1);
            if (rightStart >= tokens.length) continue;
            String[] right = resolveFoldedPhrase(
                    join(tokens, rightStart, tokens.length), depth + 1);
            if (right.length == 0) continue;
            return unite(left, right);
        }
        return NO_TAGS;
    }

    private static int skipConnectors(String[] tokens, int start) {
        while (start < tokens.length && SKIP_WORDS.contains(tokens[start])) start++;
        return start;
    }

    private static String join(String[] tokens, int from, int to) {
        StringBuilder result = new StringBuilder();
        for (int index = from; index < to; index++) {
            if (result.length() > 0) result.append(' ');
            result.append(tokens[index]);
        }
        return result.toString();
    }

    private static String[] unite(String[] first, String[] second) {
        LinkedHashSet<String> union = new LinkedHashSet<>();
        Collections.addAll(union, first);
        Collections.addAll(union, second);
        return union.toArray(new String[0]);
    }

    private static String[] splitDelimited(String text) {
        String[] chunks = DELIMITERS.split(text);
        List<String> parts = new ArrayList<>(chunks.length);
        for (String chunk : chunks) {
            String trimmed = chunk.trim();
            if (trimmed.isEmpty()) continue;
            for (String piece : CONNECTORS.split(trimmed)) {
                String candidate = piece.trim();
                if (!candidate.isEmpty()) parts.add(candidate);
            }
        }
        return parts.size() > 1 ? parts.toArray(new String[0]) : null;
    }

    /** Quita los géneros amplios cuando en el mismo conjunto viene uno más específico. */
    private static String[] narrow(String[] tags) {
        List<String> result = new ArrayList<>(tags.length);
        for (String tag : tags) {
            boolean isBroader = false;
            for (String other : tags) {
                if (!tag.equals(other) && tag.equals(BROADER.get(other))) {
                    isBroader = true;
                    break;
                }
            }
            if (!isBroader) result.add(tag);
        }
        return result.toArray(new String[0]);
    }

    private static Set<String> immutableSet(String[] tags) {
        if (tags.length == 0) return Collections.emptySet();
        LinkedHashSet<String> set = new LinkedHashSet<>(tags.length);
        Collections.addAll(set, tags);
        return Collections.unmodifiableSet(set);
    }

    private static Set<String> copySet(Collection<String> values) {
        if (values == null || values.isEmpty()) return Collections.emptySet();
        return Collections.unmodifiableSet(new LinkedHashSet<>(values));
    }

    private static Map<String, String> broaderMap() {
        Map<String, String> map = new HashMap<>();
        String[] sports = {
                AMERICAN_FOOTBALL, BASEBALL, BASKETBALL, BOXING, CYCLING, ESPORTS, FOOTBALL,
                HOCKEY, MOTORSPORT, RUGBY, TENNIS, VOLLEYBALL
        };
        for (String sport : sports) map.put(sport, SPORTS);
        map.put(ANIME, ANIMATION);
        return Collections.unmodifiableMap(map);
    }

    private static Set<String> wordSet(String... words) {
        return Collections.unmodifiableSet(new HashSet<>(Arrays.asList(words)));
    }

    private static void register(String tag, String... labels) {
        register(true, new String[]{tag}, labels);
    }

    private static void register(String[] tags, String... labels) {
        register(true, tags, labels);
    }

    private static void registerLabelOnly(String[] tags, String... labels) {
        register(false, tags, labels);
    }

    private static void register(boolean queryable, String[] tags, String... labels) {
        for (String label : labels) {
            String key = EpgProgramme.fold(label);
            if (key.isEmpty()) continue;
            String[] previous = ALIASES.put(key, tags);
            if (previous != null && !Arrays.equals(previous, tags)) {
                throw new IllegalStateException("Etiqueta EPG duplicada: " + key);
            }
            if (!queryable) LABEL_ONLY_ALIASES.add(key);
        }
    }

    private static void registerAliases() {
        // Tipos y géneros base: español, inglés y variantes habituales.
        register(MOVIE, "pelicula", "peliculas", "cine", "cines", "movie", "movies", "film",
                "films", "filme", "filmes", "largometraje", "largometrajes", "cinema",
                "tv movie", "tv movies");
        register(SERIES, "serie", "series", "teleserie", "teleseries", "telenovela",
                "telenovelas", "serie de television", "series de television", "tv series");
        register(ACTION, "accion", "action", "actioner", "actioners");
        register(ADVENTURE, "aventura", "aventuras", "adventure", "adventures");
        register(ANIMATION, "animacion", "animaciones", "animation", "animations", "animated",
                "dibujos animados", "animado", "animada", "animados", "animadas");
        register(new String[]{ANIMATION, ANIME}, "anime", "animes");
        register(COMEDY, "comedia", "comedias", "comedy", "comedies", "sitcom", "sitcoms");
        register(DRAMA, "drama", "dramas", "dramatico", "dramatica", "dramaticos", "dramaticas",
                "dramatic");
        register(SCIENCE_FICTION, "ciencia ficcion", "c ficcion", "sci fi", "scifi",
                "science fiction", "ficcion cientifica");
        register(THRILLER, "suspenso", "suspense", "thriller", "thrillers");
        register(HORROR, "terror", "horror", "horrors");
        register(CRIME, "crimen", "crimenes", "crime", "crimes", "policial", "policiales",
                "policiaco", "policiaca", "policiacos", "policiacas", "detective", "detectives",
                "true crime", "film noir", "noir");
        register(MYSTERY, "misterio", "misterios", "mystery", "mysteries");
        register(FAMILY, "infantil", "infantiles", "familia", "familias", "familiar",
                "familiares", "children", "child", "kids", "kid", "family", "families",
                "nino", "nina", "ninos", "ninas");
        register(DOCUMENTARY, "documental", "documentales", "documentary", "documentaries",
                "documentaire", "documentaires", "docu", "docus");
        register(new String[]{DOCUMENTARY, SCIENCE}, "documentaire scientifique",
                "magazine scientifique");
        register(new String[]{DOCUMENTARY, NATURE}, "magazine de la nature");
        register(DOCUMENTARY, "documentaire de societe", "magazine de decouvertes");
        register(SPORTS, "deporte", "deportes", "sport", "sports");
        register(NEWS, "noticias", "noticia", "noticiero", "noticieros", "news", "newscast",
                "newscasts", "journal", "journals", "newsmagazine", "newsmagazines",
                "public affairs", "actualidad", "informativo", "informativos", "ειδησεις",
                "ειδηση", "magazine d information");
        register(MUSIC, "musica", "musicas", "music", "musical", "musicales", "concierto",
                "conciertos", "concerto", "concertos", "rock", "pop", "jazz", "opera",
                "operas");
        register(ENTERTAINMENT, "entretenimiento", "entretenimientos", "entertainment",
                "variedad", "variedades", "variety", "espectaculo", "espectaculos",
                "espetaculo", "espetaculos");
        register(REALITY, "reality", "reality show", "reality shows", "competition reality",
                "reality competitivo", "reality competitiva");
        register(GAME_SHOW, "game show", "game shows", "concurso", "concursos", "quiz show",
                "quiz shows", "programa de concurso");
        register(TALK, "talk", "talk show", "talk shows", "entrevista", "entrevistas",
                "interview", "interviews", "debate", "debates", "debat", "tertulia",
                "tertulias", "charla", "charlas");
        register(ARTS, "arte", "artes", "art", "arts");
        register(CULTURE, "cultura", "culturas", "culture", "cultures");
        register(new String[]{ARTS, CULTURE}, "cultural", "culturales");
        register(DANCE, "baile", "bailes", "danza", "danzas", "dance", "dancing", "ballet");
        register(LITERATURE, "literatura", "literaturas", "literature", "books", "book",
                "libro", "libros", "literario", "literaria");
        register(FASHION, "moda", "fashion");
        register(HEALTH, "salud", "health", "medicina", "medicine", "medical", "medico",
                "medica", "medicos", "medicas");
        register(POLITICS, "politica", "politicas", "politics", "political", "politico",
                "politicos");
        register(BUSINESS, "negocios", "negocio", "business", "financial", "finance",
                "finanzas", "economia", "economy", "economico", "economica");
        register(EDUCATIONAL, "educativo", "educativa", "educativos", "educativas",
                "educational", "education", "educacion");
        register(HOLIDAY, "fiestas", "fiesta", "holiday", "holidays", "navidad", "christmas");
        register(TECHNOLOGY, "tecnologia", "technology", "technologies", "computacion",
                "computadora", "computadoras", "computers", "computer", "informatica",
                "computing");
        register(SCIENCE, "ciencia", "ciencias", "science", "sciences", "cientifico",
                "cientifica", "cientificos", "cientificas", "scientific");
        register(HISTORY, "historia", "history", "historico", "historica", "historicos",
                "historicas", "historical");
        register(BIOGRAPHY, "biografia", "biografias", "biography", "biographies",
                "biografico", "biografica", "biopic", "biopics");
        register(NATURE, "naturaleza", "nature", "natural", "naturales", "animales",
                "animals", "animal", "medio ambiente", "environment", "ecologia", "ecology",
                "pets", "mascotas");
        register(TRAVEL, "viajes", "viaje", "travel", "travels", "tourism", "turismo",
                "tourist", "travel tourism", "τουριστικα", "ταξιδια");
        register(COOKING, "cocina", "cocinar", "cooking", "cookery", "gastronomia",
                "gastronomy", "food", "foods", "comida", "comidas", "recetas", "receta",
                "recipes");
        register(HOME, "hogar", "home", "decoracion", "decoration", "bricolaje", "diy");
        register(WESTERN, "western", "westerns", "oeste", "del oeste");
        register(FANTASY, "fantasia", "fantasias", "fantasy", "fantasies", "fantastico",
                "fantastica", "fantasticos", "fantasticas");
        register(ROMANCE, "romance", "romances", "romantica", "romanticas", "romantico",
                "romanticos", "romantic");
        register(ADULT, "adultos", "adulto", "adult", "adults", "adults only", "erotico",
                "erotica", "eroticos", "eroticas", "erotic", "erotiek", "erotisch",
                "erotique", "porno", "xxx");
        register(GAMING, "gaming", "videojuegos", "videojuego", "videogames", "videogame");
        register(MARTIAL_ARTS, "artes marciales", "arte marcial", "martial arts", "martial art");

        // Etiquetas compuestas de varios géneros.
        register(new String[]{COMEDY, ROMANCE}, "comedia romantica", "comedias romanticas",
                "romantic comedy", "romantic comedies");
        register(new String[]{COMEDY, DRAMA}, "comedy drama", "comedy dramas",
                "comedia dramatica", "comedia drama", "dramedy");
        register(new String[]{CRIME, DRAMA}, "crime drama", "crime dramas", "drama criminal",
                "drama policial", "drama policiaco");
        register(new String[]{DRAMA, HISTORY}, "historical drama", "historical dramas",
                "drama historico", "drama historica");

        // Deportes: el subgénero concreto también etiqueta SPORTS.
        register(new String[]{SPORTS, FOOTBALL}, "futbol", "soccer", "futbol espanol",
                "futbol mexicano", "futbol italiano", "futbol chileno", "futbol argentino",
                "futbol brasileno", "futbol ingles", "futbol aleman", "futbol frances",
                "futbol portugues", "futbol uruguayo", "futbol colombiano", "futbol peruano",
                "futbol ecuatoriano", "futbol venezolano", "futbol paraguayo",
                "futbol boliviano", "futbol centroamericano", "uefa", "fifa",
                "champions league", "liga de campeones", "copa libertadores",
                "copa sudamericana");
        registerLabelOnly(new String[]{SPORTS, FOOTBALL}, "football");
        register(new String[]{SPORTS, AMERICAN_FOOTBALL}, "futbol americano",
                "football americano", "american football", "nfl",
                "futbol americano profesional");
        register(new String[]{SPORTS, BASEBALL}, "beisbol", "baseball", "mlb",
                "major league baseball");
        register(new String[]{SPORTS, BASKETBALL}, "baloncesto", "basquetbol", "basquet",
                "basketball", "nba");
        register(new String[]{SPORTS, TENNIS}, "tenis", "tennis", "atp", "wta");
        register(new String[]{SPORTS, VOLLEYBALL}, "voleibol", "volleyball", "voley");
        register(new String[]{SPORTS, ESPORTS}, "esports", "e sports",
                "videojuegos competitivos");
        register(new String[]{SPORTS, CYCLING}, "ciclismo", "cycling");
        register(new String[]{SPORTS, BOXING}, "boxeo", "boxing");
        register(new String[]{SPORTS, RUGBY}, "rugby");
        register(new String[]{SPORTS, HOCKEY}, "hockey");
        register(new String[]{SPORTS, MOTORSPORT}, "formula 1", "formula uno", "f1",
                "motorsport", "motociclismo", "moto gp", "motogp");
        register(new String[]{SPORTS, TALK}, "sports talk", "talk deportivo");
        register(SPORTS, "action sports", "action sport", "multi sport event",
                "classic sport event", "deportes de accion", "deporte de accion",
                "deportes de aventura", "deporte de aventura");
    }
}
