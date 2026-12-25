package cl.streambox.tv;

import androidx.annotation.OptIn;
import androidx.media3.common.util.UnstableApi;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Etiquetas puras del selector: calidad, fps, país, proveedor y una
 * calidad por alto. Sin estado de la pantalla.
 */
@OptIn(markerClass = UnstableApi.class)
final class SelectorLabels {
    private SelectorLabels() {
    }

    /**
     * Barrido (0.6.56, mockups «D · 59.9 + INTERLACED» y «E · PROGRESSIVE» aprobados, y «que
     * ahí salgan solo los fps» en la línea técnica): la calidad sigue «1080p»; una señal
     * entrelazada muestra sus campos por segundo (29,97 → «59.9») y una etiqueta con recuadro
     * «INTERLACED» o «PROGRESSIVE» junto a la calidad grande y en el detalle de cada respaldo.
     */
    static String scanLabel(int height, boolean interlaced) {
        return height + "p";
    }

    /** Sobre este ritmo, el decodificador ya entrega campos: no hay señales entrelazadas de más de 30. */
    private static final float INTERLACED_FIELDS_MIN_FPS = 40f;

    /**
     * Entrelazada: campos por segundo, «59.9» (29,97) o «50» (25); si no, los cuadros reales.
     * Hay equipos (Chromecast 4K) que desentrelazan a un cuadro por campo, así que lo medido ya
     * son 50 o 60 y no se vuelve a duplicar. El 24 viene de {@code normalizeFrameRate}, que
     * agrupa ahí los 25 medidos.
     */
    static String fpsText(float fps, boolean interlaced) {
        if (!interlaced || fps <= 0) return MainState.trimDecimal(fps);
        float fields = fps >= INTERLACED_FIELDS_MIN_FPS ? fps : fps * 2f;
        if (Math.abs(fields - 60f) < 2.4f) return "59.9";
        if (Math.abs(fields - 50f) < 2.4f) return "50";
        return MainState.trimDecimal(Math.round(fields * 10f) / 10f);
    }

    static String qualityTitle(MainState.PlaybackOption option) {
        if (option.automatic) return "Auto";
        String label = option.label == null ? "" : option.label;
        int split = label.indexOf(" · ");
        return split > 0 ? label.substring(0, split) : label;
    }

    static String qualitySubtitle(MainState.PlaybackOption option) {
        if (option.automatic) return "";
        String label = option.label == null ? "" : option.label;
        int split = label.indexOf(" · ");
        return split > 0 ? label.substring(split + 3) : "";
    }

    /**
     * Id base estable de una calidad («Auto» o alto + bitrate), para restaurar el foco por id.
     * Dos pistas del mismo alto (Mega trae dos 1080) no comparten id si el bitrate difiere.
     */
    static String qualityItemId(MainState.PlaybackOption option) {
        if (option.automatic) return "quality:auto";
        if (option.quality != null) {
            return "quality:" + option.quality.height + ":" + option.quality.bitrate;
        }
        return "quality:" + option.label;
    }

    /**
     * Ids de calidad alineados con {@code options}, únicos y estables entre redibujos: si el
     * alto + bitrate aún se repite, la segunda aparición lleva sufijo «#2», la tercera «#3», etc.,
     * según el orden en que aparecen. Las opciones que no son calidad quedan en null.
     */
    static List<String> qualityItemIds(List<MainState.PlaybackOption> options) {
        List<String> ids = new ArrayList<>();
        if (options == null) return ids;
        Map<String, Integer> seen = new LinkedHashMap<>();
        for (MainState.PlaybackOption option : options) {
            if (option == null || option.sourceCandidate != null) {
                ids.add(null);
                continue;
            }
            String base = qualityItemId(option);
            Integer count = seen.get(base);
            int occurrence = count == null ? 1 : count + 1;
            seen.put(base, occurrence);
            ids.add(occurrence == 1 ? base : base + "#" + occurrence);
        }
        return ids;
    }

    /** Nombre del país de una versión TvVoo por su código («uk» → «Reino Unido»). */
    static String countryName(String code) {
        if (code == null || code.isEmpty()) return "";
        switch (code) {
            case "uk": return "Reino Unido";
            case "es": return "España";
            case "pt": return "Portugal";
            case "de": return "Alemania";
            case "fr": return "Francia";
            case "it": return "Italia";
            case "nl": return "Países Bajos";
            case "be": return "Bélgica";
            case "ar": return "Arabia";
            case "tr": return "Turquía";
            case "pl": return "Polonia";
            case "ro": return "Rumania";
            case "gr": return "Grecia";
            case "al": return "Albania";
            case "bg": return "Bulgaria";
            case "ru": return "Rusia";
            case "us": return "Estados Unidos";
            case "mx": return "México";
            case "at": return "Austria";
            case "ch": return "Suiza";
            default: return code.toUpperCase(Locale.ROOT);
        }
    }

    static String providerLabel(StreamResolver resolver) {
        String id = resolver == null ? "" : resolver.getId();
        if ("tvvoo".equalsIgnoreCase(id)) return "TvVoo";
        if ("highfly".equalsIgnoreCase(id)) return "Highfly";
        return AppStrings.isBlank(id) ? "" : id;
    }

    static boolean supportsSourceSelector(StreamResolver resolver) {
        if (resolver == null || AppStrings.isBlank(resolver.getId())) return false;
        String id = resolver.getId();
        return "tvvoo".equalsIgnoreCase(id) || "highfly".equalsIgnoreCase(id);
    }

    /**
     * Una calidad por resolución (0.6.62, pedido del usuario con foto de Mega, que trae dos pistas
     * 1080: «en la foto se ven 2», opción «1» = una sola pantalla por resolución). Queda la elegida
     * si es una de ellas; si no, la de mayor bitrate. «Auto» sigue usando todas.
     */
    static List<MainState.VideoTrackOption> onePerHeight(List<MainState.VideoTrackOption> qualities, MainState.VideoTrackOption selected) {
        Map<Integer, MainState.VideoTrackOption> best = new LinkedHashMap<>();
        for (MainState.VideoTrackOption quality : qualities) {
            MainState.VideoTrackOption kept = best.get(quality.height);
            if (kept == null || (kept != selected && (quality == selected || quality.bitrate > kept.bitrate))) {
                best.put(quality.height, quality);
            }
        }
        return best.size() == qualities.size() ? qualities : new ArrayList<>(best.values());
    }
}
