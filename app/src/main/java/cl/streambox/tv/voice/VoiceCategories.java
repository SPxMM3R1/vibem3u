package cl.streambox.tv.voice;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Categorías de canales (los {@code group} de las listas M3U) y sus alias en español.
 *
 * <p>El parser devuelve el slug canónico en {@link VoiceIntent#category()} cuando la frase es
 * una categoría («pon música» → {@code musica}; «solo canales de música» → {@code musica}).
 * Los slugs son estables y en minúsculas, sin tildes. Las categorías conocidas son:
 * <ul>
 *   <li>{@code musica}, {@code noticias}, {@code noticias nacionales},
 *       {@code noticias internacionales}, {@code deportes}, {@code peliculas} (grupo «Cine»),
 *       {@code series}, {@code documentales}, {@code infantil}, {@code nacionales},
 *       {@code internacional}, {@code adultos}, {@code religion}, {@code cultura},
 *       {@code entretenimiento}, {@code relajacion}, {@code general}.</li>
 * </ul>
 *
 * <p>{@link #lookup(String)} reconoce el slug o cualquiera de sus alias, con o sin artículos y
 * con «canal/canales de» delante: «Cine», «canal de cine», «películas», «Música»,
 * «canales de noticias nacionales» → {@code noticias nacionales}. Las etiquetas de grupo que
 * no están en la tabla se pueden filtrar igual con {@link VoiceChannelIndex#matchCategory}
 * pasando el nombre tal cual (coincidencia por nombre de grupo). El llamador debe excluir los
 * canales de adultos cuando corresponda; esta clase no decide visibilidad.
 */
public final class VoiceCategories {
    private static final List<String> CANONICAL = Collections.unmodifiableList(Arrays.asList(
            "musica", "noticias", "noticias nacionales", "noticias internacionales",
            "deportes", "peliculas", "series", "documentales", "infantil", "nacionales",
            "internacional", "adultos", "religion", "cultura", "entretenimiento",
            "relajacion", "general"));

    private static final Set<String> LEADING_STOPWORDS = Set.of(
            "el", "la", "los", "las", "un", "una", "unos", "unas", "lo",
            "canal", "canales", "de", "del", "al", "a", "en", "por", "para",
            "filtro", "filtros", "categoria", "categorias", "solo", "tipo");

    private static final Map<String, String> ALIASES = new HashMap<>();

    static {
        register("musica", "musica", "musicas", "musical", "musicales", "music");
        register("noticias", "noticias", "noticia", "noticiero", "noticieros", "news",
                "informativo", "informativos", "actualidad", "informacion");
        register("noticias nacionales", "noticias nacionales", "noticias nacional",
                "noticias de chile", "noticias chilenas", "noticieros nacionales",
                "noticieros de chile");
        register("noticias internacionales", "noticias internacionales",
                "noticias internacional", "noticias del mundo", "noticias mundiales",
                "noticias extranjeras", "noticieros internacionales");
        register("deportes", "deportes", "deporte", "deportivo", "deportivos", "deportiva",
                "deportivas", "sports", "sport");
        register("peliculas", "peliculas", "pelicula", "cine", "cines", "pelis", "peli",
                "films", "film", "movies", "movie", "largometrajes", "largometraje", "cinema");
        register("series", "series", "serie", "teleseries", "teleserie", "serial", "seriales",
                "telenovela", "telenovelas");
        register("documentales", "documentales", "documental", "documentaries", "documentary",
                "docu", "docus");
        register("infantil", "infantil", "infantiles", "ninos", "ninas", "nino", "nina", "kids",
                "kid", "para ninos", "para ninas", "dibujos animados", "dibujos", "familia",
                "familias", "familiar", "familiares", "children");
        register("nacionales", "nacionales", "nacional", "tv nacional", "television nacional");
        register("internacional", "internacional", "internacionales", "extranjero",
                "extranjeros", "extranjeras");
        register("adultos", "adultos", "adulto", "adult", "adults", "xxx", "porno", "erotico",
                "erotica", "eroticos", "eroticas", "para adultos", "contenido adulto");
        register("religion", "religion", "religiones", "religioso", "religiosos", "religiosa",
                "religiosas", "cristiano", "cristianos", "cristiana", "cristianas", "catolico",
                "catolicos", "catolica", "catolicas", "evangelico", "evangelicos", "evangelica",
                "evangelicas", "espiritual", "espirituales");
        register("cultura", "cultura", "culturas", "cultural", "culturales");
        register("entretenimiento", "entretenimiento", "entretenimientos", "entretencion",
                "entretenciones", "variedades", "variedad", "espectaculo", "espectaculos");
        register("relajacion", "relajacion", "relajaciones", "relajante", "relajantes", "relax",
                "musica relajante", "descanso");
        register("general", "general", "generales", "generalista", "generalistas");
    }

    private VoiceCategories() {
    }

    /**
     * Devuelve el slug canónico de una categoría o frase de categoría, o {@code null} si no la
     * reconoce. Acepta artículos, «canal/canales de», «filtro» y «solo» delante.
     */
    public static String lookup(String text) {
        String cleaned = VoiceText.stripFillers(text);
        if (cleaned.isEmpty()) return null;
        List<String> tokens = new ArrayList<>(VoiceText.words(cleaned));
        while (!tokens.isEmpty() && LEADING_STOPWORDS.contains(tokens.get(0))) {
            tokens.remove(0);
        }
        if (tokens.isEmpty()) return null;
        return ALIASES.get(String.join(" ", tokens));
    }

    /** Categoría canónica de un {@code group} de la lista, o {@code null} si es un grupo nuevo. */
    public static String forGroup(String group) {
        return lookup(group);
    }

    /** Lista inmutable de slugs canónicos. */
    public static List<String> canonicalCategories() {
        return CANONICAL;
    }

    /**
     * ¿El grupo pertenece a la categoría pedida? «noticias» incluye «noticias nacionales» e
     * «noticias internacionales»; «nacionales» no incluye noticias. Ambos argumentos pueden ser
     * slug o alias.
     */
    public static boolean matchesGroup(String category, String group) {
        String requested = lookup(category);
        if (requested == null) return false;
        String candidate = forGroup(group);
        if (candidate == null) return false;
        return candidate.equals(requested) || candidate.startsWith(requested + " ");
    }

    static boolean matchesCanonical(String requested, String candidate) {
        if (requested == null || candidate == null) return false;
        return candidate.equals(requested) || candidate.startsWith(requested + " ");
    }

    private static void register(String canonical, String... aliases) {
        if (!CANONICAL.contains(canonical)) {
            throw new IllegalStateException("Categoría desconocida: " + canonical);
        }
        for (String alias : aliases) {
            String key = VoiceText.normalize(alias);
            if (key.isEmpty()) continue;
            String previous = ALIASES.put(key, canonical);
            if (previous != null && !previous.equals(canonical)) {
                throw new IllegalStateException("Alias de categoría duplicado: " + key);
            }
        }
    }
}
