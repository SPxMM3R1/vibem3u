package cl.streambox.tv;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Informe de señales de la TV (0.7.04, pedido del usuario «Haz solo la primera»: que la tele mida).
 *
 * <p>GitHub mide los respaldos desde EE. UU. y muchos paneles solo abren desde Chile. La TV es la
 * única que mide desde la casa: por cada versión que abre (URL directa pública, sin token) suma
 * en el día cuántas veces abrió, cuántas falló, el promedio hasta la imagen, los cortes y los
 * segundos vistos. Una vez al día {@link SignalReportSender} sube los días cerrados a Lista M3U
 * ({@code data/tv-reports/})
 * y el ranking de respaldos los usa. Sin nombres de canal, horas ni datos de la TV: solo conteos
 * por día y URL. Los resolutores, tokens y direcciones locales no se anotan.</p>
 *
 * <p>Sin Android (se prueba en JVM): recibe la carpeta y el día.</p>
 */
final class SignalReports {
    static final int SCHEMA = 1;
    /** Días cerrados que se guardan a la espera de subirlos (sin vincular, se descartan después). */
    static final int KEEP_DAYS = 7;
    /** Tope de señales distintas por día (una TV no zapea tanto; protege el archivo). */
    static final int MAX_URLS_PER_DAY = 400;
    private static final String[] TOKEN_MARKERS = {
            "/sunshine/", "access_token=", "token=", "serverkey", "sig=", "signature=", "hdnts=",
            "expires=",
    };

    private final File dir;
    private final Object lock = new Object();

    SignalReports(File filesDir) {
        this.dir = new File(filesDir, "signal_reports");
    }

    File directory() {
        return dir;
    }

    /** Día local de la TV (yyyy-MM-dd). */
    static String day(long millis, TimeZone zone) {
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
        format.setTimeZone(zone);
        return format.format(new Date(millis));
    }

