package cl.streambox.tv;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Lógica pura del selector de respaldos directos (2026-12-05): lee lo declarado en la lista
 * maestra, cuenta los segmentos de la lista de medios, calcula kbps y decide si una medición
 * en RAM sigue vigente. Sin red ni Android para poder probarla en JUnit.
 */
final class DirectPulse {
    /** Lo medido (o declarado) se reutiliza al reabrir el menú dentro de este tiempo. */
    static final long CACHE_MILLIS = 10L * 60L * 1000L;
    /** Prefijo del segmento que alcanza para leer el SPS (mismo tope que pidió el issue). */
    static final int PROBE_MAX_BYTES = 256 * 1024;
    static final String PROBE_RANGE = "bytes=0-262143";

    static final class Segment {
        final String reference;
        final double seconds;

        Segment(String reference, double seconds) {
            this.reference = reference;
            this.seconds = seconds;
        }
    }

    static final class Variant {
        final String reference;
        final long bandwidth;
        final int height;
        final float fps;
        final String codec;

        Variant(String reference, long bandwidth, int height, float fps, String codec) {
            this.reference = reference;
            this.bandwidth = bandwidth;
            this.height = height;
            this.fps = fps;
            this.codec = codec;
        }
    }

    private DirectPulse() {
    }

    /** Variantes declaradas en la lista maestra, en el orden del archivo. */
    static List<Variant> variants(List<String> lines) {
        List<Variant> result = new ArrayList<>();
        if (lines == null) return result;
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index).trim();
            if (!line.toUpperCase(Locale.ROOT).startsWith("#EXT-X-STREAM-INF:")) continue;
            Map<String, String> attributes = attributes(line);
            String reference = null;
            for (int next = index + 1; next < lines.size(); next++) {
                String value = lines.get(next).trim();
                if (value.isEmpty() || value.startsWith("#")) continue;
                reference = value;
                break;
            }
            if (reference == null) continue;
            result.add(new Variant(
                    reference,
                    positiveLong(attributes.get("BANDWIDTH")),
                    height(attributes.get("RESOLUTION")),
                    frameRate(attributes.get("FRAME-RATE")),
                    codec(attributes.get("CODECS"))
            ));
        }
        return result;
    }

    /** Segmentos de la lista de medios con su duración EXTINF; ignora los que no la declaran. */
    static List<Segment> segments(List<String> lines) {
        List<Segment> result = new ArrayList<>();
        if (lines == null) return result;
        double pending = -1;
        for (String line : lines) {
            String value = line.trim();
            if (value.toUpperCase(Locale.ROOT).startsWith("#EXTINF:")) {
                try {
                    pending = Double.parseDouble(value.substring(8).split(",")[0].trim());
                } catch (NumberFormatException ignored) {
                    pending = -1;
                }
            } else if (!value.isEmpty() && !value.startsWith("#") && pending > 0) {
                result.add(new Segment(value, pending));
                pending = -1;
            }
        }
        return result;
    }

    /** kbps = bytes × 8 / duración declarada; 0 si falta el largo o la duración. */
    static int kbps(long contentLengthBytes, double durationSeconds) {
        if (contentLengthBytes <= 0 || durationSeconds <= 0) return 0;
        double kbps = contentLengthBytes * 8.0 / durationSeconds / 1000.0;
        if (!Double.isFinite(kbps) || kbps <= 0) return 0;
        return (int) Math.min(Integer.MAX_VALUE, Math.round(kbps));
    }

    /** Vigente si se midió hace menos de {@link #CACHE_MILLIS} (y el reloj no retrocedió). */
    static boolean isFresh(long measuredAtMillis, long nowMillis) {
        if (measuredAtMillis <= 0 || nowMillis < measuredAtMillis) return false;
        return nowMillis - measuredAtMillis < CACHE_MILLIS;
    }

    /** «H.264» / «H.265» para lo que declara CODECS o devuelve {@link VideoSampleInfo}. */
    static String codecLabel(String codec) {
        if (codec == null) return "";
        String lower = codec.trim().toLowerCase(Locale.ROOT);
        if (lower.isEmpty()) return "";
        if (lower.startsWith("avc") || lower.startsWith("h264") || lower.contains("avc")) {
            return "H.264";
        }
        if (lower.startsWith("hvc") || lower.startsWith("hev") || lower.startsWith("h265")
                || lower.contains("hevc")) {
            return "H.265";
        }
        if (lower.startsWith("av01") || lower.startsWith("av1")) return "AV1";
        if (lower.startsWith("vp09") || lower.startsWith("vp9")) return "VP9";
        return codec.trim().toUpperCase(Locale.ROOT);
    }

    private static Map<String, String> attributes(String line) {
        int colon = line.indexOf(':');
        if (colon < 0) return Collections.emptyMap();
        List<String> parts = splitAttributes(line.substring(colon + 1));
        Map<String, String> result = new LinkedHashMap<>();
        for (String part : parts) {
            int equals = part.indexOf('=');
            if (equals <= 0) continue;
            String key = part.substring(0, equals).trim().toUpperCase(Locale.ROOT);
            String value = part.substring(equals + 1).trim();
            if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
                value = value.substring(1, value.length() - 1);
            }
            result.put(key, value);
        }
        return result;
    }

    /** Separa por comas de primer nivel: CODECS trae comas dentro de sus comillas. */
    private static List<String> splitAttributes(String body) {
        List<String> result = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int index = 0; index < body.length(); index++) {
            char value = body.charAt(index);
            if (value == '"') {
                quoted = !quoted;
                current.append(value);
            } else if (value == ',' && !quoted) {
                result.add(current.toString());
                current.setLength(0);
            } else {
                current.append(value);
            }
        }
        result.add(current.toString());
        return result;
    }

    private static long positiveLong(String value) {
        if (value == null || value.isEmpty()) return 0L;
        try {
            return Math.max(0L, Long.parseLong(value.trim()));
        } catch (NumberFormatException invalid) {
            return 0L;
        }
    }

    private static int height(String resolution) {
        if (resolution == null) return 0;
        int split = resolution.toLowerCase(Locale.ROOT).indexOf('x');
        if (split <= 0) return 0;
        try {
            int height = Integer.parseInt(resolution.substring(split + 1).trim());
            return height >= 16 && height <= 8192 ? height : 0;
        } catch (NumberFormatException invalid) {
            return 0;
        }
    }

    private static float frameRate(String value) {
        if (value == null || value.isEmpty()) return 0f;
        try {
            float fps = Float.parseFloat(value.trim());
            return fps > 0f && fps <= 240f ? fps : 0f;
        } catch (NumberFormatException invalid) {
            return 0f;
        }
    }

    private static String codec(String codecs) {
        if (codecs == null || codecs.isEmpty()) return "";
        for (String token : codecs.split(",")) {
            String lower = token.trim().toLowerCase(Locale.ROOT);
            if (lower.startsWith("avc") || lower.startsWith("h264")) return "h264";
            if (lower.startsWith("hvc") || lower.startsWith("hev") || lower.startsWith("h265")) {
                return "hevc";
            }
            if (lower.startsWith("av01")) return "av1";
            if (lower.startsWith("vp09")) return "vp9";
        }
        return "";
    }
}
