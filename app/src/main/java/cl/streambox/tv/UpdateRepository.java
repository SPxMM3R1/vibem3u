package cl.streambox.tv;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import okhttp3.Call;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

final class UpdateRepository {
    private static final URI LATEST_RELEASE_URI =
            URI.create("https://api.github.com/repos/SPxMM3R1/vibem3u/releases/latest");
    private static final String RELEASE_PATH_PREFIX =
            "/SPxMM3R1/vibem3u/releases/download/";
    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 30_000;
    /**
     * Tope total por pedido vía {@code callTimeout} de OkHttp (issue #112):
     * 20 s para la consulta del release y 10 min para la descarga del APK.
     */
    static final long LATEST_CALL_TIMEOUT_MS = 20_000L;
    static final long DOWNLOAD_CALL_TIMEOUT_MS = 10L * 60L * 1000L;
    /** Velocidad mínima: si en una ventana así llegan menos bytes, se corta (#109/#112). */
    static final long SLOW_WINDOW_MS = 30_000L;
    static final long MIN_SLOW_WINDOW_BYTES = 64L * 1024L;
    private static final int MAX_JSON_BYTES = 1_000_000;
    private static final long MAX_APK_BYTES = 250L * 1024L * 1024L;
    private static final String USER_AGENT = "VibeM3U-Android-TV";

    /**
     * Los dos clientes que usa la clase, creados una vez en el constructor (#119):
     * antes cada pedido derivaba uno nuevo con {@code newBuilder()}.
     */
    private final OkHttpClient latestClient;
    private final OkHttpClient downloadClient;
    private final URI latestReleaseUri;
    private final long downloadCallTimeoutMs;
    private final long slowWindowMs;
    private final long minSlowWindowBytes;
    private final boolean validateReleaseUris;

    interface ProgressListener {
        void onProgress(int percent);
    }

    UpdateRepository() {
        this(
                SharedHttpClient.get(),
                LATEST_RELEASE_URI,
                LATEST_CALL_TIMEOUT_MS,
                DOWNLOAD_CALL_TIMEOUT_MS,
                SLOW_WINDOW_MS,
                MIN_SLOW_WINDOW_BYTES,
                true
        );
    }

    /**
     * Constructor de pruebas contra un servidor local (MockWebServer): admite la
     * dirección local sin la validación de release de GitHub y acorta la ventana
     * de velocidad mínima para no esperar los 30 s reales. Nunca lo usa producción.
     */
    UpdateRepository(OkHttpClient client, URI latestReleaseUri, long slowWindowMs) {
        this(
                client,
                latestReleaseUri,
                LATEST_CALL_TIMEOUT_MS,
                DOWNLOAD_CALL_TIMEOUT_MS,
                slowWindowMs,
                MIN_SLOW_WINDOW_BYTES,
                false
        );
    }

    private UpdateRepository(
            OkHttpClient client,
            URI latestReleaseUri,
            long latestCallTimeoutMs,
            long downloadCallTimeoutMs,
            long slowWindowMs,
            long minSlowWindowBytes,
            boolean validateReleaseUris
    ) {
        // Consulta del release: tope total de {@code latestCallTimeoutMs} y
        // redirecciones automáticas. Descarga: sin seguimiento automático (los
        // saltos se siguen a mano en {@link #openFollowingRedirects}); su plazo
        // restante por salto va por llamada, sobre este mismo cliente.
        this.latestClient = buildClient(client, latestCallTimeoutMs, true);
        this.downloadClient = buildClient(client, downloadCallTimeoutMs, false);
        this.latestReleaseUri = latestReleaseUri;
        this.downloadCallTimeoutMs = downloadCallTimeoutMs;
        this.slowWindowMs = slowWindowMs;
        this.minSlowWindowBytes = minSlowWindowBytes;
        this.validateReleaseUris = validateReleaseUris;
    }

    File completedApk(File cacheDirectory) {
        return new File(
                new File(cacheDirectory, "updates"),
                "VibeM3U-update.apk"
        );
    }

