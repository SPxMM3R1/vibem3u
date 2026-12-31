package cl.streambox.tv.voice;

import java.util.Objects;

/**
 * Intención local e inmutable extraída del texto reconocido por el ASR.
 *
 * <p>Es el único resultado de {@link VoiceCommandParser#parse(String)}. No ejecuta nada, no
 * consulta red, EPG ni catálogo. Las acciones y su contrato:
 *
 * <h2>Comandos</h2>
 * <ul>
 *   <li>{@link Action#ZAP_CHANNEL}: poner un canal. Si {@link #category()} no es {@code null},
 *       el pedido es por <em>categoría</em> («pon música» → {@code category="musica"},
 *       {@code query="musica"}) y el llamador debe resolver primero por categoría
 *       ({@link VoiceChannelIndex#matchCategory} o {@link VoiceChannelIndex#resolve}). Si
 *       {@code category == null}, es un canal concreto: {@link #query()} trae el nombre
 *       normalizado («ponme ESPN 2» → {@code "espn 2"}) o la referencia numérica
 *       ({@code "canal 13"} si dijo «canal 13», {@code "13"} si dijo «pon el trece»), y
 *       {@link #channelNumber()} el número exacto cuando lo hay. Para números, el llamador
 *       puede usar {@link VoiceChannelIndex#search(String)} (prefiere un canal llamado
 *       exactamente «Canal 13» si existe y, si no, el número 13) o
 *       {@link VoiceChannelIndex#matchNumber(int)} (siempre por número). «canal 1» nunca
 *       resuelve a «Canal 10».</li>
 *   <li>{@link Action#CHANNEL_NEXT} / {@link Action#CHANNEL_PREVIOUS}: siguiente/anterior de
 *       la lista activa («canal siguiente», «canal anterior», «pasa al siguiente»).</li>
 *   <li>{@link Action#VOLUME_UP}, {@link Action#VOLUME_DOWN}, {@link Action#VOLUME_MUTE}:
 *       volumen. No hay acción para quitar el silencio: «quita el silencio» queda UNKNOWN.</li>
 *   <li>{@link Action#GUIDE_OPEN}, {@link Action#GUIDE_CLOSE}: abrir/cerrar la guía.</li>
 *   <li>{@link Action#SUBTITLES_ON}, {@link Action#SUBTITLES_OFF}: subtítulos explícitos; un
 *       «subtítulos» a secas es UNKNOWN (no se toca un interruptor a ciegas).</li>
 *   <li>{@link Action#SETTINGS_OPEN}, {@link Action#SOURCES_OPEN}: opciones/ajustes/
 *       configuración y el selector de fuentes. «cierra …» sobre estos queda UNKNOWN porque no
 *       hay acción de cierre.</li>
 *   <li>{@link Action#FILTER_CATEGORY}: filtrar los canales por categoría. {@link #query()}
 *       es la categoría tal como se dijo, normalizada; {@link #category()} es el slug canónico
 *       de {@link VoiceCategories} o {@code null} si la frase no es una categoría conocida
 *       (el llamador aún puede intentar {@link VoiceChannelIndex#matchCategory(String)} con
 *       {@code query}, que cae a comparar contra el nombre del grupo).</li>
 *   <li>{@link Action#FILTER_ALL}: quitar filtros y volver a todos («vuelve a todos»).</li>
 * </ul>
 *
 * <h2>Guía (EPG): solo se clasifica la intención</h2>
 * <p>El parser no tiene EPG ni canales reales; no resuelve programas. Las acciones
 * {@link Action#EPG_NOW}, {@link Action#EPG_CHANNEL} y {@link Action#EPG_GENRE} dicen qué
 * buscar y con qué ventana:
 * <ul>
 *   <li>{@link #query()}: en {@code EPG_CHANNEL}, el canal pedido («tv», «hbo», «canal 13» o
 *       «5») y {@link #channelNumber()} si es numérico. En {@code EPG_GENRE} es un filtro de
 *       canal opcional (puede ser {@code null}: «¿qué películas de acción hay?»); en
 *       {@code EPG_NOW} es {@code null}.</li>
 *   <li>{@link #genre()}: slug canónico de {@link VoiceGenres} (mismos valores que
 *       {@code EpgCategories}: {@code action}, {@code sports}, {@code science_fiction},
 *       {@code family}…), o {@code null}. {@link #filmsOnly()} marca tipo {@code movie} y
 *       {@link #seriesOnly()} tipo {@code series} de {@code EpgCategories}.</li>
 *   <li>{@link #later()}: se pidieron programas posteriores al actual («después», «luego»,
 *       «más tarde», «a continuación», «en 2 horas»).</li>
 *   <li>{@link #seconds()}: desplazamiento explícito desde ahora en segundos
 *       («en 2 horas» → 7200, «en media hora» → 1800), o {@code -1} si no se dijo. Si es
 *       {@code >= 0}, la ventana empieza en {@code ahora + seconds}; si es {@code -1} y
 *       {@code later} es {@code true}, el llamador debe saltarse el programa actual y partir
 *       del siguiente.</li>
 *   <li>{@link #hours()}: largo de la ventana en horas. Valores que produce el parser:</li>
 * </ul>
 * <pre>
 *   «¿qué películas de acción hay?»     → later=false, seconds=-1, hours=3  (ahora + próximas 3 h)
 *   «¿qué deportes hay ahora?»          → later=false, seconds=-1, hours=0  (solo lo que está al aire)
 *   «¿qué dan después en HBO?»          → later=true,  seconds=-1, hours=3  (desde el siguiente)
 *   «¿qué hay en 2 horas?»              → later=true,  seconds=7200, hours=3
 *   «¿qué películas hay en las próximas 2 horas?» → later=false, seconds=-1, hours=2
 * </pre>
 * <p>Un {@code hours == 0} significa «solo el instante de inicio» (lo que está al aire ahora,
 * o en {@code ahora + seconds} si hay desplazamiento). Las frases de momento del día («esta
 * noche», «en la tarde») se ignoran para la ventana: solo se modelan ahora/después/N horas.
 * El máximo que produce el parser es 24 h. En acciones que no son de EPG, {@code later=false},
 * {@code seconds=-1}, {@code hours=0}.
 *
 * <h2>Errores</h2>
 * <p>{@link #unknown()} tiene todos los campos vacíos: {@code query=null}, {@code category=null},
 * {@code genre=null}, {@code channelNumber=-1}, {@code filmsOnly=false}, {@code seriesOnly=false},
 * {@code later=false}, {@code seconds=-1}, {@code hours=0}. El parser devuelve UNKNOWN ante
 * cualquier frase que no reconozca, con negación al inicio («no pongas TVN») o ambigua; nunca
 * inventa una acción.
 */