    /** La URL si se puede anotar: http(s) pública, sin query, sin token y no local; si no, null. */
    static String reportableUrl(String url) {
        if (url == null || url.length() > 500) return null;
        URI uri;
        try {
            uri = URI.create(url.trim());
        } catch (IllegalArgumentException invalid) {
            return null;
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        String host = uri.getHost() == null ? "" : uri.getHost().toLowerCase(Locale.ROOT);
        if (!scheme.equals("http") && !scheme.equals("https")) return null;
        if (host.isEmpty() || uri.getRawQuery() != null || uri.getRawFragment() != null) return null;
        if (host.equals("localhost") || host.startsWith("127.") || host.startsWith("10.")
                || host.startsWith("192.168.") || host.endsWith(".local")) {
            return null;
        }
        String lowered = url.toLowerCase(Locale.ROOT);
        for (String marker : TOKEN_MARKERS) {
            if (lowered.contains(marker)) return null;
        }
        return url.trim();
    }

    /** Suma un intento terminado al día; los que nunca dieron imagen ni error (zapeo) no cuentan. */
    void record(PlaybackStartupMetrics.Sample sample, String day) throws IOException {
        if (sample == null) return;
        String url = reportableUrl(sample.sourceUrl);
        if (url == null) return;
        boolean opened = sample.firstFrameMs >= 0L;
        boolean failed = "failed".equals(sample.outcome) && !opened;
        if (!opened && !failed) return;
        synchronized (lock) {
            JSONObject document = read(fileFor(day));
            try {
                JSONObject signals = document.optJSONObject("senales");
                if (signals == null) {
                    signals = new JSONObject();
                    document.put("senales", signals);
                }
                JSONObject entry = signals.optJSONObject(url);
                if (entry == null) {
                    if (signals.length() >= MAX_URLS_PER_DAY) return;
                    entry = new JSONObject();
                    signals.put(url, entry);
                }
                if (opened) {
                    entry.put("abre", entry.optInt("abre") + 1);
                    entry.put("ms_total", entry.optLong("ms_total") + sample.firstFrameMs);
                    entry.put("cortes", entry.optInt("cortes") + Math.max(0, sample.rebuffers));
                    entry.put("visto_ms", entry.optLong("visto_ms") + Math.max(0, sample.playedMs));
                } else {
                    entry.put("falla", entry.optInt("falla") + 1);
                }
                document.put("schema", SCHEMA);
                document.put("fecha", day);
            } catch (JSONException error) {
                throw new IOException("No se pudo anotar la señal.", error);
            }
            write(fileFor(day), document.toString());
        }
    }

    /**
     * Días cerrados (anteriores a {@code today}) listos para subir, del más antiguo al más nuevo.
     * Los que pasaron {@link #KEEP_DAYS} se borran sin subir.
     */
    List<File> closedDays(String today) {
        File[] files = dir.listFiles((folder, name) -> name.matches("\\d{4}-\\d{2}-\\d{2}\\.json"));
        if (files == null) return Collections.emptyList();
        List<File> result = new ArrayList<>();
        for (File file : files) {
            String day = file.getName().substring(0, 10);
            if (day.compareTo(today) >= 0) continue;
            if (daysBetween(day, today) > KEEP_DAYS) {
                file.delete();
                continue;
            }
            result.add(file);
        }
        result.sort((a, b) -> a.getName().compareTo(b.getName()));
        return result;
    }

    /**
     * Documento que se sube: por URL, veces que abrió, que falló, promedio hasta la imagen (ms),
     * cortes y segundos vistos ({@code visto}). Null si el día no trae señales.
     */
    static String uploadDocument(String stored, String appVersion) throws JSONException {
        JSONObject source = new JSONObject(stored);
        JSONObject signals = source.optJSONObject("senales");
        if (signals == null || signals.length() == 0) return null;
        JSONObject out = new JSONObject();
        Iterator<String> urls = signals.keys();
        while (urls.hasNext()) {
            String url = urls.next();
            JSONObject entry = signals.getJSONObject(url);
            int opened = entry.optInt("abre");
            JSONObject value = new JSONObject()
                    .put("abre", opened)
                    .put("falla", entry.optInt("falla"))
                    .put("cortes", entry.optInt("cortes"));
            if (opened > 0) {
                value.put("ms", Math.round(entry.optLong("ms_total") / (double) opened));
                value.put("visto", Math.round(entry.optLong("visto_ms") / 1000.0));
            }
            out.put(url, value);
        }
        return new JSONObject()
                .put("schema", SCHEMA)
                .put("fecha", source.optString("fecha"))
                .put("app", "VibeM3U " + (appVersion == null ? "" : appVersion))
                .put("senales", out)
                .toString(2) + "\n";
    }

    static int daysBetween(String from, String to) {
        try {
            SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT);
            format.setTimeZone(TimeZone.getTimeZone("UTC"));
            long diff = format.parse(to).getTime() - format.parse(from).getTime();
            return (int) (diff / (24L * 60L * 60L * 1000L));
        } catch (java.text.ParseException invalid) {
            return Integer.MAX_VALUE;
        }
    }

    private File fileFor(String day) {
        return new File(dir, day + ".json");
    }

    private static JSONObject read(File file) {
        if (!file.isFile()) return new JSONObject();
        try {
            return new JSONObject(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
        } catch (IOException | JSONException unreadable) {
            return new JSONObject();
        }
    }

    private void write(File file, String text) throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Sin carpeta de informes.");
        File temp = new File(dir, file.getName() + ".tmp");
        try (Writer writer = new OutputStreamWriter(new FileOutputStream(temp), StandardCharsets.UTF_8)) {
            writer.write(text);
        }
        if (!temp.renameTo(file) && (!file.delete() || !temp.renameTo(file))) {
            temp.delete();
            throw new IOException("No se pudo guardar el informe.");
        }
    }
}
