package cl.streambox.tv.voice;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Normalización y limpieza del texto que reconoce TinyASR en español.
 *
 * <p>El ASR no garantiza puntuación ni tildes y a veces agrega muletillas. Todo lo que hay acá
 * es Java puro (sin Android, red ni modelos):
 * <ul>
 *   <li>{@link #normalize(String)}: minúsculas, sin tildes (la ñ pasa a n), puntuación a
 *       espacios, espacios colapsados. Un nombre como «ESPN-2» o «ESPN 2» queda «espn 2».</li>
 *   <li>{@link #stripFillers(String)}: normaliza y quita cortesías/muletillas de inicio
 *       («por favor», «oye», «a ver», «quiero», «puedes», «me gustaría», «dime»…); también
 *       quita «por favor»/«porfa» en cualquier posición y un «gracias» final.</li>
 *   <li>{@link #isGuideQuestion(String)}: detecta preguntas cuya respuesta vive en la guía
 *       (EPG). Funciona sin signos de interrogación; con «?» acepta además frases que empiezan
 *       con un tema («¿películas de acción?»). No detecta órdenes como «abre la guía» ni
 *       preguntas ajenas como «¿qué canal es ESPN?».</li>
 *   <li>{@link #stripQualitySuffix(String)}: quita sufijos de calidad al final («HD», «FHD»,
 *       «UHD», «4K», «SD», «1080p», «en HD», «full HD»), para comparar nombres de canales.</li>
 * </ul>
 *
 * <p>Todo es idempotente sobre texto ya normalizado y tolera {@code null} (devuelve cadena
 * vacía).
 */
public final class VoiceText {
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern NON_ALNUM = Pattern.compile("[^a-z0-9]+");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern QUALITY_SUFFIX = Pattern.compile(
            "(?:\\s+(?:full\\s+hd|en\\s+hd|hd|fhd|uhd|sd|4k|8k|1080p|720p|1080i|576p|480p|hq))+$");

    /** Preguntas de guía: «qué hay», «qué dan», «qué películas», «qué deportes»… */
    private static final Pattern GUIDE_QUESTION = Pattern.compile(
            "\\b(?:que|cual|cuales)\\s+(?:hay|dan|da|echa|echan|estan\\s+dando|esta\\s+dando"
                    + "|estan\\s+pasando|estan\\s+echando|estan\\s+poniendo|sale|salen|pasan"
                    + "|ponen|se\\s+ve|se\\s+puede\\s+ver|programacion|pelicula|peliculas|peli"
                    + "|pelis|film|films|cine|serie|series|teleserie|teleseries|telenovela"
                    + "|telenovelas|deporte|deportes|noticia|noticias|documental|documentales"
                    + "|programa|programas|funcion|funciones|genero|generos|historia|historias)\\b");
    private static final Pattern GUIDE_CUAL = Pattern.compile(
            "\\b(?:cual|cuales)\\s+(?:es|son)\\s+(?:la|las|los|el)?\\s*(?:programacion"
                    + "|peliculas|series|deportes|noticias|documentales|programas|funciones"
                    + "|generos)\\b");

    /** Temas que, con signo de interrogación explícito, delatan una consulta de guía. */
    private static final List<String> GUIDE_TOPIC_STARTS = List.of(
            "pelicula", "peliculas", "peli", "pelis", "film", "films", "cine",
            "serie", "series", "teleserie", "teleseries", "telenovela", "telenovelas",
            "deporte", "deportes", "noticia", "noticias", "documental", "documentales",
            "programa", "programas", "funcion", "funciones", "genero", "generos");

    /** Muletillas de inicio; se prueban de la frase más larga a la más corta. */
    private static final List<String> LEADING_FILLERS = sortedFillers(
            "por favor", "porfa", "porfavor",
            "oye", "oiga", "hey", "hola", "disculpa", "disculpe", "perdona", "perdone",
            "a ver",
            "me gustaria que", "me gustaria", "me gustaria saber",
            "quiero que", "quiero", "queremos", "queria", "quisiera",
            "me puedes", "me podrias", "me podes", "me puede", "me pueden",
            "puedes", "podrias", "podes", "puede", "pueden",
            "me ayudas a", "me ayudas", "ayudame a", "ayudame", "me ayudaria",
            "necesito que", "necesito",
            "me", "yo", "saber", "dime", "decime");

    private static final List<String> TRAILING_POLITE = sortedFillers(
            "muchas gracias", "gracias");

    private VoiceText() {
    }

    /**
     * Minúsculas, sin diacríticos, con letras y dígitos separados por un solo espacio.
     * Ejemplos: «¿Qué dan en TVN?» → «que dan en tvn»; «ESPN-2» → «espn 2»;
     * «NatGeo» → «natgeo»; «Música» → «musica». Nunca devuelve {@code null}.
     */
    public static String normalize(String text) {
        if (text == null || text.isEmpty()) return "";
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFD);
        String noMarks = MARKS.matcher(decomposed).replaceAll("");
        String lower = noMarks.toLowerCase(Locale.ROOT);
        String spaced = NON_ALNUM.matcher(lower).replaceAll(" ");
        return SPACES.matcher(spaced).replaceAll(" ").trim();
    }

    /**
     * Normaliza y quita muletillas. Acepta texto crudo o ya normalizado. Conserva el orden y
     * las palabras con significado («solo», «todos», «guía», «canal», nombres de canales).
     */
    public static String stripFillers(String text) {
        String normalized = normalize(text);
        if (normalized.isEmpty()) return "";
        List<String> tokens = new ArrayList<>(Arrays.asList(normalized.split(" ")));
        removePhraseAnywhere(tokens, "por", "favor");
        removePhraseAnywhere(tokens, "porfa");
        removePhraseAnywhere(tokens, "porfavor");
        while (true) {
            boolean removed = false;
            for (String filler : LEADING_FILLERS) {
                String[] parts = filler.split(" ");
                if (startsWith(tokens, parts)) {
                    tokens.subList(0, parts.length).clear();
                    removed = true;
                    break;
                }
            }
            if (!removed) break;
        }
        for (String phrase : TRAILING_POLITE) {
            String[] parts = phrase.split(" ");
            if (endsWith(tokens, parts)) {
                tokens.subList(tokens.size() - parts.length, tokens.size()).clear();
                break;
            }
        }
        return String.join(" ", tokens);
    }

    /** Igual que {@link #stripFillers(String)}; atajo para quien no necesita el paso separado. */
    public static String clean(String text) {
        return stripFillers(text);
    }

    /**
     * ¿La frase pide datos de la guía (EPG)? No requiere «¿» ni «?»: reconoce «que dan ahora en
     * TVN», «que peliculas de accion hay», «que deportes hay ahora», «que hay ahora»,
     * «cual es la programacion» y «hay peliculas de accion» (sin «qué»). Distingue de órdenes
     * como «abre la guía» o «canal siguiente».
     */
    public static boolean isGuideQuestion(String text) {
        String raw = text == null ? "" : text;
        String cleaned = stripFillers(raw);
        if (cleaned.isEmpty()) return false;
        if (GUIDE_QUESTION.matcher(cleaned).find() || GUIDE_CUAL.matcher(cleaned).find()) {
            return true;
        }
        // «¿Hay películas de acción?» también es una pregunta de guía, con o sin «qué».
        if (cleaned.equals("hay") || cleaned.startsWith("hay ")) return true;
        boolean hasQuestionMark = raw.indexOf('?') >= 0 || raw.indexOf('¿') >= 0;
        if (!hasQuestionMark) return false;
        String first = firstWord(cleaned);
        return GUIDE_TOPIC_STARTS.contains(first);
    }

    /**
     * Quita al final los sufijos de calidad: HD, FHD, UHD, SD, 4K, 8K, 1080p, 720p, 1080i,
     * 576p, 480p, HQ, «en HD» y «full HD». «TVN HD» → «tvn»; «ESPN 2 HD» → «espn 2».
     * No toca el resto del nombre. Sirve para reconocer números («canal 5 HD») y para
     * comparar nombres; un canal que se llame distinto solo por el sufijo conserva su
     * coincidencia exacta en {@link VoiceChannelIndex}.
     */
    public static String stripQualitySuffix(String text) {
        String normalized = normalize(text);
        if (normalized.isEmpty()) return "";
        return QUALITY_SUFFIX.matcher(normalized).replaceFirst("").trim();
    }

    /** Palabras normalizadas de un texto; lista vacía si no queda nada. Uso interno del paquete. */
    static List<String> words(String text) {
        String normalized = normalize(text);
        if (normalized.isEmpty()) return Collections.emptyList();
        return Arrays.asList(normalized.split(" "));
    }

    static String join(List<String> tokens) {
        return String.join(" ", tokens);
    }

    static boolean containsAny(List<String> tokens, String... words) {
        for (String word : words) {
            if (tokens.contains(word)) return true;
        }
        return false;
    }

    static boolean containsAny(List<String> tokens, java.util.Collection<String> words) {
        for (String word : words) {
            if (tokens.contains(word)) return true;
        }
        return false;
    }

    static boolean containsAnyPrefix(List<String> tokens, String... prefixes) {
        for (String token : tokens) {
            for (String prefix : prefixes) {
                if (token.startsWith(prefix)) return true;
            }
        }
        return false;
    }

    private static String firstWord(String cleaned) {
        int space = cleaned.indexOf(' ');
        return space < 0 ? cleaned : cleaned.substring(0, space);
    }

    private static boolean startsWith(List<String> tokens, String[] parts) {
        if (tokens.size() < parts.length) return false;
        for (int i = 0; i < parts.length; i++) {
            if (!tokens.get(i).equals(parts[i])) return false;
        }
        return true;
    }

    private static boolean endsWith(List<String> tokens, String[] parts) {
        if (tokens.size() < parts.length) return false;
        int offset = tokens.size() - parts.length;
        for (int i = 0; i < parts.length; i++) {
            if (!tokens.get(offset + i).equals(parts[i])) return false;
        }
        return true;
    }

    private static void removePhraseAnywhere(List<String> tokens, String... parts) {
        if (parts.length == 0) return;
        int i = 0;
        while (i + parts.length <= tokens.size()) {
            boolean match = true;
            for (int offset = 0; offset < parts.length; offset++) {
                if (!tokens.get(i + offset).equals(parts[offset])) {
                    match = false;
                    break;
                }
            }
            if (match) {
                tokens.subList(i, i + parts.length).clear();
            } else {
                i++;
            }
        }
    }

    private static List<String> sortedFillers(String... fillers) {
        List<String> list = new ArrayList<>(Arrays.asList(fillers));
        list.sort(Comparator
                .comparingInt((String value) -> value.split(" ").length).reversed()
                .thenComparing(Comparator.comparingInt(String::length).reversed()));
        return Collections.unmodifiableList(list);
    }
}