public final class VoiceIntent {
    /** Acciones locales. Ver el contrato en la documentación de la clase. */
    public enum Action {
        ZAP_CHANNEL,
        CHANNEL_NEXT,
        CHANNEL_PREVIOUS,
        VOLUME_UP,
        VOLUME_DOWN,
        VOLUME_MUTE,
        GUIDE_OPEN,
        GUIDE_CLOSE,
        SUBTITLES_ON,
        SUBTITLES_OFF,
        SETTINGS_OPEN,
        SOURCES_OPEN,
        FILTER_CATEGORY,
        FILTER_ALL,
        EPG_GENRE,
        EPG_CHANNEL,
        EPG_NOW,
        UNKNOWN
    }

    private final Action action;
    private final String query;
    private final int channelNumber;
    private final String category;
    private final String genre;
    private final boolean filmsOnly;
    private final boolean seriesOnly;
    private final boolean later;
    private final int seconds;
    private final int hours;

    private VoiceIntent(Action action, String query, int channelNumber, String category,
                        String genre, boolean filmsOnly, boolean seriesOnly, boolean later,
                        int seconds, int hours) {
        this.action = action == null ? Action.UNKNOWN : action;
        this.query = emptyToNull(query);
        this.channelNumber = channelNumber < 0 ? -1 : channelNumber;
        this.category = emptyToNull(category);
        this.genre = emptyToNull(genre);
        this.filmsOnly = filmsOnly;
        this.seriesOnly = seriesOnly;
        this.later = later;
        this.seconds = seconds < 0 ? -1 : seconds;
        this.hours = Math.max(0, hours);
    }

