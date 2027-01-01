package cl.streambox.tv;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class EpgData {
    private static final EpgData EMPTY = new EpgData(Collections.emptyList());
    private static final Comparator<EpgProgramme> IDENTITY_ORDER = Comparator
            .comparing(EpgProgramme::getChannelId, Comparator.nullsFirst(String::compareTo))
            .thenComparingLong(EpgProgramme::getStartMillis)
            .thenComparingLong(EpgProgramme::getStopMillis)
            .thenComparing(
                    EpgProgramme::getTitle,
                    Comparator.nullsFirst(String::compareTo)
            );
    private static final Comparator<EpgProgramme> TIME_ORDER = Comparator
            .comparingLong(EpgProgramme::getStartMillis)
            .thenComparingLong(EpgProgramme::getStopMillis)
            .thenComparing(EpgProgramme::getChannelId, Comparator.nullsFirst(String::compareTo))
            .thenComparing(EpgProgramme::getTitle, Comparator.nullsFirst(String::compareTo));

    private final Map<String, List<EpgProgramme>> programmesByChannel;
    /**
     * Canales que comparten la guía de otro (0.6.27): en epg-2.xml muchos canales de Lista 2
     * tienen exactamente la misma programación; el XMLTV la trae una vez y los demás llevan
     * {@code <channel id="X" data-guide-of="Y">}. Canal → canal con los programas.
     */
    private final Map<String, String> guideAliases;
    private final List<EpgProgramme> programmes;
    private final int programmeCount;
    private final long snapshotSignature;

    public EpgData(List<EpgProgramme> programmes) {
        this(programmes, null);
    }

    public EpgData(List<EpgProgramme> programmes, Map<String, String> aliases) {
        this(programmes, aliases, false);
    }

    /**
     * Keep the immutable snapshot in a deterministic order. Parsing and
     * merging happen on a worker, so the main thread only receives this
     * ready-to-query index and never sorts a large XMLTV guide.
     */
    private static List<EpgProgramme> sortedCopy(List<EpgProgramme> programmes) {
        List<EpgProgramme> sorted = new ArrayList<>();
        if (programmes != null) {
            for (EpgProgramme programme : programmes) {
                if (programme != null) sorted.add(programme);
            }
        }
        sorted.sort(IDENTITY_ORDER);
        return sorted;
    }

    /** Recibe una lista ya ordenada por {@link #IDENTITY_ORDER} y sin nulos. */
    private EpgData(
            List<EpgProgramme> programmes,
            Map<String, String> aliases,
            boolean alreadySorted
    ) {
        this.programmes = Collections.unmodifiableList(
                alreadySorted ? programmes : sortedCopy(programmes));
        Map<String, List<EpgProgramme>> mutable = new LinkedHashMap<>();
        for (EpgProgramme programme : this.programmes) {
            List<EpgProgramme> channelProgrammes = mutable.get(programme.getChannelId());
            if (channelProgrammes == null) {
                channelProgrammes = new ArrayList<>();
                mutable.put(programme.getChannelId(), channelProgrammes);
            }
            channelProgrammes.add(programme);
        }

        Map<String, List<EpgProgramme>> immutable = new LinkedHashMap<>();
        for (Map.Entry<String, List<EpgProgramme>> entry : mutable.entrySet()) {
            Collections.sort(entry.getValue(), (left, right) ->
                    Long.compare(left.getStartMillis(), right.getStartMillis()));
            immutable.put(entry.getKey(), Collections.unmodifiableList(entry.getValue()));
        }
        programmesByChannel = Collections.unmodifiableMap(immutable);
        Map<String, String> aliasCopy = new LinkedHashMap<>();
        if (aliases != null) {
            for (Map.Entry<String, String> entry : aliases.entrySet()) {
                String alias = entry.getKey();
                String source = entry.getValue();
                // Solo alias útiles: el canal no tiene programas propios y su fuente sí.
                if (alias != null && source != null && !alias.equals(source)
                        && !programmesByChannel.containsKey(alias)
                        && programmesByChannel.containsKey(source)) {
                    aliasCopy.put(alias, source);
                }
            }
        }
        guideAliases = Collections.unmodifiableMap(aliasCopy);
        programmeCount = this.programmes.size();
        snapshotSignature = 31L * signatureFor(this.programmes) + guideAliases.hashCode();
    }

    /**
     * Índice para listas ya ordenadas por {@link #IDENTITY_ORDER} y sin nulos, como las que
     * escribe y lee {@link EpgSnapshotCache}. Evita copiar y volver a ordenar la lista.
     */
    static EpgData fromOrderedSnapshot(List<EpgProgramme> programmes, Map<String, String> aliases) {
        return new EpgData(programmes, aliases, true);
    }

    public static EpgData empty() { return EMPTY; }

    /**
     * Combines the independent XMLTV snapshots used by multiple M3U sources.
     * Programas idénticos de dos fuentes (mismo canal, título y horario) se
     * fusionan en uno: se unen sus categorías sin duplicar y se conserva la
     * sinopsis disponible. El resultado queda ordenado e indexado como una
     * sola EPG.
     */
    public static EpgData merge(List<EpgData> dataSets) {
        if (dataSets == null || dataSets.isEmpty()) return EMPTY;
        List<EpgProgramme> merged = new ArrayList<>();
        Map<String, String> aliases = new LinkedHashMap<>();
        EpgData only = null;
        int nonEmptyDataSets = 0;
        for (EpgData data : dataSets) {
            if (data != null && data.programmeCount > 0) {
                nonEmptyDataSets++;
                only = data;
                merged.addAll(data.programmes);
                aliases.putAll(data.guideAliases);
            }
        }
        if (merged.isEmpty()) return EMPTY;
        if (nonEmptyDataSets == 1 && only != null) return only;
        mergeDuplicateProgrammes(merged);
        return new EpgData(merged, aliases, true);
    }

    /**
     * Ordena por identidad y fusiona los programas repetidos (mismo canal, título, inicio y
     * fin) en el primero, uniendo categorías. Si no hay repetidos, no crea objetos nuevos.
     */
    private static void mergeDuplicateProgrammes(List<EpgProgramme> programmes) {
        if (programmes.size() < 2) return;
        programmes.sort(IDENTITY_ORDER);
        int write = 0;
        for (int read = 0; read < programmes.size(); read++) {
            EpgProgramme candidate = programmes.get(read);
            if (write > 0 && sameIdentity(programmes.get(write - 1), candidate)) {
                programmes.set(write - 1, EpgProgramme.merge(programmes.get(write - 1), candidate));
            } else {
                programmes.set(write++, candidate);
            }
        }
        if (write < programmes.size()) programmes.subList(write, programmes.size()).clear();
    }

    private static boolean sameIdentity(EpgProgramme first, EpgProgramme second) {
        return first.getStartMillis() == second.getStartMillis()
                && first.getStopMillis() == second.getStopMillis()
                && java.util.Objects.equals(first.getChannelId(), second.getChannelId())
                && java.util.Objects.equals(first.getTitle(), second.getTitle());
    }

    /**
     * Compact identity for a set of immutable snapshots. It lets callers
     * discard duplicate EPG callbacks before scheduling another merge.
     */
    static String mergeSignature(Map<String, EpgData> dataByUrl) {
        if (dataByUrl == null || dataByUrl.isEmpty()) return "";
        StringBuilder result = new StringBuilder(dataByUrl.size() * 32);
        for (Map.Entry<String, EpgData> entry : dataByUrl.entrySet()) {
            result.append(entry.getKey()).append('=');
            EpgData data = entry.getValue();
            if (data == null) {
                result.append("null");
            } else {
                result.append(data.programmeCount)
                        .append(':')
                        .append(data.snapshotSignature);
            }
            result.append(';');
        }
        return result.toString();
    }

    public EpgProgramme findCurrent(String channelId, long nowMillis) {
        if (channelId == null || AppStrings.isBlank(channelId)) return null;
        List<EpgProgramme> programmes = programmesFor(channelId);
        if (programmes == null) return null;
        for (EpgProgramme programme : programmes) {
            if (programme.getStartMillis() > nowMillis) break;
            if (programme.getStartMillis() <= nowMillis && nowMillis < programme.getStopMillis()) {
                return programme;
            }
        }
        return null;
    }

    /**
     * Returns the first programme after the programme currently in progress.
     * If there is no current programme, the first future programme is used.
     */
    public EpgProgramme findNext(String channelId, long nowMillis) {
        if (channelId == null || AppStrings.isBlank(channelId)) return null;
        List<EpgProgramme> programmes = programmesFor(channelId);
        if (programmes == null) return null;

        boolean currentFound = false;
        for (EpgProgramme programme : programmes) {
            if (programme.getStartMillis() <= nowMillis
                    && nowMillis < programme.getStopMillis()) {
                currentFound = true;
                continue;
            }
            if (programme.getStartMillis() > nowMillis
                    && (currentFound || programme.getStartMillis() >= nowMillis)) {
                return programme;
            }
        }
        return null;
    }

    /**
     * Returns the programme in progress (when the guide has one) followed by
     * the next programmes in start order, up to {@code limit} entries. A gap
     * without a running programme is skipped, so the first entry is then the
     * first future programme.
     */
    public List<EpgProgramme> findUpcoming(String channelId, long nowMillis, int limit) {
        if (channelId == null || AppStrings.isBlank(channelId) || limit <= 0) {
            return Collections.emptyList();
        }
        List<EpgProgramme> programmes = programmesFor(channelId);
        if (programmes == null || programmes.isEmpty()) return Collections.emptyList();
        List<EpgProgramme> upcoming = new ArrayList<>(Math.min(limit, 4));
        for (EpgProgramme programme : programmes) {
            if (programme.getStopMillis() <= nowMillis) continue;
            upcoming.add(programme);
            if (upcoming.size() >= limit) break;
        }
        return Collections.unmodifiableList(upcoming);
    }

    /**
     * Programmes of {@code channelId} that overlap {@code [fromMillis, toMillis)}, in start
     * order. Used by the full guide to draw one time window per row.
     */
    public List<EpgProgramme> findInWindow(String channelId, long fromMillis, long toMillis) {
        if (channelId == null || AppStrings.isBlank(channelId) || toMillis <= fromMillis) {
            return Collections.emptyList();
        }
        List<EpgProgramme> programmes = programmesFor(channelId);
        if (programmes == null || programmes.isEmpty()) return Collections.emptyList();
        // Los programas están ordenados por inicio: se busca el primero que empieza en/después
        // de la ventana (la guía dibuja ~9 filas por cuadro y antes recorría toda la lista).
        int low = 0;
        int high = programmes.size() - 1;
        int firstAtOrAfter = programmes.size();
        while (low <= high) {
            int mid = (low + high) >>> 1;
            if (programmes.get(mid).getStartMillis() >= fromMillis) {
                firstAtOrAfter = mid;
                high = mid - 1;
            } else {
                low = mid + 1;
            }
        }
        // Un programa que empezó antes puede seguir al aire: se retrocede mientras solape.
        int begin = firstAtOrAfter;
        while (begin > 0 && programmes.get(begin - 1).getStopMillis() > fromMillis) begin--;
        List<EpgProgramme> result = new ArrayList<>();
        for (int index = begin; index < programmes.size(); index++) {
            EpgProgramme programme = programmes.get(index);
            if (programme.getStartMillis() >= toMillis) break;
            if (programme.getStopMillis() <= fromMillis) continue;
            result.add(programme);
        }
        return Collections.unmodifiableList(result);
    }

    /**
     * Programas de todos los canales que solapan {@code [fromMillis, toMillis)} y cumplen la
     * consulta de tipo/género, en orden de inicio. Incluye el programa en curso aunque haya
     * empezado antes de {@code fromMillis}. No filtra canales activos: eso lo hace la capa que
     * llama (p. ej. la búsqueda por voz), que puede quedarse con los que conoce.
     */
    public List<EpgProgramme> findProgrammes(
            EpgCategories.Query query,
            long fromMillis,
            long toMillis
    ) {
        return findProgrammes(query, fromMillis, toMillis, Integer.MAX_VALUE);
    }

    /**
     * Como {@link #findProgrammes(EpgCategories.Query, long, long)}, cortando a {@code limit}
     * resultados después de ordenar. Un límite menor o igual a cero no devuelve nada.
     */
    public List<EpgProgramme> findProgrammes(
            EpgCategories.Query query,
            long fromMillis,
            long toMillis,
            int limit
    ) {
        if (query == null || query.isEmpty() || limit <= 0 || toMillis <= fromMillis) {
            return Collections.emptyList();
        }
        List<EpgProgramme> result = new ArrayList<>();
        for (EpgProgramme programme : programmes) {
            if (programme.getStopMillis() <= fromMillis || programme.getStartMillis() >= toMillis) {
                continue;
            }
            if (query.matchesCategories(programme.getCategories())) result.add(programme);
        }
        if (result.isEmpty()) return Collections.emptyList();
        if (result.size() > 1) result.sort(TIME_ORDER);
        if (result.size() > limit) {
            return Collections.unmodifiableList(new ArrayList<>(result.subList(0, limit)));
        }
        return Collections.unmodifiableList(result);
    }

    public boolean hasChannel(String channelId) {
        List<EpgProgramme> programmes = channelId == null ? null : programmesFor(channelId);
        return programmes != null && !programmes.isEmpty();
    }

    public int getProgrammeCount() { return programmeCount; }

    private List<EpgProgramme> programmesFor(String channelId) {
        List<EpgProgramme> own = programmesByChannel.get(channelId);
        if (own != null) return own;
        String source = guideAliases.get(channelId);
        return source == null ? null : programmesByChannel.get(source);
    }

    Map<String, String> getGuideAliases() { return guideAliases; }

    /** Todos los programas, inmutables y ordenados por canal y luego por inicio. */
    public List<EpgProgramme> getProgrammes() { return programmes; }

    private static long signatureFor(List<EpgProgramme> programmes) {
        long result = 1125899906842597L;
        for (EpgProgramme programme : programmes) {
            result = 31L * result + safeHash(programme.getChannelId());
            result = 31L * result + safeHash(programme.getTitle());
            result = 31L * result + programme.getStartMillis();
            result = 31L * result + programme.getStopMillis();
            result = 31L * result + programme.getCategories().hashCode();
        }
        return 31L * result + programmes.size();
    }

    private static int safeHash(String value) {
        return value == null ? 0 : value.hashCode();
    }
}
