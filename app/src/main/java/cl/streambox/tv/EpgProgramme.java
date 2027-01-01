package cl.streambox.tv;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class EpgProgramme {
    /** Longest synopsis kept per programme; the detail panel shows at most three lines. */
    static final int MAX_DESCRIPTION_CHARS = 600;
    /** Tope de categorías guardadas por programa (el XMLTV publicado llega a 15). */
    public static final int MAX_CATEGORIES = 16;
    /** Largo máximo de una categoría ya limpia. */
    public static final int MAX_CATEGORY_CHARS = 64;

    private final String channelId;
    private final String title;
    private final long startMillis;
    private final long stopMillis;
    private final String description;
    private final List<String> categories;

    public EpgProgramme(String channelId, String title, long startMillis, long stopMillis) {
        this(channelId, title, startMillis, stopMillis, "");
    }

    public EpgProgramme(
            String channelId,
            String title,
            long startMillis,
            long stopMillis,
            String description
    ) {
        this(channelId, title, startMillis, stopMillis, description, Collections.emptyList());
    }

    /**
     * Programa con sus etiquetas {@code <category>} del XMLTV; se limpian, se quitan duplicados
     * y se guardan como lista inmutable.
     */
    public EpgProgramme(
            String channelId,
            String title,
            long startMillis,
            long stopMillis,
            String description,
            List<String> categories
    ) {
        this(channelId, title, startMillis, stopMillis, description, categories, false);
    }

    private EpgProgramme(
            String channelId,
            String title,
            long startMillis,
            long stopMillis,
            String description,
            List<String> categories,
            boolean alreadyNormalized
    ) {
        this.channelId = channelId;
        this.title = title;
        this.startMillis = startMillis;
        this.stopMillis = stopMillis;
        if (alreadyNormalized) {
            this.description = description == null ? "" : description;
            this.categories = categories == null ? Collections.emptyList() : categories;
        } else {
            this.description = normalizeDescription(description);
            this.categories = normalizeCategories(categories);
        }
    }

    /**
     * Programa leído de la guía guardada (0.6.72): la sinopsis ya se normalizó al procesar el
     * XML, así que no se vuelve a recorrer letra por letra (en la TV eran segundos por arranque).
     */
    static EpgProgramme fromSnapshot(
            String channelId,
            String title,
            long startMillis,
            long stopMillis,
            String description
    ) {
        return new EpgProgramme(
                channelId, title, startMillis, stopMillis, description, Collections.emptyList(), true);
    }

    /**
     * Instantánea confiable (formato v4): la descripción ya está normalizada y las etiquetas se
     * guardaron limpias. La lista recibida es inmutable y puede estar compartida entre programas;
     * por eso no se vuelve a normalizar ni se copia.
     */
    static EpgProgramme fromSnapshot(
            String channelId,
            String title,
            long startMillis,
            long stopMillis,
            String description,
            List<String> categories
    ) {
        return new EpgProgramme(
                channelId,
                title,
                startMillis,
                stopMillis,
                description,
                categories == null || categories.isEmpty() ? Collections.emptyList() : categories,
                true
        );
    }

    /**
     * Programa armado desde XMLTV: normaliza la sinopsis y las categorías una sola vez y comparte
     * las listas de categorías idénticas con otros programas del mismo parseo.
     */
    static EpgProgramme fromParser(
            String channelId,
            String title,
            long startMillis,
            long stopMillis,
            String description,
            List<String> categories,
            Map<List<String>, List<String>> categoryPool
    ) {
        return new EpgProgramme(
                channelId,
                title,
                startMillis,
                stopMillis,
                normalizeDescription(description),
                normalizeAndInternCategories(categories, categoryPool),
                true
        );
    }

    /**
     * Une dos piezas del mismo programa: conserva canal, título y horario del primero, usa la
     * sinopsis no vacía que haya y junta las categorías sin duplicar (con el mismo tope).
     */
    public static EpgProgramme merge(EpgProgramme first, EpgProgramme second) {
        if (first == null) return second;
        if (second == null) return first;
        String mergedDescription = first.description.isEmpty() ? second.description : first.description;
        List<String> mergedCategories;
        if (first.categories.isEmpty()) {
            mergedCategories = second.categories;
        } else if (second.categories.isEmpty()) {
            mergedCategories = first.categories;
        } else {
            mergedCategories = mergeCategories(first.categories, second.categories);
        }
        return new EpgProgramme(
                first.channelId,
                first.title,
                first.startMillis,
                first.stopMillis,
                mergedDescription,
                mergedCategories,
                true
        );
    }

    public String getChannelId() { return channelId; }
    public String getTitle() { return title; }
    public long getStartMillis() { return startMillis; }
    public long getStopMillis() { return stopMillis; }
    /** Plain synopsis from XMLTV {@code <desc>}; empty when the guide has none. */
    public String getDescription() { return description; }
    /** Etiquetas {@code <category>} limpias y sin duplicados; vacía si el programa no trae. */
    public List<String> getCategories() { return categories; }

    private static final java.util.regex.Pattern WHITESPACE = java.util.regex.Pattern.compile("\\s+");

    static String normalizeDescription(String value) {
        if (value == null || value.isEmpty()) return "";
        // 0.6.72: la guía guardada ya viene normalizada; sin espacios que colapsar se devuelve
        // la misma cadena (antes replaceAll compilaba la expresión por cada programa y abrir
        // la guía guardada costaba segundos en la TV).
        String collapsed = isNormalized(value)
                ? value
                : WHITESPACE.matcher(value).replaceAll(" ").trim();
        if (collapsed.length() <= MAX_DESCRIPTION_CHARS) return collapsed;
        return collapsed.substring(0, MAX_DESCRIPTION_CHARS - 1).trim() + "…";
    }

    private static boolean isNormalized(String value) {
        int length = value.length();
        if (Character.isWhitespace(value.charAt(0)) || Character.isWhitespace(value.charAt(length - 1))) {
            return false;
        }
        boolean previousSpace = false;
        for (int index = 0; index < length; index++) {
            char current = value.charAt(index);
            if (Character.isWhitespace(current)) {
                if (current != ' ' || previousSpace) return false;
                previousSpace = true;
            } else {
                previousSpace = false;
            }
        }
        return true;
    }

    /** Limpia una etiqueta: recorta, colapsa espacios, pasa a NFC y la acota de largo. */
    static String normalizeCategory(String value) {
        if (value == null || value.isEmpty()) return "";
        if (isNormalizedCategory(value)) return value;
        String nfc = Normalizer.normalize(value, Normalizer.Form.NFC);
        StringBuilder cleaned = new StringBuilder(Math.min(nfc.length(), MAX_CATEGORY_CHARS));
        boolean pendingSpace = false;
        for (int index = 0; index < nfc.length(); ) {
            int codePoint = nfc.codePointAt(index);
            index += Character.charCount(codePoint);
            if (Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)
                    || Character.isISOControl(codePoint)) {
                pendingSpace = cleaned.length() > 0;
                continue;
            }
            if (pendingSpace) {
                cleaned.append(' ');
                pendingSpace = false;
            }
            cleaned.appendCodePoint(codePoint);
        }
        String result = cleaned.toString();
        if (result.length() > MAX_CATEGORY_CHARS) {
            int cut = MAX_CATEGORY_CHARS;
            if (Character.isHighSurrogate(result.charAt(cut - 1))) cut--;
            result = result.substring(0, cut).trim();
        }
        return result;
    }

    private static boolean isNormalizedCategory(String value) {
        int length = value.length();
        if (length == 0 || length > MAX_CATEGORY_CHARS) return false;
        boolean previousSpace = false;
        for (int index = 0; index < length; index++) {
            char current = value.charAt(index);
            if (current == ' ') {
                if (index == 0 || index == length - 1 || previousSpace) return false;
                previousSpace = true;
            } else if (Character.isWhitespace(current) || Character.isSpaceChar(current)
                    || Character.isISOControl(current)) {
                return false;
            } else {
                previousSpace = false;
            }
        }
        return true;
    }

    /**
     * Lista inmutable de categorías limpias, sin duplicados (comparando sin mayúsculas,
     * tildes ni puntuación) y con tope {@link #MAX_CATEGORIES}. Se conserva el orden original y
     * la primera grafía de cada etiqueta.
     */
    static List<String> normalizeCategories(List<String> values) {
        if (values == null || values.isEmpty()) return Collections.emptyList();
        List<String> result = new ArrayList<>(Math.min(values.size(), MAX_CATEGORIES));
        Set<String> seen = new HashSet<>();
        for (String value : values) {
            String label = normalizeCategory(value);
            if (label.isEmpty()) continue;
            String key = fold(label);
            if (key.isEmpty()) key = label;
            if (!seen.add(key)) continue;
            result.add(label);
            if (result.size() >= MAX_CATEGORIES) break;
        }
        return result.isEmpty() ? Collections.emptyList() : Collections.unmodifiableList(result);
    }

    /**
     * Normaliza las categorías y comparte la lista resultante dentro de {@code categoryPool}
     * (local a un parseo o carga; no se guarda entre guías).
     */
    static List<String> normalizeAndInternCategories(
            List<String> values, Map<List<String>, List<String>> categoryPool) {
        return internCategories(normalizeCategories(values), categoryPool);
    }

    /**
     * Devuelve la misma lista si su contenido ya está en {@code categoryPool}. La lista recibida
     * debe ser inmutable y estar normalizada; sin pool se devuelve tal cual.
     */
    static List<String> internCategories(
            List<String> normalized, Map<List<String>, List<String>> categoryPool) {
        if (normalized == null || normalized.isEmpty()) return Collections.emptyList();
        if (categoryPool == null) return normalized;
        List<String> existing = categoryPool.get(normalized);
        if (existing != null) return existing;
        categoryPool.put(normalized, normalized);
        return normalized;
    }

    /** Une dos listas de categorías limpias y sin duplicados. */
    static List<String> mergeCategories(List<String> first, List<String> second) {
        if (first == null || first.isEmpty()) return normalizeCategories(second);
        if (second == null || second.isEmpty()) return normalizeCategories(first);
        List<String> combined = new ArrayList<>(first.size() + second.size());
        combined.addAll(first);
        combined.addAll(second);
        return normalizeCategories(combined);
    }

    /**
     * Clave de comparación de etiquetas: minúsculas sin tildes ni puntuación. También la usan
     * las equivalencias de géneros de {@link EpgCategories}.
     */
    static String fold(String value) {
        if (value == null || value.isEmpty()) return "";
        String decomposed = Normalizer.normalize(value, Normalizer.Form.NFD);
        StringBuilder result = new StringBuilder(decomposed.length());
        boolean pendingSpace = false;
        for (int index = 0; index < decomposed.length(); ) {
            int codePoint = decomposed.codePointAt(index);
            index += Character.charCount(codePoint);
            int type = Character.getType(codePoint);
            if (type == Character.NON_SPACING_MARK || type == Character.COMBINING_SPACING_MARK
                    || type == Character.ENCLOSING_MARK) {
                continue;
            }
            if (Character.isLetterOrDigit(codePoint)) {
                if (pendingSpace && result.length() > 0) result.append(' ');
                result.appendCodePoint(Character.toLowerCase(codePoint));
                pendingSpace = false;
            } else {
                pendingSpace = true;
            }
        }
        return result.toString();
    }
}
