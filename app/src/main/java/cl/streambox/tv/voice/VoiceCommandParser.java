package cl.streambox.tv.voice;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Interpreta el texto en español que devuelve TinyASR y lo convierte en un {@link VoiceIntent}.
 *
 * <p>Es lógica pura: no habla con Android, red, catálogo, reproductor, EPG ni modelos. No
 * ejecuta nada; solo clasifica. El llamador decide qué hacer con cada {@link VoiceIntent.Action}
 * y resuelve canales con {@link VoiceChannelIndex}, categorías con {@link VoiceCategories} y
 * géneros con {@link VoiceGenres} (cuyos slugs coinciden con {@code EpgCategories}).
 *
 * <h2>Cómo interpreta</h2>
 * <ul>
 *   <li>Normaliza sin tildes, mayúsculas ni puntuación y tolera texto sin «¿»/«?» y
 *       muletillas. Ante la duda devuelve {@code UNKNOWN}; una frase que empieza con «no»
 *       también queda {@code UNKNOWN} (no se intenta adivinar la negación).</li>
 *   <li>Primero detecta preguntas de guía ({@link VoiceText#isGuideQuestion(String)}); si la
 *       frase es de EPG se devuelve EPG_NOW, EPG_CHANNEL o EPG_GENRE con la ventana, y no se
 *       intenta ejecutar un zapeo. Después revisa, en este orden: filtros «todos»,
 *       siguiente/anterior, volumen, fuentes, ajustes, subtítulos, guía, filtros por
 *       categoría y zapeo. Un «abre las opciones de subtítulos» es ajustes, no subtítulos;
 *       un «abre las fuentes» es fuentes.</li>
 *   <li>«pon música» es zapeo por categoría: {@code ZAP_CHANNEL}, {@code category="musica"},
 *       {@code query="musica"}, sin número. «pon TVN» es zapeo por nombre: {@code category=null},
 *       {@code query="tvn"}. «canal 104» es zapeo numérico: {@code channelNumber=104},
 *       {@code query="canal 104"}. «pon el trece» es {@code channelNumber=13},
 *       {@code query="13"} (sin «canal»). Ver el contrato en {@link VoiceIntent} y
 *       {@link VoiceChannelIndex#resolve(VoiceIntent)}. El singular «canal de música» y
 *       «pon noticias» son zapeo por categoría; el plural «canales de música» y
 *       «muéstrame noticias» son {@code FILTER_CATEGORY}.</li>
 *   <li>«pon Canal 13» (con la palabra «canal») deja {@code channelNumber=13} y
 *       {@code query="canal 13"}: {@link VoiceChannelIndex#search(String)} prefiere un canal
 *       llamado exactamente «Canal 13» y, si no existe, el número 13; para forzar el número,
 *       {@link VoiceChannelIndex#matchNumber(int)}. «canal 1» nunca elige «Canal 10».</li>
 *   <li>Acepta formas habituales del ASR: «ponme»/«poneme», «pongas», «sintonízame»,
 *       «cámbiame al…», «me pones…», «a ver ESPN», «quiero ESPN», «oye TVN», «por favor…».
 *       «a ver» + pregunta sigue siendo pregunta de guía.</li>
 * </ul>
 *
 * <h2>EPG: qué se extrae y qué ventana queda</h2>
 * <ul>
 *   <li>Género: {@link VoiceGenres#findIn(String)} sobre la parte de contenido; los slugs son
 *       los de {@code EpgCategories} ({@code action}, {@code sports}, {@code news},
 *       {@code science_fiction}, {@code family}…). «películas»/«cine» marcan
 *       {@code filmsOnly}; «series»/«telenovelas» marcan {@code seriesOnly}.</li>
 *   <li>Canal: lo que sigue al último «en» que no sea una frase de tiempo ni «en vivo»
 *       («en TVN», «en HBO», «en el canal 5», «en ESPN 2»). En EPG_CHANNEL viaja en
 *       {@code query}/{@code channelNumber}; en EPG_GENRE es el filtro de canal opcional.</li>
 *   <li>Ventana: por defecto, las próximas 3 horas incluyendo lo que está al aire
 *       ({@code later=false, seconds=-1, hours=3}); con «ahora»/«en este momento» solo lo que
 *       está al aire ({@code hours=0}); con «después»/«luego»/«más tarde» se salta el programa
 *       actual ({@code later=true, hours=3}); «en 2 horas» fija {@code seconds=7200} y
 *       {@code later=true}; «en las próximas 2 horas» fija {@code hours=2}. «esta noche» o
 *       «en la tarde» se ignoran (no se modela la hora del día). Ver {@link VoiceIntent}.</li>
 * </ul>
 *
 * <h2>Ejemplos</h2>
 * <pre>
 * «pon TVN»                      → ZAP_CHANNEL query="tvn"
 * «ponme ESPN 2»                 → ZAP_CHANNEL query="espn 2"
 * «canal ciento cuatro»          → ZAP_CHANNEL channelNumber=104 query="canal 104"
 * «sintoniza NatGeo»             → ZAP_CHANNEL query="natgeo"
 * «pon música»                   → ZAP_CHANNEL category="musica" query="musica"
 * «canal siguiente»              → CHANNEL_NEXT
 * «sube el volumen»              → VOLUME_UP
 * «silencia» / «quita el sonido» → VOLUME_MUTE
 * «abre la guía» / «cierra la guía» → GUIDE_OPEN / GUIDE_CLOSE
 * «activa los subtítulos»        → SUBTITLES_ON
 * «abre opciones»                → SETTINGS_OPEN
 * «abre las fuentes»             → SOURCES_OPEN
 * «solo canales de música»       → FILTER_CATEGORY category="musica"
 * «vuelve a todos»               → FILTER_ALL
 * «¿qué películas de acción hay?» → EPG_GENRE genre="action", filmsOnly=true,
 *                                    query=null, later=false, seconds=-1, hours=3
 * «¿qué deportes hay ahora?»     → EPG_GENRE genre="sports", hours=0
 * «¿qué dan ahora en TVN?»       → EPG_CHANNEL query="tvn", hours=0
 * «¿qué dan después en HBO?»     → EPG_CHANNEL query="hbo", later=true, hours=3
 * «¿qué hay ahora?»              → EPG_NOW hours=0
 * «¿qué películas hay?»          → EPG_GENRE filmsOnly=true, hours=3
 * </pre>
 *
 * <p>Limitaciones deliberadas: una sola orden por frase (si hay varias, gana la primera regla
 * del orden anterior); no hay negación («no pongas TVN» → UNKNOWN, no se invierte); no se
 * reconocen categorías/géneros fuera de las tablas; los canales de adultos los excluye el
 * llamador antes de pasarlos al índice; no se resuelven nombres de canal aquí.
 */
public final class VoiceCommandParser {
    private static final Set<String> ARTICLES = Set.of(
            "el", "la", "los", "las", "un", "una", "unos", "unas", "lo");
    private static final Set<String> CONNECTORS = Set.of("a", "al", "en", "por", "de", "del");
    private static final Set<String> NUMBER_NOISE = Set.of(
            "el", "la", "los", "las", "lo", "al", "a", "en", "del", "de", "por", "numero", "n");
    private static final Set<String> NEGATIONS = Set.of("no", "nunca", "tampoco", "jamas");

    /** Palabras que cierran un panel; si aparecen con fuentes/ajustes/guía, no se abre nada. */
    private static final Set<String> CLOSE_WORDS = Set.of(
            "cierra", "cerrar", "cierre", "cierren", "cierrame", "cierrale", "cierro",
            "cierras", "cerramos", "cierran",
            "quita", "quitar", "quitalo", "quitala", "quitalos", "quitalas", "quiten",
            "quitenle", "oculta", "ocultar", "ocultalo", "ocultala", "ocultalos", "ocultalas",
            "oculto", "ocultas", "ocultamos", "ocultan",
            "saca", "sacar", "sacalo", "sacala", "sacalos", "sacalas", "saco", "sacas",
            "sacamos", "sacan", "apaga", "apagar",
            "apagalo", "apagala", "apagados", "apagadas", "apagado", "apagada",
            "sal", "salir", "sale", "salgan", "fuera", "desactiva", "desactivar", "off", "sin");
    private static final Set<String> OPEN_WORDS = Set.of(
            "abre", "abrir", "abreme", "abran", "abrele", "muestra", "mostrar", "muestrame",
            "muestralo", "muestrala", "pon", "ponme", "poner", "ponlo", "ponla", "ver", "ve",
            "dame", "entra", "entrar", "entrale", "cambia", "cambiar", "elige", "selecciona",
            "seleccionar", "activa", "activar", "ensena", "ensename", "prende", "prender",
            "enciende", "encender");

    // --- Volumen -------------------------------------------------------------------------
    private static final Set<String> MUTE_VERBS = Set.of(
            "quita", "quitar", "quitalo", "quitala", "quitalos", "quitalas", "quiten",
            "quitenle", "quito", "quitas", "quitamos", "quitan",
            "apaga", "apagar", "apagalo", "apagala", "apagalos", "apagalas", "apaguen",
            "apago", "apagas", "apagamos", "apagan",
            "corta", "cortar", "corten", "corto", "cortas", "cortamos", "cortan",
            "silencia", "silenciar", "silenciame", "silencien");
    private static final Set<String> UP_VERBS = Set.of(
            "sube", "subir", "subele", "suban", "subanle", "subame", "aumenta",
            "aumentar", "aumentale", "aumenten", "aumentame", "alza", "alzar", "alzale",
            "alcen", "subo", "subes", "subimos", "suben", "aumento", "aumentas",
            "aumentamos", "aumentan", "alzo", "alzas", "alzamos", "alzan");
    private static final Set<String> DOWN_VERBS = Set.of(
            "baja", "bajar", "bajale", "bajame", "bajan", "bajenle", "bajen", "bajo",
            "bajamos", "disminuye", "disminuir", "disminuyele", "disminuyan", "disminuyo",
            "disminuyes", "disminuimos", "disminuyen", "reduce", "reducir", "reducele",
            "reduzcan", "reduzco", "reduces", "reducimos", "reducen");
    private static final Set<String> HIGH_WORDS = Set.of(
            "alto", "alta", "altos", "altas", "fuerte", "fuertes", "maximo", "maxima",
            "maximos", "maximas");
    private static final Set<String> LOW_WORDS = Set.of(
            "bajo", "baja", "bajos", "bajas", "suave", "suaves", "minimo", "minima",
            "minimos", "minimas");

    // --- Subtítulos ----------------------------------------------------------------------
    private static final Set<String> SUBTITLE_OFF = Set.of(
            "desactiva", "desactivar", "desactivame", "desactiven", "desactivado",
            "desactivada", "desactivados", "desactivadas", "desactivalos", "desactivalas",
            "quita", "quitar", "quitalo", "quitala", "quitalos", "quitalas", "apaga", "apagar",
            "apagalos", "apagalas", "apaguen", "off", "sin", "oculta", "ocultar", "ocultalos",
            "ocultalas", "saca", "sacar", "deshabilita", "deshabilitar", "fuera");
    private static final Set<String> SUBTITLE_ON = Set.of(
            "activa", "activar", "activame", "activen", "activado", "activada", "activados",
            "activadas", "activalos", "activalas", "pon", "ponme", "poner", "ponlo", "ponla",
            "ponlos", "ponlas", "on", "enciende", "encender", "prende", "prender", "muestra",
            "mostrar", "muestralos", "muestralas", "ensena", "ensename", "habilita",
            "habilitar", "con");

    // --- Filtros -------------------------------------------------------------------------
    private static final Pattern FILTER_ALL = Pattern.compile(
            "(?:(?:vuelve|volver|vuelva|vuelvan|regresa|regresar|regrese|regresan|regresen)"
                    + "\\s+a\\s+(?:todos|todas)(?:\\s+(?:los|las)\\s+(?:canales|categorias))?"
                    + "|(?:ver|ve|muestrame|muestra|mostrar|ensename|ensena|pon|ponme|poner)"
                    + "\\s+(?:todos|todas)(?:\\s+(?:los|las)\\s+(?:canales|categorias))?"
                    + "|(?:todos|todas)(?:\\s+(?:los|las)\\s+(?:canales|categorias))?"
                    + "|.*\\b(?:quita|quitar|quitalo|quitala|quitalos|quitalas|saca|sacar|"
                    + "elimina|eliminar|borra|borrar|limpia|limpiar|restablece|restablecer|"
                    + "resetear|resetea)\\b.*\\b(?:filtro|filtros)\\b.*"
                    + "|(?:sin|ningun|ninguna)\\s+filtros?)");
    private static final Set<String> FILTER_VERBS = Set.of(
            "filtra", "filtrar", "filtro", "filtros", "filtremos", "filtren");
    private static final Set<String> FILTER_SCAFFOLD = Set.of(
            "por", "a", "al", "de", "del", "en", "para", "los", "las", "el", "la", "un", "una",
            "canal", "canales");
    private static final Set<String> MUESTRA_VERBS = Set.of(
            "muestrame", "muestra", "mostrar", "muestras", "muestre", "muestren", "ensename",
            "ensena", "ensenar");
    private static final Set<String> VER_VERBS = Set.of("ver", "ve", "mira", "miren");

    // --- Zapeo ---------------------------------------------------------------------------
    private static final Set<String> ZAP_VERBS = Set.of(
            "pon", "ponme", "poneme", "poner", "ponerme", "ponerte", "ponernos", "ponlo",
            "ponla", "ponlos", "ponlas", "ponnos", "pones", "pone", "pongo", "ponemos", "ponen",
            "ponga", "pongas", "pongamos", "pongan", "pongame", "pongale",
            "sintoniza", "sintonizar", "sintonizame", "sintonizarme", "sintonizo", "sintonizas",
            "sintonice", "sintonices",
            "zapea", "zapear", "zapeame", "zapeas", "zapee", "zapees",
            "cambia", "cambiar", "cambiame", "cambiarme", "cambiate", "cambio", "cambias",
            "cambie", "cambies", "cambiamos", "cambien", "cambienme",
            "pasa", "pasar", "pasame", "pasarme", "pasas", "pase", "pases", "pasen", "pasenme",
            "muestra", "muestrame", "mostrar", "mostrarme", "muestras", "muestre", "muestres",
            "muestren",
            "ensena", "ensename", "ensenar", "ensenas", "ensene",
            "enciende", "encender", "enciendeme", "enciendas", "encienda", "enciendan",
            "prende", "prender", "prendeme", "prendas", "prenda", "prendan",
            "ve", "ver", "veas", "vea", "veamos", "vean", "mira", "miren",
            "dale", "denme", "dame", "den", "denle");
    private static final Set<String> NAV_NEXT = Set.of(
            "siguiente", "siguiente canal", "canal siguiente", "proximo", "proximo canal",
            "canal proximo", "pasa al siguiente", "pasa al siguiente canal",
            "pasa al canal siguiente", "pasa al proximo", "pasa al proximo canal",
            "pasa al canal proximo", "cambia al siguiente", "cambia al siguiente canal",
            "cambia al canal siguiente", "cambia al proximo", "cambia al proximo canal",
            "cambia al canal proximo", "cambiate al siguiente", "ve al siguiente",
            "ve al siguiente canal", "ve al proximo", "vamos al siguiente",
            "vamos al siguiente canal", "vamos al proximo", "pon el siguiente",
            "pon el siguiente canal", "pon el canal siguiente", "ponme el siguiente",
            "ponme el siguiente canal", "ponme el canal siguiente", "pon el proximo",
            "pon el proximo canal", "pon el canal proximo", "ponme el proximo",
            "ponme el proximo canal", "ponme el canal proximo", "pasar al siguiente",
            "pasar al siguiente canal", "cambiar al siguiente", "sube de canal",
            "sube un canal", "canal para arriba");
    private static final Set<String> NAV_PREVIOUS = Set.of(
            "anterior", "anterior canal", "canal anterior", "previo", "previo canal",
            "canal previo", "pasa al anterior", "pasa al anterior canal",
            "pasa al canal anterior", "pasa al previo", "cambia al anterior",
            "cambia al anterior canal", "cambia al canal anterior", "cambia al previo",
            "cambiate al anterior", "ve al anterior", "vamos al anterior",
            "vamos al anterior canal", "pon el anterior", "pon el anterior canal",
            "pon el canal anterior", "ponme el anterior", "ponme el anterior canal",
            "ponme el canal anterior", "pasar al anterior", "pasar al anterior canal",
            "cambiar al anterior", "regresa al anterior", "regresa al anterior canal",
            "regresa al canal anterior", "vuelve al anterior", "vuelve al anterior canal",
            "vuelve al canal anterior", "baja de canal", "baja un canal",
            "canal para abajo");
    private static final List<String> REQUEST_PREFIXES = List.of(
            "por favor", "porfa", "porfavor", "oye", "oiga", "hola", "disculpa", "disculpe",
            "perdona", "perdone", "a ver", "me gustaria", "me puedes", "me podrias",
            "me podes", "puedes", "podrias", "podes", "me ayudas", "ayudame", "necesito",
            "quiero", "queremos", "queria", "quisiera", "dime", "decime", "yo");
    private static final Set<String> FALLBACK_BLOCKED = Set.of(
            "que", "cual", "cuales", "quien", "quienes", "donde", "cuando", "como", "cuanto",
            "cuanta", "cuantos", "cuantas", "porque", "si", "no", "nunca", "tampoco",
            "abre", "abrir", "cierra", "cerrar", "sube", "subir", "baja", "bajar", "silencia",
            "silencio", "silenciar", "activa", "activar", "desactiva", "desactivar", "quita",
            "quitar", "apaga", "apagar", "enciende", "encender", "prende", "prender", "filtra",
            "filtrar", "vuelve", "volver", "regresa", "regresar", "cambia", "cambiar", "pasa",
            "pasar", "sintoniza", "sintonizar", "muestra", "muestrame", "mostrar", "ensena",
            "ensename", "pon", "ponme", "poner", "ver", "ve", "vamos", "mira", "busca",
            "buscar", "gusta", "gustaria", "hora", "horas", "dia", "dias", "clima", "tiempo",
            "algo", "nada");

    // --- EPG -----------------------------------------------------------------------------
    private static final Pattern WINDOW = Pattern.compile(
            "(?:^|\\s)(?:(?:en|durante|para)\\s+)?(?:(?:las|la|los)\\s+)?"
                    + "(?:proximas?|siguientes?)\\s+(?:(?<n>[a-z0-9]+)\\s+)?"
                    + "(?<unit>horas?|hrs|hs|h|minutos?|mins?|min)\\b");
    private static final Pattern MEDIA_HORA = Pattern.compile(
            "(?:^|\\s)(?:dentro\\s+de|en)\\s+media\\s+hora\\b");
    private static final Pattern HORA_Y_MEDIA = Pattern.compile(
            "(?:^|\\s)(?:dentro\\s+de|en)\\s+hora\\s+y\\s+media\\b");
    private static final Pattern OFFSET = Pattern.compile(
            "(?:^|\\s)(?:dentro\\s+de|en)\\s+(?:(?<n>[a-z0-9]+)\\s+)?"
                    + "(?<unit>horas?|hrs|hs|h|minutos?|mins?|min)\\b");
    private static final Pattern NOW = Pattern.compile(
            "(?:^|\\s)(?:ahora(?:\\s+mismo)?|en\\s+este\\s+momento|en\\s+este\\s+instante"
                    + "|actualmente|justo\\s+ahora)(?=\\s|$)");
    private static final Pattern LATER = Pattern.compile(
            "(?:^|\\s)(?:despues(?:\\s+de)?|luego|mas\\s+tarde|a\\s+continuacion"
                    + "|proximamente|en\\s+seguida|enseguida|mas\\s+adelante|pronto)(?=\\s|$)");
    private static final Pattern TIME_OF_DAY = Pattern.compile(
            "(?:^|\\s)(?:esta\\s+noche|en\\s+la\\s+noche|esta\\s+tarde|en\\s+la\\s+tarde"
                    + "|esta\\s+manana|en\\s+la\\s+manana|esta\\s+madrugada|en\\s+la\\s+madrugada"
                    + "|esta\\s+semana|este\\s+fin\\s+de\\s+semana|hoy)(?=\\s|$)");
    private static final Pattern LIVE = Pattern.compile(
            "(?:^|\\s)(?:en\\s+vivo|en\\s+directo)(?=\\s|$)");

    private static final Set<String> IGNORED_CHANNELS = Set.of(
            "tele", "television", "tv", "vivo", "directo", "aire", "antena", "general",
            "nada", "momento", "este momento", "la actualidad", "actualidad", "noche", "tarde",
            "manana", "hoy", "guia", "programacion", "parrilla");
    private static final Set<String> FILM_WORDS = Set.of(
            "pelicula", "peliculas", "peli", "pelis", "film", "films", "filme", "filmes", "cine",
            "cines", "movie", "movies", "largometraje", "largometrajes", "cinema");
    private static final Set<String> SERIES_WORDS = Set.of(
            "serie", "series", "teleserie", "teleseries", "telenovela", "telenovelas");

    private VoiceCommandParser() {
    }

    /** Interpreta una locución reconocida. Nunca devuelve {@code null}; ante duda, UNKNOWN. */
    public static VoiceIntent parse(String recognizedText) {
        String normalized = VoiceText.normalize(recognizedText);
        if (normalized.isEmpty()) return VoiceIntent.unknown();
        String cleaned = VoiceText.stripFillers(normalized);
        if (cleaned.isEmpty()) return VoiceIntent.unknown();
        cleaned = fixAsrQuestion(cleaned);
        List<String> first = VoiceText.words(cleaned);
        if (!first.isEmpty() && NEGATIONS.contains(first.get(0))) return VoiceIntent.unknown();
        if (VoiceText.isGuideQuestion(cleaned)) return parseEpg(cleaned);
        VoiceIntent command = parseNonEpg(cleaned);
        if (command != null) return command;
        if (startsWithRequestPrefix(normalized)
                && !first.isEmpty() && !FALLBACK_BLOCKED.contains(first.get(0))) {
            return resolveChannelReference(cleaned);
        }
        return VoiceIntent.unknown();
    }

    /**
     * El ASR suele unir «que dan» en «quedan» («Quedan ahora en TVN»). Solo se corrige al
     * inicio y cuando sigue un contexto de guía claro; así no se toca el verbo «quedan» en
     * otras frases.
     */
    private static String fixAsrQuestion(String cleaned) {
        if (!cleaned.startsWith("quedan")) return cleaned;
        String rest = cleaned.substring("quedan".length()).trim();
        if (!rest.isEmpty() && (rest.startsWith("ahora") || rest.startsWith("hoy")
                || rest.startsWith("en ") || rest.startsWith("despues")
                || rest.startsWith("luego") || rest.startsWith("esta "))) {
            return "que dan " + rest;
        }
        return cleaned;
    }

    // ---------------------------------------------------------------------------------------
    // Comandos que no son EPG
    // ---------------------------------------------------------------------------------------

    private static VoiceIntent parseNonEpg(String cleaned) {
        VoiceIntent result;
        result = parseFilterAll(cleaned);
        if (result != null) return result;
        result = parseChannelNav(cleaned);
        if (result != null) return result;
        result = parseVolume(cleaned);
        if (result != null) return result;
        result = parseSources(cleaned);
        if (result != null) return result;
        result = parseSettings(cleaned);
        if (result != null) return result;
        result = parseSubtitles(cleaned);
        if (result != null) return result;
        result = parseGuide(cleaned);
        if (result != null) return result;
        result = parseFilterCategory(cleaned);
        if (result != null) return result;
        return parseZap(cleaned);
    }

    private static VoiceIntent parseFilterAll(String cleaned) {
        if (FILTER_ALL.matcher(cleaned).matches()) return VoiceIntent.filterAll();
        return null;
    }

    private static VoiceIntent parseChannelNav(String cleaned) {
        List<String> tokens = stripLeading(VoiceText.words(cleaned), ARTICLES);
        String phrase = VoiceText.join(tokens);
        if (NAV_NEXT.contains(phrase)) return VoiceIntent.simple(VoiceIntent.Action.CHANNEL_NEXT);
        if (NAV_PREVIOUS.contains(phrase)) {
            return VoiceIntent.simple(VoiceIntent.Action.CHANNEL_PREVIOUS);
        }
        return null;
    }

    private static VoiceIntent parseVolume(String cleaned) {
        List<String> tokens = VoiceText.words(cleaned);
        boolean disablesMute = VoiceText.containsAny(tokens, "quita", "quitar", "quitalo",
                "quitala", "quitale", "quitarle", "quitame", "quitenle", "desactiva",
                "desactivar", "apaga", "apagar", "saca", "sacar", "sin");
        if (disablesMute && (tokens.contains("silencio") || tokens.contains("silencios"))) {
            // «quita el silencio» sería quitar el mute; no hay acción para eso y no se adivina.
            return VoiceIntent.unknown();
        }
        if (containsAnyPrefix(tokens, "silenci", "mute")) {
            return VoiceIntent.simple(VoiceIntent.Action.VOLUME_MUTE);
        }
        boolean audio = VoiceText.containsAny(tokens, "volumen", "volumenes", "sonido", "sonidos",
                "audio");
        if (!audio) return null;
        if (VoiceText.containsAny(tokens, "sin")) {
            return VoiceIntent.simple(VoiceIntent.Action.VOLUME_MUTE);
        }
        if (VoiceText.containsAny(tokens, MUTE_VERBS)) {
            return VoiceIntent.simple(VoiceIntent.Action.VOLUME_MUTE);
        }
        boolean up = VoiceText.containsAny(tokens, UP_VERBS);
        boolean down = VoiceText.containsAny(tokens, DOWN_VERBS);
        boolean less = tokens.contains("menos");
        boolean more = tokens.contains("mas");
        boolean high = VoiceText.containsAny(tokens, HIGH_WORDS);
        boolean low = VoiceText.containsAny(tokens, LOW_WORDS);
        if (up && (down || less)) return VoiceIntent.unknown();
        if (down || less) return VoiceIntent.simple(VoiceIntent.Action.VOLUME_DOWN);
        if (up) return VoiceIntent.simple(VoiceIntent.Action.VOLUME_UP);
        if (more && low) return VoiceIntent.simple(VoiceIntent.Action.VOLUME_DOWN);
        if (more && high) return VoiceIntent.simple(VoiceIntent.Action.VOLUME_UP);
        if (more) return VoiceIntent.simple(VoiceIntent.Action.VOLUME_UP);
        if (low) return VoiceIntent.simple(VoiceIntent.Action.VOLUME_DOWN);
        if (high) return VoiceIntent.simple(VoiceIntent.Action.VOLUME_UP);
        return VoiceIntent.unknown();
    }

    private static VoiceIntent parseSources(String cleaned) {
        List<String> tokens = VoiceText.words(cleaned);
        if (!VoiceText.containsAny(tokens, "fuente", "fuentes", "calidades")) return null;
        if (VoiceText.containsAny(tokens, CLOSE_WORDS)) return VoiceIntent.unknown();
        return VoiceIntent.simple(VoiceIntent.Action.SOURCES_OPEN);
    }

    private static VoiceIntent parseSettings(String cleaned) {
        List<String> tokens = VoiceText.words(cleaned);
        if (!VoiceText.containsAny(tokens, "opciones", "opcion", "ajustes", "ajuste",
                "configuracion", "configuraciones", "config", "settings", "preferencias")) {
            return null;
        }
        if (VoiceText.containsAny(tokens, CLOSE_WORDS)) return VoiceIntent.unknown();
        return VoiceIntent.simple(VoiceIntent.Action.SETTINGS_OPEN);
    }

    private static VoiceIntent parseSubtitles(String cleaned) {
        List<String> tokens = VoiceText.words(cleaned);
        if (!containsAnyPrefix(tokens, "subtitul")) return null;
        if (VoiceText.containsAny(tokens, SUBTITLE_OFF)) {
            return VoiceIntent.simple(VoiceIntent.Action.SUBTITLES_OFF);
        }
        if (VoiceText.containsAny(tokens, SUBTITLE_ON)) {
            return VoiceIntent.simple(VoiceIntent.Action.SUBTITLES_ON);
        }
        return VoiceIntent.unknown();
    }

    private static VoiceIntent parseGuide(String cleaned) {
        List<String> tokens = VoiceText.words(cleaned);
        boolean mentions = VoiceText.containsAny(tokens, "guia", "guias");
        if (!mentions && VoiceText.containsAny(tokens, "programacion")) {
            mentions = VoiceText.containsAny(tokens, CLOSE_WORDS)
                    || VoiceText.containsAny(tokens, OPEN_WORDS) || tokens.size() <= 2;
        }
        if (!mentions) return null;
        if (VoiceText.containsAny(tokens, CLOSE_WORDS)) {
            return VoiceIntent.simple(VoiceIntent.Action.GUIDE_CLOSE);
        }
        return VoiceIntent.simple(VoiceIntent.Action.GUIDE_OPEN);
    }

    private static VoiceIntent parseFilterCategory(String cleaned) {
        List<String> tokens = new ArrayList<>(VoiceText.words(cleaned));
        if (tokens.isEmpty()) return null;
        // «vamos a ver los canales de música» / «ir a ver canales de deportes».
        if (startsWithSequence(tokens, "vamos", "a", "ver")
                || startsWithSequence(tokens, "ir", "a", "ver")) {
            tokens = new ArrayList<>(tokens.subList(3, tokens.size()));
        } else if (startsWithSequence(tokens, "vamos", "a")) {
            tokens = new ArrayList<>(tokens.subList(2, tokens.size()));
        } else if (startsWithSequence(tokens, "ir", "a")) {
            tokens = new ArrayList<>(tokens.subList(2, tokens.size()));
        }
        if (tokens.isEmpty()) return null;

        // «solo canales de música», «solo música», «solo los canales de noticias».
        if (tokens.get(0).equals("solo")) {
            List<String> rest = stripLeading(tokens.subList(1, tokens.size()), ARTICLES);
            boolean explicitChannels = !rest.isEmpty()
                    && (rest.get(0).equals("canal") || rest.get(0).equals("canales"));
            if (explicitChannels) {
                rest = stripLeading(rest.subList(1, rest.size()), Set.of("de", "del"));
            }
            List<String> targetTokens = stripFilterScaffold(rest);
            if (targetTokens.isEmpty()) return null;
            String target = VoiceText.join(targetTokens);
            String category = VoiceCategories.lookup(target);
            if (explicitChannels || category != null) {
                return VoiceIntent.filterCategory(category, target);
            }
            return null;
        }

        // «filtra por deportes», «filtro de música», «filtrar los canales de noticias».
        if (FILTER_VERBS.contains(tokens.get(0))) {
            List<String> targetTokens = stripFilterScaffold(
                    new ArrayList<>(tokens.subList(1, tokens.size())));
            if (targetTokens.isEmpty()) return VoiceIntent.unknown();
            String target = VoiceText.join(targetTokens);
            return VoiceIntent.filterCategory(VoiceCategories.lookup(target), target);
        }

        // «pon el filtro de música», «aplica el filtro de noticias».
        String first = tokens.get(0);
        boolean filterTrigger = ZAP_VERBS.contains(first) || first.equals("aplica")
                || first.equals("aplicar") || first.equals("activa") || first.equals("activar")
                || first.equals("ponle");
        if (filterTrigger) {
            int index = tokens.indexOf("filtro");
            if (index < 0) index = tokens.indexOf("filtros");
            if (index >= 0) {
                List<String> targetTokens = stripFilterScaffold(
                        new ArrayList<>(tokens.subList(index + 1, tokens.size())));
                if (targetTokens.isEmpty()) return VoiceIntent.unknown();
                String target = VoiceText.join(targetTokens);
                return VoiceIntent.filterCategory(VoiceCategories.lookup(target), target);
            }
        }

        // «muéstrame noticias», «muéstrame los canales de música», «muéstrame canales de ESPN».
        if (MUESTRA_VERBS.contains(first)) {
            List<String> rest = stripLeading(tokens.subList(1, tokens.size()), ARTICLES);
            if (rest.isEmpty()) return null;
            if (rest.get(0).equals("canales")) {
                boolean hadDe = rest.size() > 1
                        && (rest.get(1).equals("de") || rest.get(1).equals("del"));
                List<String> targetTokens = stripFilterScaffold(
                        new ArrayList<>(rest.subList(1, rest.size())));
                if (targetTokens.isEmpty()) return null;
                String target = VoiceText.join(targetTokens);
                String category = VoiceCategories.lookup(target);
                if (hadDe || category != null) return VoiceIntent.filterCategory(category, target);
                return null;
            }
            // «muéstrame el canal 5» / «muéstrame el canal ESPN» son zapeo, no filtro.
            if (rest.get(0).equals("canal")) return null;
            List<String> targetTokens = stripFilterScaffold(rest);
            if (targetTokens.isEmpty()) return null;
            String target = VoiceText.join(targetTokens);
            String category = VoiceCategories.lookup(target);
            if (category != null) return VoiceIntent.filterCategory(category, target);
            return null;
        }

        // «ver canales de música» es filtro; «ver música» / «ver ESPN» es zapeo.
        if (VER_VERBS.contains(first)) {
            List<String> rest = stripLeading(tokens.subList(1, tokens.size()), ARTICLES);
            if (!rest.isEmpty() && rest.get(0).equals("canales")) {
                boolean hadDe = rest.size() > 1
                        && (rest.get(1).equals("de") || rest.get(1).equals("del"));
                List<String> targetTokens = stripFilterScaffold(
                        new ArrayList<>(rest.subList(1, rest.size())));
                if (!targetTokens.isEmpty()) {
                    String target = VoiceText.join(targetTokens);
                    String category = VoiceCategories.lookup(target);
                    if (hadDe || category != null) {
                        return VoiceIntent.filterCategory(category, target);
                    }
                }
            }
            return null;
        }

        // «canales de música», «canales nacionales», «canales de ESPN».
        List<String> direct = stripLeading(tokens, ARTICLES);
        if (!direct.isEmpty() && direct.get(0).equals("canales")) {
            boolean hadDe = direct.size() > 1
                    && (direct.get(1).equals("de") || direct.get(1).equals("del"));
            List<String> targetTokens = stripFilterScaffold(
                    new ArrayList<>(direct.subList(1, direct.size())));
            if (targetTokens.isEmpty()) return null;
            String target = VoiceText.join(targetTokens);
            String category = VoiceCategories.lookup(target);
            if (hadDe || category != null) return VoiceIntent.filterCategory(category, target);
            return null;
        }

        // «categoría deportes».
        if (!direct.isEmpty()
                && (direct.get(0).equals("categoria") || direct.get(0).equals("categorias"))) {
            List<String> targetTokens = stripFilterScaffold(
                    new ArrayList<>(direct.subList(1, direct.size())));
            if (targetTokens.isEmpty()) return null;
            String target = VoiceText.join(targetTokens);
            return VoiceIntent.filterCategory(VoiceCategories.lookup(target), target);
        }
        return null;
    }

    private static VoiceIntent parseZap(String cleaned) {
        List<String> tokens = new ArrayList<>(VoiceText.words(cleaned));
        if (tokens.isEmpty()) return null;
        int consumed = consumeZapVerb(tokens);
        if (consumed > 0) {
            if (consumed >= tokens.size()) return VoiceIntent.unknown();
            return resolveChannelReference(VoiceText.join(tokens.subList(consumed, tokens.size())));
        }
        List<String> direct = stripLeading(tokens, ARTICLES);
        if (!direct.isEmpty() && direct.get(0).equals("canal")) {
            return resolveChannelReference(VoiceText.join(direct));
        }
        return null;
    }

    private static int consumeZapVerb(List<String> tokens) {
        String first = tokens.get(0);
        if (first.equals("vamos") || first.equals("ir") || first.equals("vaya")
                || first.equals("vayamos") || first.equals("vayan")) {
            if (tokens.size() > 1 && tokens.get(1).equals("a")) {
                if (tokens.size() > 2 && tokens.get(2).equals("ver")) return 3;
                return 2;
            }
            if (tokens.size() > 1 && tokens.get(1).equals("ver")) return 2;
            return 1;
        }
        return ZAP_VERBS.contains(first) ? 1 : 0;
    }

    /**
     * Resuelve la referencia de canal que sigue al verbo (o a «canal»): número, categoría o
     * nombre. Los artículos se conservan en los nombres («la red» → «la red») y se quitan para
     * detectar números, categorías y «canal» («el canal 5» → número 5).
     */
    private static VoiceIntent resolveChannelReference(String text) {
        List<String> raw = VoiceText.words(text);
        if (raw.isEmpty()) return VoiceIntent.unknown();
        List<String> tokens = stripLeading(raw, CONNECTORS);
        if (tokens.isEmpty()) return VoiceIntent.unknown();
        List<String> probe = stripLeading(tokens, ARTICLES);
        if (probe.isEmpty()) return VoiceIntent.unknown();

        String probeKey = VoiceText.join(probe);
        if (NAV_NEXT.contains(probeKey)) return VoiceIntent.simple(VoiceIntent.Action.CHANNEL_NEXT);
        if (NAV_PREVIOUS.contains(probeKey)) {
            return VoiceIntent.simple(VoiceIntent.Action.CHANNEL_PREVIOUS);
        }

        boolean canalWord = probe.get(0).equals("canal") || probe.get(0).equals("canales");
        if (canalWord) {
            List<String> afterCanal = stripLeading(
                    new ArrayList<>(probe.subList(1, probe.size())), CONNECTORS);
            if (afterCanal.isEmpty()) return VoiceIntent.unknown();
            String afterKey = VoiceText.join(afterCanal);
            if (NAV_NEXT.contains(afterKey)) {
                return VoiceIntent.simple(VoiceIntent.Action.CHANNEL_NEXT);
            }
            if (NAV_PREVIOUS.contains(afterKey)) {
                return VoiceIntent.simple(VoiceIntent.Action.CHANNEL_PREVIOUS);
            }
            int number = parseNumberWithQuality(afterKey);
            if (number >= 0) return VoiceIntent.zap("canal " + number, number, null);
            String categoryQuery = VoiceText.stripQualitySuffix(
                    VoiceText.join(stripLeading(afterCanal, ARTICLES)));
            String category = categoryQuery.isEmpty() ? null : lookupCategory(categoryQuery);
            if (category == null) category = lookupCategory(afterKey);
            if (category != null) {
                return VoiceIntent.zap(categoryQuery.isEmpty() ? afterKey : categoryQuery,
                        -1, category);
            }
            return VoiceIntent.zap(VoiceText.join(afterCanal), -1, null);
        }

        int number = parseNumberWithQuality(VoiceText.join(probe));
        if (number >= 0) return VoiceIntent.zap(String.valueOf(number), number, null);
        String categoryQuery = VoiceText.stripQualitySuffix(VoiceText.join(probe));
        String category = lookupCategory(categoryQuery);
        if (category != null) {
            return VoiceIntent.zap(categoryQuery.isEmpty() ? VoiceText.join(probe) : categoryQuery,
                    -1, category);
        }
        return VoiceIntent.zap(VoiceText.join(tokens), -1, null);
    }

    // ---------------------------------------------------------------------------------------
    // EPG: clasificación y ventana
    // ---------------------------------------------------------------------------------------

    private static VoiceIntent parseEpg(String cleaned) {
        String text = cleaned;
        int windowHours = -1;
        int seconds = -1;
        boolean nowOnly = false;
        boolean later = false;

        Matcher window = WINDOW.matcher(text);
        if (window.find()) {
            int hours = hoursFromWindow(window);
            if (hours > 0) {
                windowHours = hours;
                text = cut(text, window.start(), window.end());
            }
        }
        Matcher media = MEDIA_HORA.matcher(text);
        if (media.find()) {
            seconds = 1800;
            later = true;
            text = cut(text, media.start(), media.end());
        }
        Matcher horaYMedia = HORA_Y_MEDIA.matcher(text);
        if (horaYMedia.find() && seconds < 0) {
            seconds = 5400;
            later = true;
            text = cut(text, horaYMedia.start(), horaYMedia.end());
        }
        Matcher offset = OFFSET.matcher(text);
        if (offset.find() && seconds < 0) {
            int offsetSeconds = secondsFromOffset(offset);
            if (offsetSeconds > 0) {
                seconds = offsetSeconds;
                later = true;
                text = cut(text, offset.start(), offset.end());
            }
        }
        if (NOW.matcher(text).find()) {
            nowOnly = true;
            text = removeAll(text, NOW);
        }
        if (LATER.matcher(text).find()) {
            later = true;
            text = removeAll(text, LATER);
        }
        text = removeAll(text, TIME_OF_DAY);
        text = removeAll(text, LIVE);

        List<String> tokens = new ArrayList<>(VoiceText.words(text));
        String channelQuery = null;
        int channelNumber = -1;
        String content = text;
        int en = -1;
        for (int i = 0; i < tokens.size(); i++) {
            if (tokens.get(i).equals("en")) en = i;
        }
        if (en >= 0 && en + 1 < tokens.size()) {
            ChannelReference reference = epgChannelReference(tokens.subList(en + 1, tokens.size()));
            if (reference != null) {
                channelQuery = reference.query;
                channelNumber = reference.number;
            }
            content = VoiceText.join(tokens.subList(0, en));
        }

        List<String> contentTokens = VoiceText.words(content);
        boolean filmsOnly = VoiceText.containsAny(contentTokens, FILM_WORDS);
        boolean seriesOnly = VoiceText.containsAny(contentTokens, SERIES_WORDS);
        String genre = VoiceGenres.findIn(content);

        int hours;
        if (windowHours >= 0) {
            hours = windowHours;
        } else if (nowOnly && seconds < 0) {
            hours = 0;
        } else {
            hours = 3;
        }
        if (later && hours == 0) hours = 3;

        if (filmsOnly || seriesOnly || genre != null) {
            return VoiceIntent.epg(VoiceIntent.Action.EPG_GENRE, channelQuery, channelNumber,
                    genre, filmsOnly, seriesOnly, later, seconds, hours);
        }
        if (channelQuery != null || channelNumber >= 0) {
            return VoiceIntent.epg(VoiceIntent.Action.EPG_CHANNEL, channelQuery, channelNumber,
                    null, false, false, later, seconds, hours);
        }
        return VoiceIntent.epg(VoiceIntent.Action.EPG_NOW, null, -1, null, false, false, later,
                seconds, hours);
    }

    private static int hoursFromWindow(Matcher matcher) {
        String unit = matcher.group("unit");
        String amountText = matcher.group("n");
        int amount;
        if (amountText == null || amountText.isEmpty()) {
            amount = 3;
        } else if (amountText.equals("un") || amountText.equals("una")) {
            amount = 1;
        } else {
            amount = SpanishNumbers.parse(amountText);
            if (amount < 0) return -1;
        }
        int hours;
        if (isHourUnit(unit)) {
            hours = amount <= 0 ? 3 : amount;
        } else {
            hours = Math.max(1, (amount + 59) / 60);
        }
        return Math.max(1, Math.min(24, hours));
    }

    private static int secondsFromOffset(Matcher matcher) {
        String unit = matcher.group("unit");
        String amountText = matcher.group("n");
        int amount;
        if (amountText == null || amountText.isEmpty() || amountText.equals("un")
                || amountText.equals("una")) {
            amount = 1;
        } else {
            amount = SpanishNumbers.parse(amountText);
            if (amount < 0) return -1;
        }
        return amount * (isHourUnit(unit) ? 3600 : 60);
    }

    private static boolean isHourUnit(String unit) {
        return unit != null && unit.startsWith("h");
    }

    private static ChannelReference epgChannelReference(List<String> candidateTokens) {
        List<String> t = stripLeading(new ArrayList<>(candidateTokens), ARTICLES);
        if (t.isEmpty()) return null;
        boolean canalWord = false;
        if (t.get(0).equals("canal") || t.get(0).equals("canales")) {
            canalWord = true;
            t = stripLeading(new ArrayList<>(t.subList(1, t.size())),
                    Set.of("de", "del", "a", "al"));
        } else if (t.get(0).equals("senal") || t.get(0).equals("senales")) {
            canalWord = true;
            t = stripLeading(new ArrayList<>(t.subList(1, t.size())), Set.of("de", "del"));
        }
        if (t.isEmpty()) return null;
        List<String> probe = stripLeading(new ArrayList<>(t), ARTICLES);
        if (probe.isEmpty()) return null;
        String probeText = VoiceText.join(probe);
        String fullText = VoiceText.join(t);
        if (IGNORED_CHANNELS.contains(probeText) || IGNORED_CHANNELS.contains(fullText)) {
            return null;
        }
        int number = parseNumberWithQuality(fullText);
        if (number < 0) number = parseNumberWithQuality(probeText);
        if (number >= 0) {
            return canalWord
                    ? new ChannelReference("canal " + number, number)
                    : new ChannelReference(String.valueOf(number), number);
        }
        return new ChannelReference(fullText, -1);
    }

    // ---------------------------------------------------------------------------------------
    // Utilidades de texto y números
    // ---------------------------------------------------------------------------------------

    private static String lookupCategory(String text) {
        if (text == null || text.isEmpty()) return null;
        String direct = VoiceCategories.lookup(text);
        if (direct != null) return direct;
        String stripped = VoiceText.stripQualitySuffix(text);
        if (!stripped.isEmpty() && !stripped.equals(VoiceText.normalize(text))) {
            return VoiceCategories.lookup(stripped);
        }
        return null;
    }

    /** Número al inicio de la referencia («5», «el 5», «número 5», «5 HD») o -1. */
    private static int parseNumberWithQuality(String text) {
        List<String> tokens = stripLeading(VoiceText.words(text), NUMBER_NOISE);
        if (tokens.isEmpty()) return -1;
        return SpanishNumbers.parse(VoiceText.stripQualitySuffix(VoiceText.join(tokens)));
    }

    private static String cut(String text, int start, int end) {
        return VoiceText.normalize(text.substring(0, start) + " " + text.substring(end));
    }

    private static String removeAll(String text, Pattern pattern) {
        String current = text;
        while (true) {
            Matcher matcher = pattern.matcher(current);
            if (!matcher.find()) return current;
            current = cut(current, matcher.start(), matcher.end());
        }
    }

    private static List<String> stripLeading(List<String> tokens, Set<String> stop) {
        int index = 0;
        while (index < tokens.size() && stop.contains(tokens.get(index))) index++;
        return new ArrayList<>(tokens.subList(index, tokens.size()));
    }

    private static List<String> stripFilterScaffold(List<String> tokens) {
        return stripLeading(tokens, FILTER_SCAFFOLD);
    }

    private static boolean containsAnyPrefix(List<String> tokens, String... prefixes) {
        for (String token : tokens) {
            for (String prefix : prefixes) {
                if (token.startsWith(prefix)) return true;
            }
        }
        return false;
    }

    private static boolean startsWithSequence(List<String> tokens, String... words) {
        if (tokens.size() < words.length) return false;
        for (int i = 0; i < words.length; i++) {
            if (!tokens.get(i).equals(words[i])) return false;
        }
        return true;
    }

    private static boolean startsWithRequestPrefix(String normalized) {
        List<String> tokens = VoiceText.words(normalized);
        for (String phrase : REQUEST_PREFIXES) {
            String[] parts = phrase.split(" ");
            if (startsWithSequence(tokens, parts)) return true;
        }
        return false;
    }

    private static final class ChannelReference {
        final String query;
        final int number;

        ChannelReference(String query, int number) {
            this.query = query;
            this.number = number;
        }
    }
}