    /** Intención sin reconocer; todos los campos con sus valores neutros. */
    public static VoiceIntent unknown() {
        return simple(Action.UNKNOWN);
    }

    static VoiceIntent simple(Action action) {
        return new VoiceIntent(action, null, -1, null, null, false, false, false, -1, 0);
    }

    static VoiceIntent zap(String query, int channelNumber, String category) {
        return new VoiceIntent(Action.ZAP_CHANNEL, query, channelNumber, category, null,
                false, false, false, -1, 0);
    }

    static VoiceIntent filterCategory(String category, String query) {
        return new VoiceIntent(Action.FILTER_CATEGORY, query, -1, category, null,
                false, false, false, -1, 0);
    }

    static VoiceIntent filterAll() {
        return simple(Action.FILTER_ALL);
    }

    static VoiceIntent epg(Action action, String query, int channelNumber, String genre,
                           boolean filmsOnly, boolean seriesOnly, boolean later, int seconds,
                           int hours) {
        return new VoiceIntent(action, query, channelNumber, null, genre, filmsOnly,
                seriesOnly, later, seconds, hours);
    }

    /** Acción reconocida. Nunca {@code null}. */
    public Action action() {
        return action;
    }

    /**
     * Texto normalizado del canal, la categoría o el filtro de canal de EPG; {@code null} si no
     * aplica. Ver el contrato de cada acción en la documentación de la clase.
     */
    public String query() {
        return query;
    }

    /** Número de canal exacto, o {@code -1} si la petición no trae uno. */
    public int channelNumber() {
        return channelNumber;
    }

    /**
     * Slug canónico de la categoría de canal ({@link VoiceCategories}) o {@code null}. En
     * {@code ZAP_CHANNEL}, no {@code null} significa «resolver por categoría». En
     * {@code FILTER_CATEGORY} puede ser {@code null} si la categoría no es conocida (úsese
     * {@link #query()} para intentar el nombre de grupo).
     */
    public String category() {
        return category;
    }

    /** Slug canónico de género/tipo de EPG ({@link VoiceGenres}) o {@code null}. */
    public String genre() {
        return genre;
    }

    /** Solo películas (tipo {@code movie} de {@code EpgCategories}). */
    public boolean filmsOnly() {
        return filmsOnly;
    }

    /** Solo series (tipo {@code series} de {@code EpgCategories}). */
    public boolean seriesOnly() {
        return seriesOnly;
    }

    /** EPG: se pidió después de lo que está al aire (no incluye el programa actual). */
    public boolean later() {
        return later;
    }

    /** EPG: desplazamiento explícito desde ahora, en segundos; {@code -1} si no se dijo. */
    public int seconds() {
        return seconds;
    }

    /** EPG: largo de la ventana en horas; {@code 0} = solo el instante de inicio. */
    public int hours() {
        return hours;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof VoiceIntent)) return false;
        VoiceIntent that = (VoiceIntent) other;
        return channelNumber == that.channelNumber
                && filmsOnly == that.filmsOnly
                && seriesOnly == that.seriesOnly
                && later == that.later
                && seconds == that.seconds
                && hours == that.hours
                && action == that.action
                && Objects.equals(query, that.query)
                && Objects.equals(category, that.category)
                && Objects.equals(genre, that.genre);
    }

    @Override
    public int hashCode() {
        return Objects.hash(action, query, channelNumber, category, genre, filmsOnly,
                seriesOnly, later, seconds, hours);
    }

    @Override
    public String toString() {
        return "VoiceIntent{action=" + action
                + ", query=" + query
                + ", channelNumber=" + channelNumber
                + ", category=" + category
                + ", genre=" + genre
                + ", filmsOnly=" + filmsOnly
                + ", seriesOnly=" + seriesOnly
                + ", later=" + later
                + ", seconds=" + seconds
                + ", hours=" + hours
                + "}";
    }

    private static String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }
}