    UpdateInfo findAvailableUpdate(String currentVersionName) throws Exception {
        Request request = requestBuilder(latestReleaseUri)
                .header("Accept", "application/vnd.github+json")
                .header("X-GitHub-Api-Version", "2022-11-28")
                .build();
        String response;
        try (Response httpResponse = latestClient.newCall(request).execute()) {
            if (httpResponse.code() != 200) {
                throw new IOException("GitHub respondió " + httpResponse.code() + ".");
            }
            ResponseBody body = httpResponse.body();
            if (body == null) throw new IOException("GitHub no entregó la respuesta.");
            response = readLimitedText(body.byteStream(), MAX_JSON_BYTES);
        }

        JSONObject release = new JSONObject(response);
        if (release.optBoolean("draft") || release.optBoolean("prerelease")) return null;

        String tagName = release.optString("tag_name", "").trim();
        String versionName = normalizeVersion(tagName);
        if (versionName.isEmpty() || !isNewerVersion(versionName, currentVersionName)) {
            return null;
        }

        String expectedAssetName = "VibeM3U-" + tagName + ".apk";
        JSONArray assets = release.optJSONArray("assets");
        if (assets == null) throw new IOException("La versión no contiene un APK.");

        for (int index = 0; index < assets.length(); index++) {
            JSONObject asset = assets.optJSONObject(index);
            if (asset == null || !expectedAssetName.equals(asset.optString("name"))) continue;

            URI downloadUri = URI.create(asset.getString("browser_download_url"));
            validateReleaseUri(downloadUri);
            return new UpdateInfo(
                    tagName,
                    versionName,
                    downloadUri,
                    Math.max(0, asset.optLong("size", 0))
            );
        }
        throw new IOException("No se encontró " + expectedAssetName + ".");
    }

    File download(UpdateInfo update, File cacheDirectory, ProgressListener listener)
            throws Exception {
        validateReleaseUri(update.getDownloadUri());
        File updateDirectory = new File(cacheDirectory, "updates");
        if (!updateDirectory.exists() && !updateDirectory.mkdirs()) {
            throw new IOException("No se pudo crear la carpeta de actualización.");
        }

        File partial = new File(updateDirectory, "VibeM3U-update.apk.part");
        File completed = completedApk(cacheDirectory);
        if (partial.exists() && !partial.delete()) {
            throw new IOException("No se pudo limpiar la descarga anterior.");
        }

        long total = 0L;
        try (Response response = openFollowingRedirects(update.getDownloadUri())) {
            if (response.code() != 200) {
                throw new IOException("La descarga respondió " + response.code() + ".");
            }
            ResponseBody responseBody = response.body();
            if (responseBody == null) throw new IOException("La descarga no entregó el archivo.");

            long contentLength = responseBody.contentLength();
            if (contentLength <= 0) contentLength = update.getSizeBytes();
            if (contentLength > MAX_APK_BYTES) {
                throw new IOException("El APK supera el tamaño máximo permitido.");
            }

            int lastPercent = -1;
            long windowStartNanos = System.nanoTime();
            long windowBytes = 0L;
            try (InputStream input = new BufferedInputStream(responseBody.byteStream());
                 FileOutputStream output = new FileOutputStream(partial)) {
                byte[] buffer = new byte[32 * 1024];
                int read;
                while ((read = input.read(buffer)) != -1) {
                    output.write(buffer, 0, read);
                    total += read;
                    windowBytes += read;
                    if (total > MAX_APK_BYTES) {
                        throw new IOException("El APK supera el tamaño máximo permitido.");
                    }
                    long elapsedMs = TimeUnit.NANOSECONDS.toMillis(
                            System.nanoTime() - windowStartNanos);
                    if (elapsedMs >= slowWindowMs) {
                        if (windowBytes < minSlowWindowBytes) {
                            throw new IOException("Descarga demasiado lenta.");
                        }
                        windowStartNanos = System.nanoTime();
                        windowBytes = 0L;
                    }
                    if (contentLength > 0) {
                        int percent = (int) Math.min(100, (total * 100L) / contentLength);
                        if (percent != lastPercent) {
                            lastPercent = percent;
                            listener.onProgress(percent);
                        }
                    }
                }
                output.getFD().sync();
            }
        }

        if (total <= 0) {
            partial.delete();
            throw new IOException("GitHub entregó un archivo vacío.");
        }
        if (completed.exists() && !completed.delete()) {
            partial.delete();
            throw new IOException("No se pudo reemplazar la actualización anterior.");
        }
        if (!partial.renameTo(completed)) {
            partial.delete();
            throw new IOException("No se pudo finalizar la descarga.");
        }
        listener.onProgress(100);
        return completed;
    }

    static boolean isNewerVersion(String candidate, String current) {
        int[] candidateParts = numericParts(candidate);
        int[] currentParts = numericParts(current);
        // Puente de la 0.7.9: 0.7.0–0.7.9 salieron sin el formato de dos dígitos en
        // el tercer número, así que 0.7.01 se leía como menor que 0.7.9. En la serie
        // 0.7, la versión con dos o más dígitos le gana siempre a la de un dígito.
        if (isSeries07(candidateParts) && isSeries07(currentParts)) {
            int candidateDigits = thirdNumberDigits(candidate);
            int currentDigits = thirdNumberDigits(current);
            if (candidateDigits >= 2 && currentDigits == 1) return true;
            if (candidateDigits == 1 && currentDigits >= 2) return false;
        }
        int length = Math.max(candidateParts.length, currentParts.length);
        for (int index = 0; index < length; index++) {
            int candidatePart = index < candidateParts.length ? candidateParts[index] : 0;
            int currentPart = index < currentParts.length ? currentParts[index] : 0;
            if (candidatePart != currentPart) return candidatePart > currentPart;
        }
        return false;
    }

