package cl.streambox.tv;

import android.content.Context;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Anota y sube el informe de señales de la TV ({@link SignalReports}, 0.7.04).
 *
 * <p>Anotar corre en un hilo propio (nunca en el de la UI). Subir: una vez por proceso, unos
 * minutos después del primer canal abierto y solo si la TV está vinculada a GitHub (mismo OAuth
 * y renovación que la papelera y los informes de cierre). Cada día cerrado va como un archivo a
 * {@code data/tv-reports/} de Lista M3U; el workflow «Informes de señales de la TV» lo suma a
 * {@code backups.json} y lo borra.</p>
 */
final class SignalReportSender {
    static final String LOG_TAG = "VibeM3U-Senales";
    static final String CONTENTS_URL =
            "https://api.github.com/repos/" + GitHubChannelTrash.REPOSITORY + "/contents/data/tv-reports/";
    /** Espera tras el primer canal: no compite con el arranque ni con el informe de cierre. */
    static final long SEND_DELAY_MS = 3L * 60L * 1000L;
    private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
    private static final AtomicBoolean SCHEDULED = new AtomicBoolean(false);
    private static final ExecutorService RECORDER = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "signal-reports");
        thread.setDaemon(true);
        return thread;
    });

    private SignalReportSender() {
    }

    /** Anota un intento terminado fuera del hilo de la UI. */
    static void record(SignalReports reports, PlaybackStartupMetrics.Sample sample) {
        if (reports == null || sample == null || SignalReports.reportableUrl(sample.sourceUrl) == null) return;
        String day = SignalReports.day(System.currentTimeMillis(), TimeZone.getDefault());
        try {
            RECORDER.execute(() -> {
                try {
                    reports.record(sample, day);
                } catch (IOException | RuntimeException ignored) {
                    // Solo se pierde una muestra.
                }
            });
        } catch (RejectedExecutionException ignored) {
            // Proceso cerrándose.
        }
    }

    /** Programa la subida una vez por proceso; lo llama el primer cuadro del canal. */
    static void schedule(Context context, SignalReports reports) {
        if (context == null || reports == null || !SCHEDULED.compareAndSet(false, true)) return;
        Context appContext = context.getApplicationContext();
        Thread sender = new Thread(() -> {
            try {
                Thread.sleep(SEND_DELAY_MS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                SCHEDULED.set(false);
                return;
            }
            sendClosedDays(appContext, reports);
        }, "signal-report-send");
        sender.setDaemon(true);
        sender.start();
    }

    private static void sendClosedDays(Context context, SignalReports reports) {
        try {
            String today = SignalReports.day(System.currentTimeMillis(), TimeZone.getDefault());
            List<File> days = reports.closedDays(today);
            if (days.isEmpty()) return;
            GitHubCredentialStore store = new GitHubCredentialStore(context);
            if (!store.linked()) {
                Log.i(LOG_TAG, "informe de señales guardado (sin GitHub vinculado)");
                return;
            }
            OkHttpClient client = SharedHttpClient.get().newBuilder()
                    .callTimeout(20, TimeUnit.SECONDS)
                    .followRedirects(false)
                    .build();
            GitHubChannelTrash github = new GitHubChannelTrash(client);
            synchronized (GitHubCredentialStore.AUTH_LOCK) {
                GitHubCredentialStore.Credentials credentials = store.credentials();
                if (credentials == null) return;
                for (File file : days) {
                    String document;
                    try {
                        document = SignalReports.uploadDocument(
                                new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8),
                                BuildConfig.VERSION_NAME);
                    } catch (IOException | JSONException unreadable) {
                        file.delete();
                        continue;
                    }
                    if (document == null) {
                        file.delete();
                        continue;
                    }
                    String day = file.getName().substring(0, 10);
                    String name = fileName(day, new SecureRandom().nextInt(1 << 24));
                    try {
                        credentials = github.requestWithRenewal(credentials, rotated -> {
                            try {
                                store.save(rotated);
                            } catch (java.security.GeneralSecurityException saveError) {
                                throw new IOException("No se pudo guardar la renovación de GitHub.", saveError);
                            }
                        }, token -> upload(client, CONTENTS_URL + name, token, day, document));
                    } catch (GitHubChannelTrash.ReauthorizationRequiredException reauthorize) {
                        store.clear();
                        return;
                    } catch (IOException failed) {
                        // Se reintenta en el próximo arranque (el día se guarda hasta KEEP_DAYS).
                        return;
                    }
                    file.delete();
                    Log.i(LOG_TAG, "informe de señales enviado: " + day);
                }
            }
        } catch (Throwable ignored) {
            // Nunca debe tumbar la app.
        }
    }

    /** {@code 2026-12-13-a1b2c3.json}: el día y un sufijo para que dos TV no choquen. */
    static String fileName(String day, int random) {
        return day + "-" + String.format(java.util.Locale.ROOT, "%06x", random & 0xFFFFFF) + ".json";
    }

    static void upload(OkHttpClient client, String url, String token, String day, String document)
            throws IOException {
        JSONObject body;
        try {
            body = new JSONObject()
                    .put("message", "Informe de señales de la TV: " + day)
                    .put("content", Base64.getEncoder().encodeToString(document.getBytes(StandardCharsets.UTF_8)))
                    .put("branch", "main");
        } catch (JSONException error) {
            throw new IOException("No se pudo armar el informe de señales.", error);
        }
        Request request = new Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("Authorization", "Bearer " + token)
                .header("X-GitHub-Api-Version", "2022-11-28")
                .put(RequestBody.create(body.toString(), JSON))
                .build();
        try (Response response = client.newCall(request).execute()) {
            if (response.code() == 401) throw new GitHubChannelTrash.InvalidAccessTokenException();
            if (response.code() != 201 && response.code() != 200) {
                throw new IOException("GitHub respondió HTTP " + response.code() + ".");
            }
        }
    }
}
