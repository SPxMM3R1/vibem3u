package cl.streambox.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Envío de los informes de cierre guardados por {@link CrashReports} (#110): unos
 * {@link CrashReports#SEND_DELAY_MS} después del primer canal abierto, en un hilo de fondo y solo
 * si esta TV está vinculada a GitHub. Sin spam: la misma firma no se reenvía en 7 días, máximo 3
 * issues por día y un pendiente se borra tras 5 fallos. El 401 se renueva con el mismo flujo de la
 * papelera ({@link GitHubChannelTrash#requestWithRenewal}); ningún token vive en el APK.
 */
final class CrashReportSender {
    private static final AtomicBoolean SCHEDULED = new AtomicBoolean(false);
    private static final String PREFS = "crash_reports_send";
    private static final String KEY_SIGNATURES = "sent_signatures";
    private static final String KEY_SENT_TIMES = "sent_times";
    private static final String KEY_FAILURE_PREFIX = "send_failures_";
    static final String ISSUES_URL = "https://api.github.com/repos/SPxMM3R1/vibem3u/issues";
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final int MAX_RESPONSE_BYTES = 512 * 1024;

    private CrashReportSender() {
    }

    /** Programa el envío una sola vez por proceso; lo llama el primer cuadro del canal. */
    static void schedule(Context context) {
        if (context == null) return;
        if (!SCHEDULED.compareAndSet(false, true)) return;
        Context appContext = context.getApplicationContext();
        Thread sender = new Thread(() -> {
            try {
                Thread.sleep(CrashReports.SEND_DELAY_MS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                SCHEDULED.set(false);
                return;
            }
            sendPending(appContext);
        }, "crash-report-send");
        sender.setDaemon(true);
        sender.start();
    }

    private static void sendPending(Context context) {
        try {
            File crashDir = CrashReports.pendingDir(context.getFilesDir());
            List<File> pending = CrashReports.listPending(crashDir);
            if (pending.isEmpty()) return;

            GitHubCredentialStore store = new GitHubCredentialStore(context);
            if (!store.linked()) {
                Log.i(CrashReports.LOG_TAG, "informe de cierre guardado (sin GitHub vinculado)");
                return;
            }

            SharedPreferences preferences =
                    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            OkHttpClient client = SharedHttpClient.get().newBuilder()
                    .callTimeout(20, TimeUnit.SECONDS)
                    .followRedirects(false)
                    .build();
            GitHubChannelTrash github = new GitHubChannelTrash(client);

            // Serializar con la papelera (misma llave): dos 401 no deben rotar el mismo
            // refresh token a la vez.
            synchronized (GitHubCredentialStore.AUTH_LOCK) {
                GitHubCredentialStore.Credentials credentials = store.credentials();
                if (credentials == null) {
                    Log.i(CrashReports.LOG_TAG, "informe de cierre guardado (sin GitHub vinculado)");
                    return;
                }
                for (File file : pending) {
                    if (!file.isFile()) continue;
                    String report;
                    try {
                        report = CrashReports.readReport(file);
                    } catch (IOException unreadable) {
                        discardIfExhausted(preferences, file);
                        continue;
                    }
                    String signature = CrashReports.signatureFromReport(report);
                    long nowMillis = System.currentTimeMillis();
                    if (CrashReports.hasSentSignatureWithin(
                            readSignatures(preferences), signature, nowMillis)) {
                        clearFailures(preferences, file);
                        file.delete();
                        continue;
                    }
                    if (CrashReports.dailyLimitReached(readSentTimes(preferences), nowMillis)) {
                        break;
                    }
                    if (CrashReports.shouldDiscardAfterFailures(readFailures(preferences, file))) {
                        clearFailures(preferences, file);
                        file.delete();
                        continue;
                    }
                    String title = CrashReports.titleFromReport(report);
                    String body = CrashReports.issueBody(report, BuildConfig.VERSION_NAME);
                    long[] issueNumber = {-1L};
                    try {
                        credentials = github.requestWithRenewal(credentials, rotated -> {
                            try {
                                store.save(rotated);
                            } catch (java.security.GeneralSecurityException saveError) {
                                throw new IOException(
                                        "No se pudo guardar la renovación de GitHub.", saveError);
                            }
                        }, token -> issueNumber[0] =
                                createIssue(client, ISSUES_URL, token, title, body));
                    } catch (GitHubChannelTrash.ReauthorizationRequiredException reauthorizationRequired) {
                        // La renovación quedó descartada: los pendientes esperan otra vinculación.
                        store.clear();
                        Log.i(CrashReports.LOG_TAG,
                                "informe de cierre guardado (sin GitHub vinculado)");
                        break;
                    } catch (IOException failed) {
                        discardIfExhausted(preferences, file);
                        continue;
                    }
                    recordSent(preferences, signature, System.currentTimeMillis());
                    clearFailures(preferences, file);
                    file.delete();
                    Log.i(CrashReports.LOG_TAG, "informe de cierre enviado #" + issueNumber[0]);
                }
            }
        } catch (Throwable ignored) {
            // Enviar el informe nunca debe tumbar la app que ya abrió.
        }
    }

    /** Crea el issue del informe; devuelve su número. Un 401 pide renovación al llamador. */
    static long createIssue(OkHttpClient client, String issuesUrl, String token,
            String title, String body) throws IOException {
        if (client == null || AppStrings.isBlank(issuesUrl) || AppStrings.isBlank(token)) {
            throw new IOException("Sin datos para enviar el informe de cierre.");
        }
        JSONObject payload;
        try {
            payload = new JSONObject().put("title", title).put("body", body);
        } catch (JSONException invalid) {
            throw new IOException("No se pudo armar el informe de cierre.", invalid);
        }
        Request request = new Request.Builder()
                .url(issuesUrl)
                .header("Accept", "application/vnd.github+json")
                .header("Authorization", "Bearer " + token)
                .header("X-GitHub-Api-Version", "2022-11-28")
                .post(RequestBody.create(payload.toString(), JSON))
                .build();
        try (Response response = client.newCall(request).execute()) {
            if (response.code() == 401) {
                throw new GitHubChannelTrash.InvalidAccessTokenException();
            }
            if (response.code() != 201 && response.code() != 200) {
                throw new IOException("GitHub respondió HTTP " + response.code() + ".");
            }
            ResponseBody responseBody = response.body();
            if (responseBody == null) throw new IOException("GitHub no respondió.");
            if (responseBody.contentLength() > MAX_RESPONSE_BYTES) {
                throw new IOException("Respuesta de GitHub demasiado grande.");
            }
            byte[] bytes = responseBody.bytes();
            if (bytes.length > MAX_RESPONSE_BYTES) {
                throw new IOException("Respuesta de GitHub demasiado grande.");
            }
            try {
                long number = new JSONObject(
                        new String(bytes, StandardCharsets.UTF_8)).optLong("number", -1L);
                if (number <= 0L) throw new IOException("GitHub no entregó el número del issue.");
                return number;
            } catch (JSONException invalid) {
                throw new IOException("GitHub devolvió una respuesta no válida.");
            }
        }
    }

    // ---- Historial de envíos y fallos (las reglas puras viven en CrashReports) ----

    private static void recordSent(SharedPreferences preferences, String signature, long nowMillis) {
        Map<String, Long> signatures = readSignatures(preferences);
        Iterator<Map.Entry<String, Long>> signatureIt = signatures.entrySet().iterator();
        while (signatureIt.hasNext()) {
            long sentAt = signatureIt.next().getValue();
            if (!(sentAt <= nowMillis && nowMillis - sentAt < CrashReports.SIGNATURE_WINDOW_MS)) {
                signatureIt.remove();
            }
        }
        signatures.put(signature, nowMillis);

        List<Long> sentTimes = new ArrayList<>();
        for (Long sentAt : readSentTimes(preferences)) {
            if (sentAt <= nowMillis && nowMillis - sentAt < CrashReports.SIGNATURE_WINDOW_MS) {
                sentTimes.add(sentAt);
            }
        }
        sentTimes.add(nowMillis);

        StringBuilder signatureText = new StringBuilder();
        for (Map.Entry<String, Long> entry : signatures.entrySet()) {
            if (signatureText.length() > 0) signatureText.append(',');
            signatureText.append(entry.getKey()).append('=').append(entry.getValue());
        }
        StringBuilder timesText = new StringBuilder();
        for (Long sentAt : sentTimes) {
            if (timesText.length() > 0) timesText.append(',');
            timesText.append(sentAt.longValue());
        }
        preferences.edit()
                .putString(KEY_SIGNATURES, signatureText.toString())
                .putString(KEY_SENT_TIMES, timesText.toString())
                .commit();
    }

    private static Map<String, Long> readSignatures(SharedPreferences preferences) {
        Map<String, Long> signatures = new LinkedHashMap<>();
        String raw = preferences.getString(KEY_SIGNATURES, null);
        if (raw == null || raw.isEmpty()) return signatures;
        for (String part : raw.split(",")) {
            int separator = part.lastIndexOf('=');
            if (separator <= 0) continue;
            try {
                signatures.put(part.substring(0, separator),
                        Long.parseLong(part.substring(separator + 1)));
            } catch (NumberFormatException ignored) {
                // Una entrada rota no debe tapar el resto del historial.
            }
        }
        return signatures;
    }

    private static List<Long> readSentTimes(SharedPreferences preferences) {
        List<Long> sentTimes = new ArrayList<>();
        String raw = preferences.getString(KEY_SENT_TIMES, null);
        if (raw == null || raw.isEmpty()) return sentTimes;
        for (String part : raw.split(",")) {
            try {
                sentTimes.add(Long.parseLong(part.trim()));
            } catch (NumberFormatException ignored) {
                // Ídem: se ignora la entrada y se conserva el resto.
            }
        }
        return sentTimes;
    }

    private static String failureKey(File file) {
        return KEY_FAILURE_PREFIX + CrashReports.pendingMillis(file);
    }

    private static int readFailures(SharedPreferences preferences, File file) {
        return preferences.getInt(failureKey(file), 0);
    }

    private static void clearFailures(SharedPreferences preferences, File file) {
        preferences.edit().remove(failureKey(file)).commit();
    }

    /** Suma un fallo al pendiente; al llegar al tope lo borra (regla en CrashReports). */
    private static void discardIfExhausted(SharedPreferences preferences, File file) {
        String key = failureKey(file);
        int failures = preferences.getInt(key, 0) + 1;
        if (CrashReports.shouldDiscardAfterFailures(failures)) {
            preferences.edit().remove(key).commit();
            file.delete();
        } else {
            preferences.edit().putInt(key, failures).commit();
        }
    }
}
