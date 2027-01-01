package cl.streambox.tv.voice;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Géneros y tipos de contenido para las preguntas de guía («¿qué películas de acción hay?»).
 *
 * <p>Los slugs canónicos son los mismos que usa {@code cl.streambox.tv.EpgCategories}
 * ({@code action}, {@code sports}, {@code science_fiction}, {@code family}, {@code news},
 * {@code thriller}, {@code horror}…), de modo que el llamador puede pasar
 * {@code intent.genre()} directo a {@code EpgCategories.Query.of(tipo, genero)}. Los tipos no
 * van en {@code genre}: una película se marca con {@code filmsOnly} (tipo {@code movie}) y una
 * serie con {@code seriesOnly} (tipo {@code series}). «infantil»/«familia» → {@code family};
 * «deportes» → {@code sports}; «fútbol» → {@code football} (subgénero de deportes en
 * {@code EpgCategories}); «suspenso» → {@code thriller}; «terror» → {@code horror}.
 *
 * <p>{@code religion} y {@code war} son slugs propios que hoy no existen en
 * {@code EpgCategories}; el resto coincide. Si llega un género desconocido no se inventa:
 * {@link VoiceCommandParser} deja {@code genre} en {@code null} (la consulta queda como
 * «todas» o «todas las películas/series»).
 *
 * <p>Las etiquetas se reconocen por palabras completas y sin distinguir tildes ni mayúsculas.
 * {@link #findIn(String)} busca en cualquier parte de la frase y, si hay varios géneros, gana
 * el que aparece primero en el texto; a igual posición, la etiqueta más larga («ciencia
 * ficción» gana a «ciencia»; «fútbol americano» gana a «fútbol»).
 */
public final class VoiceGenres {
    private static final List<String> CANONICAL = Collections.unmodifiableList(Arrays.asList(
            "action", "adult", "adventure", "american_football", "animation", "anime", "arts",
            "baseball", "basketball", "biography", "boxing", "business", "comedy", "cooking",
            "crime", "culture", "cycling", "dance", "documentary", "drama", "educational",
            "entertainment", "esports", "family", "fantasy", "fashion", "football",
            "game_show", "gaming", "health", "history", "hockey", "holiday", "home", "horror",
            "literature", "martial_arts", "motorsport", "music", "mystery", "nature", "news",
            "politics", "reality", "religion", "romance", "rugby", "science",
            "science_fiction", "sports", "talk", "technology", "tennis", "thriller", "travel",
            "volleyball", "war", "western"));

    /** alias normalizado → slug canónico; el orden de inserción no importa. */
    private static final Map<String, String> ALIASES = new HashMap<>();
    /** fila de alias: slug canónico → alias, para construir el índice por primera palabra. */
    private static final Map<String, List<String>> CANONICAL_ALIASES = new LinkedHashMap<>();
    /** alias → palabras, ordenados para buscar primero las etiquetas más largas. */
    private static final List<Alias> PHRASES;

    static {
        // Texto / películas y series (los tipos movie/series van aparte en VoiceIntent).
        register("action", "accion", "action");
        register("adventure", "aventura", "aventuras", "adventure", "adventures");
        register("animation", "animacion", "animaciones", "animation", "animations",
                "animated", "animado", "animada", "animados", "animadas", "dibujos animados",
                "dibujos", "cartoon", "cartoons");
        register("anime", "anime", "animes");
        register("arts", "arte", "artes", "art", "arts");
        register("biography", "biografia", "biografias", "biography", "biographies",
                "biografico", "biografica", "biopic", "biopics");
        register("business", "negocios", "negocio", "business", "finanzas", "economia",
                "economy", "economico", "economica", "economic", "financial", "finance");
        register("comedy", "comedia", "comedias", "comedy", "comedies", "sitcom", "sitcoms",
                "humor");
        register("cooking", "cocina", "cocinar", "cooking", "cookery", "gastronomia",
                "gastronomico", "gastronomica", "gastronomy", "food", "foods", "comida",
                "comidas", "recetas", "receta", "recipes", "culinario", "culinaria");
        register("crime", "crimen", "crimenes", "crime", "crimes", "policial", "policiales",
                "policiaco", "policiaca", "policiacos", "policiacas", "detective", "detectives",
                "true crime", "film noir", "noir", "criminal", "criminales");
        register("culture", "cultura", "culturas", "culture", "cultures", "cultural",
                "culturales");
        register("dance", "baile", "bailes", "danza", "danzas", "dance", "dancing", "ballet");
        register("documentary", "documental", "documentales", "documentary", "documentaries",
                "documentaire", "documentaires", "docu", "docus");
        register("drama", "drama", "dramas", "dramatico", "dramatica", "dramaticos",
                "dramaticas", "dramatic");
        register("educational", "educativo", "educativa", "educativos", "educativas",
                "educational", "education", "educacion", "didactico", "didactica", "didacticos",
                "didacticas", "aprendizaje");
        register("entertainment", "entretenimiento", "entretenimientos", "entertainment",
                "variedad", "variedades", "variety", "espectaculo", "espectaculos", "show",
                "shows");
        register("family", "infantil", "infantiles", "familia", "familias", "familiar",
                "familiares", "children", "child", "kids", "kid", "family", "families", "nino",
                "nina", "ninos", "ninas", "para ninos", "para ninas");
        register("fantasy", "fantasia", "fantasias", "fantasy", "fantasies", "fantastico",
                "fantastica", "fantasticos", "fantasticas");
        register("fashion", "moda", "modas", "fashion");
        register("health", "salud", "health", "medicina", "medicine", "medical", "medico",
                "medica", "medicos", "medicas", "bienestar", "fitness", "ejercicio");
        register("history", "historia", "history", "historico", "historica", "historicos",
                "historicas", "historical");
        register("holiday", "fiestas", "fiesta", "holiday", "holidays", "navidad", "christmas");
        register("home", "hogar", "home", "decoracion", "decoration", "bricolaje", "diy");
        register("horror", "terror", "terrorifico", "terrorifica", "horror", "horrors");
        register("literature", "literatura", "literaturas", "literature", "books", "book",
                "libro", "libros", "literario", "literaria");
        register("martial_arts", "artes marciales", "arte marcial", "martial arts",
                "martial art");
        register("music", "musica", "musicas", "music", "musical", "musicales", "concierto",
                "conciertos", "concerto", "concertos", "rock", "pop", "jazz", "opera", "operas");
        register("mystery", "misterio", "misterios", "mystery", "mysteries");
        register("nature", "naturaleza", "nature", "natural", "naturales", "animales",
                "animals", "animal", "medio ambiente", "environment", "ecologia", "ecology",
                "pets", "mascotas", "fauna", "flora");
        register("news", "noticias", "noticia", "noticiero", "noticieros", "news", "newscast",
                "newscasts", "journal", "journals", "newsmagazine", "newsmagazines",
                "public affairs", "actualidad", "informativo", "informativos");
        register("politics", "politica", "politicas", "politics", "political", "politico",
                "politicos");
        register("reality", "reality", "reality show", "reality shows", "competition reality",
                "reality competitivo", "reality competitiva");
        register("religion", "religion", "religiones", "religioso", "religiosos", "religiosa",
                "religiosas", "cristiano", "cristianos", "cristiana", "cristianas", "catolico",
                "catolicos", "catolica", "catolicas", "evangelico", "evangelicos", "evangelica",
                "evangelicas", "espiritual", "espirituales");
        register("romance", "romance", "romances", "romantica", "romanticas", "romantico",
                "romanticos", "romantic");
        register("science", "ciencia", "ciencias", "science", "sciences", "cientifico",
                "cientifica", "cientificos", "cientificas", "scientific");
        register("science_fiction", "ciencia ficcion", "c ficcion", "sci fi", "scifi",
                "science fiction", "ficcion cientifica");
        register("sports", "deporte", "deportes", "sport", "sports");
        register("talk", "talk", "talk show", "talk shows", "entrevista", "entrevistas",
                "interview", "interviews", "debate", "debates", "debat", "tertulia", "tertulias",
                "charla", "charlas");
        register("technology", "tecnologia", "technology", "technologies", "computacion",
                "computadora", "computadoras", "computers", "computer", "informatica",
                "computing", "tech");
        register("thriller", "suspenso", "suspense", "thriller", "thrillers");
        register("travel", "viajes", "viaje", "travel", "travels", "tourism", "turismo",
                "tourist", "travel tourism", "turistico", "turistica");
        register("war", "guerra", "guerras", "belico", "belica", "belicos", "belicas",
                "segunda guerra mundial");
        register("western", "western", "westerns", "oeste", "del oeste", "vaquero", "vaqueros");
        register("adult", "adultos", "adulto", "adult", "adults", "adults only", "erotico",
                "erotica", "eroticos", "eroticas", "erotic", "porno", "xxx");
        register("game_show", "game show", "game shows", "concurso", "concursos", "quiz show",
                "quiz shows", "programa de concurso");
        register("gaming", "gaming", "videojuegos", "videojuego", "videogames", "videogame");
        register("holiday", "vacaciones");
        // Subgéneros deportivos: en EpgCategories son etiquetas propias y estrechan sports.
        register("american_football", "futbol americano", "football americano",
                "american football", "nfl", "futbol americano profesional");
        register("baseball", "beisbol", "baseball", "mlb", "major league baseball");
        register("basketball", "baloncesto", "basquetbol", "basquet", "basketball", "nba");
        register("boxing", "boxeo", "boxing");
        register("cycling", "ciclismo", "cycling");
        register("esports", "esports", "e sports", "videojuegos competitivos");
        register("football", "futbol", "soccer", "futbol chileno", "futbol argentino",
                "futbol mexicano", "futbol espanol", "uefa", "fifa", "champions league",
                "liga de campeones", "copa libertadores", "copa sudamericana");
        register("hockey", "hockey");
        register("motorsport", "formula 1", "formula uno", "f1", "motorsport", "motociclismo",
                "moto gp", "motogp");
        register("rugby", "rugby");
        register("tennis", "tenis", "tennis", "atp", "wta");
        register("volleyball", "voleibol", "volleyball", "voley");

        List<Alias> phrases = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : CANONICAL_ALIASES.entrySet()) {
            for (String alias : entry.getValue()) {
                phrases.add(new Alias(alias.split(" "), entry.getKey()));
            }
        }
        // Primero las etiquetas con más palabras (y a igual largo, las más largas en letras).
        phrases.sort((left, right) -> {
            int byWords = Integer.compare(right.words.length, left.words.length);
            if (byWords != 0) return byWords;
            return Integer.compare(right.key.length(), left.key.length());
        });
        PHRASES = Collections.unmodifiableList(phrases);
    }

    private VoiceGenres() {
    }

    /**
     * Género canónico de una frase completa o de un fragmento («Acción» → {@code action},
     * «películas de acción» → {@code action}, «deportes» → {@code sports},
     * «ciencia ficción» → {@code science_fiction}). Devuelve {@code null} si no reconoce
     * ninguno.
     */
    public static String lookup(String text) {
        return findIn(text);
    }

    /**
     * Busca un género/etiqueta conocida en cualquier parte del texto normalizado. Si hay varios,
     * gana el que aparece antes; a igual posición, la etiqueta más larga. Nunca inventa un slug.
     */
    public static String findIn(String text) {
        String cleaned = VoiceText.stripFillers(text);
        if (cleaned.isEmpty()) return null;
        List<String> tokens = VoiceText.words(cleaned);
        if (tokens.isEmpty()) return null;
        String best = null;
        int bestStart = Integer.MAX_VALUE;
        int bestLength = 0;
        for (Alias alias : PHRASES) {
            int found = findPhrase(tokens, alias.words);
            if (found < 0) continue;
            int length = alias.words.length;
            if (found < bestStart || (found == bestStart && length > bestLength)) {
                best = alias.canonical;
                bestStart = found;
                bestLength = length;
            }
        }
        return best;
    }

    /** Lista inmutable de slugs canónicos. */
    public static List<String> canonicalGenres() {
        return CANONICAL;
    }

    private static int findPhrase(List<String> tokens, String[] phrase) {
        int limit = tokens.size() - phrase.length;
        for (int start = 0; start <= limit; start++) {
            boolean match = true;
            for (int offset = 0; offset < phrase.length; offset++) {
                if (!tokens.get(start + offset).equals(phrase[offset])) {
                    match = false;
                    break;
                }
            }
            if (match) return start;
        }
        return -1;
    }

    private static void register(String canonical, String... aliases) {
        if (!CANONICAL.contains(canonical)) {
            throw new IllegalStateException("Género desconocido: " + canonical);
        }
        List<String> list = CANONICAL_ALIASES.computeIfAbsent(canonical, key -> new ArrayList<>());
        for (String alias : aliases) {
            String key = VoiceText.normalize(alias);
            if (key.isEmpty()) continue;
            String previous = ALIASES.put(key, canonical);
            if (previous != null && !previous.equals(canonical)) {
                throw new IllegalStateException("Alias de género duplicado: " + key);
            }
            if (!list.contains(key)) list.add(key);
        }
    }

    private static final class Alias {
        final String[] words;
        final String key;
        final String canonical;

        Alias(String[] words, String canonical) {
            this.words = words;
            this.key = String.join(" ", words);
            this.canonical = canonical;
        }
    }
}