    private static int[] numericParts(String version) {
        String normalized = normalizeVersion(version);
        String stable = normalized.split("-", 2)[0];
        String[] pieces = stable.split("\\.");
        int[] result = new int[pieces.length];
        for (int index = 0; index < pieces.length; index++) {
            String digits = pieces[index].replaceAll("[^0-9].*$", "");
            if (digits.isEmpty()) return new int[]{0};
            try {
                result[index] = Integer.parseInt(digits);
            } catch (NumberFormatException ignored) {
                return new int[]{0};
            }
        }
        return result;
    }

    private static boolean isSeries07(int[] parts) {
        return parts.length >= 2 && parts[0] == 0 && parts[1] == 7;
    }

    private static int thirdNumberDigits(String version) {
        String normalized = normalizeVersion(version);
        String stable = normalized.split("-", 2)[0];
        String[] pieces = stable.split("\\.");
        if (pieces.length < 3) return -1;
        String digits = pieces[2].replaceAll("[^0-9].*$", "");
        return digits.isEmpty() ? -1 : digits.length();
    }

    private static String normalizeVersion(String version) {
        if (version == null) return "";
        String normalized = version.trim().toLowerCase(Locale.ROOT);
        return normalized.startsWith("v") ? normalized.substring(1) : normalized;
    }

    private void validateReleaseUri(URI uri) throws IOException {
        if (!validateReleaseUris) return;
        if (!"https".equalsIgnoreCase(uri.getScheme())
                || !"github.com".equalsIgnoreCase(uri.getHost())
                || uri.getPath() == null
                || !uri.getPath().startsWith(RELEASE_PATH_PREFIX)
                || !uri.getPath().endsWith(".apk")) {
            throw new IOException("GitHub entregó una dirección de descarga no válida.");
        }
    }

    /**
     * Sigue las redirecciones a mano, igual que antes: solo HTTPS y con un tope de
     * saltos. OkHttp queda con el seguimiento automático apagado para no perder
     * ese control ni el {@code User-Agent} en cada salto.
     */
    private Response openFollowingRedirects(URI initialUri) throws Exception {
        URI current = initialUri;
        long deadlineNanos = System.nanoTime()
                + TimeUnit.MILLISECONDS.toNanos(Math.max(1L, downloadCallTimeoutMs));
        for (int redirect = 0; redirect < 6; redirect++) {
            long remainingMs = Math.max(
                    1L,
                    TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime()));
            // El plazo restante reemplaza el {@code callTimeout} del cliente de
            // descarga en esta llamada (#119): así el plazo total se mantiene entre
            // saltos sin construir un cliente nuevo por salto.
            Call call = downloadClient.newCall(requestBuilder(current).build());
            call.timeout().timeout(remainingMs, TimeUnit.MILLISECONDS);
            Response response = call.execute();
            int status = response.code();
            if (status < 300 || status >= 400) return response;

            String location = response.header("Location");
            response.close();
            if (location == null || AppStrings.isBlank(location)) {
                throw new IOException("GitHub redirigió la descarga sin destino.");
            }
            current = current.resolve(location);
            if (validateReleaseUris && !"https".equalsIgnoreCase(current.getScheme())) {
                throw new IOException("GitHub intentó usar una descarga insegura.");
            }
        }
        throw new IOException("Demasiadas redirecciones al descargar.");
    }

    private static OkHttpClient buildClient(
            OkHttpClient base,
            long callTimeoutMs,
            boolean followRedirects
    ) {
        return base.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .readTimeout(READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                .callTimeout(Math.max(1L, callTimeoutMs), TimeUnit.MILLISECONDS)
                .followRedirects(followRedirects)
                .followSslRedirects(followRedirects)
                .build();
    }

    private static Request.Builder requestBuilder(URI uri) {
        return new Request.Builder()
                .url(uri.toString())
                .get()
                .header("User-Agent", USER_AGENT);
    }

    private static String readLimitedText(InputStream input, int limit) throws IOException {
        StringBuilder result = new StringBuilder();
        int total = 0;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(input, StandardCharsets.UTF_8))) {
            char[] buffer = new char[4096];
            int read;
            while ((read = reader.read(buffer)) != -1) {
                total += read;
                if (total > limit) throw new IOException("Respuesta de GitHub demasiado grande.");
                result.append(buffer, 0, read);
            }
        }
        return result.toString();
    }
}
