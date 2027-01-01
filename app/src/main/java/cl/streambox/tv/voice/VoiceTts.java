package cl.streambox.tv.voice;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import cl.streambox.tv.SharedHttpClient;
import okhttp3.Call;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Respuesta hablada de Labs. Prefiere una voz española del sistema (offline y, si no hay,
 * una que requiera red). Si el equipo no tiene motor TTS, falla la inicialización o no hay
 * ninguna voz española, usa un respaldo de voz en línea: descarga el MP3 de Google Translate
 * TTS con OkHttp y lo reproduce con MediaPlayer. El respaldo también queda disponible para
 * la UI y solo envía el texto de la respuesta, nunca audio del micrófono.
 */
public final class VoiceTts {
    public enum State {
        UNCHECKED,
        CHECKING,
        AVAILABLE,
        MISSING,
        ERROR
    }

    private static final String TAG = "VibeM3U-Tts";
    private static final String ONLINE_DETAIL = "voz en línea (Google)";
    private static final int ONLINE_CHUNK_CHARS = 180;
    private static final long MAX_AUDIO_BYTES = 2L * 1024L * 1024L;
    private static final long PLAY_TIMEOUT_SECONDS = 120L;
    private static final String BROWSER_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36";
    private static final String[] GOOGLE_TTS_ENDPOINTS = {
            "https://translate.google.com/translate_tts",
            "https://translate.googleapis.com/translate_tts"
    };
    private static final Locale[] SPANISH_LOCALES = {
            Locale.forLanguageTag("es-CL"),
            Locale.forLanguageTag("es-ES"),
            Locale.forLanguageTag("es")
    };
    private static final class OnlineHttp {
        static final OkHttpClient CLIENT = SharedHttpClient.get().newBuilder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .callTimeout(30, TimeUnit.SECONDS)
                .build();
    }

    private static final Object LOCK = new Object();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final List<Runnable> WAITING = new ArrayList<>();
    private static final Comparator<Voice> VOICE_ORDER = (left, right) -> {
        int score = Integer.compare(voiceScore(right), voiceScore(left));
        if (score != 0) return score;
        return nameOf(left).compareTo(nameOf(right));
    };

    /** Motor del sistema listo para hablar; se cierra al terminar la locución o al parar. */
    private static TextToSpeech engine;
    /** TextToSpeech temporal de la sonda de disponibilidad; nunca queda enlazado. */
    private static TextToSpeech probeTts;
    /** TextToSpeech que se está inicializando para una locución. */
    private static TextToSpeech connectingEngine;
    private static boolean engineStarting;
    private static int engineInitGeneration;
    private static SpeechRequest pendingSpeech;
    private static volatile State state = State.UNCHECKED;
    private static volatile String detail = "";
    private static volatile boolean onlineFallback;
    private static Context appContext;
    private static int probeGeneration;
    private static long speechGeneration;
    private static OnlineUtterance activeOnline;

    private VoiceTts() {
    }

    public static State state() {
        return state;
    }

    public static String detail() {
        return detail;
    }

    /**
     * {@code true} cuando la voz disponible es el respaldo MP3 de Google y no el motor TTS
     * del sistema. La UI puede usar esto para mostrar «Disponible (en línea)».
     */
    public static boolean usingOnlineFallback() {
        return onlineFallback;
    }

    /**
     * Revisa la disponibilidad de una voz española. El resultado se entrega en el hilo
     * principal. La sonda usa un TextToSpeech temporal que se cierra al terminar: el motor
     * no queda enlazado si después no se habla. Si no hay motor o no hay voz española, deja
     * activo el respaldo en línea en el estado. Si ya se revisó, {@code changed} se ejecuta
     * de inmediato.
     */
    public static void probe(Context context, Runnable changed) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN.post(() -> probe(context, changed));
            return;
        }
        final Context app;
        final int generation;
        synchronized (LOCK) {
            if (state != State.UNCHECKED) {
                if (state != State.CHECKING && changed != null) changed.run();
                else if (changed != null) WAITING.add(changed);
                return;
            }
            state = State.CHECKING;
            detail = "";
            onlineFallback = false;
            appContext = toAppContext(context);
            app = appContext;
            generation = ++probeGeneration;
            if (changed != null) WAITING.add(changed);
        }
        if (app == null) {
            onProbeInit(null, null, TextToSpeech.ERROR, generation);
            return;
        }
        final TextToSpeech[] created = new TextToSpeech[1];
        try {
            created[0] = new TextToSpeech(app,
                    status -> MAIN.post(() -> onProbeInit(app, created[0], status, generation)));
        } catch (RuntimeException error) {
            Log.w(TAG, "No se pudo crear el motor TTS del sistema.", error);
            onProbeInit(app, null, TextToSpeech.ERROR, generation);
            return;
        }
        boolean tracked;
        synchronized (LOCK) {
            tracked = generation == probeGeneration && state == State.CHECKING;
            if (tracked) probeTts = created[0];
        }
        if (!tracked) safeShutdown(created[0]);
    }

    private static void onProbeInit(Context app, TextToSpeech tts, int status, int generation) {
        String nextDetail = ONLINE_DETAIL;
        boolean nextOnline = true;
        if (status == TextToSpeech.SUCCESS && tts != null) {
            try {
                String configured = configureSystemVoice(tts);
                if (configured != null) {
                    nextDetail = configured;
                    nextOnline = false;
                }
            } catch (RuntimeException error) {
                Log.w(TAG, "El motor TTS falló al consultar sus voces.", error);
            }
        }

        List<Runnable> callbacks = new ArrayList<>();
        boolean stale;
        synchronized (LOCK) {
            if (probeTts == tts) probeTts = null;
            stale = generation != probeGeneration;
            if (!stale) {
                onlineFallback = nextOnline;
                if (nextOnline) appContext = app;
                state = State.AVAILABLE;
                detail = nextDetail;
                callbacks.addAll(WAITING);
                WAITING.clear();
            }
        }
        // La sonda nunca deja el motor enlazado: solo confirma si hay voz del sistema.
        if (tts != null) safeShutdown(tts);
        if (stale) return;
        for (Runnable callback : callbacks) {
            MAIN.post(callback);
        }
    }

    /**
     * Deja el motor del sistema listo para hablar en español. Devuelve el detalle para la UI
     * o {@code null} si no hay ninguna opción española utilizable.
     */
    private static String configureSystemVoice(TextToSpeech tts) {
        Set<Voice> voices = safeGetVoices(tts);
        if (voices == null || voices.isEmpty()) {
            // Algunos motores no exponen la lista de voces: probamos los idiomas directamente.
            for (Locale locale : SPANISH_LOCALES) {
                int result;
                try {
                    result = tts.setLanguage(locale);
                } catch (RuntimeException error) {
                    result = TextToSpeech.LANG_NOT_SUPPORTED;
                }
                if (result >= TextToSpeech.LANG_AVAILABLE) {
                    applyAudioAttributes(tts);
                    return describeVoice(safeGetVoice(tts), locale);
                }
            }
            return null;
        }

        List<Voice> offline = new ArrayList<>();
        List<Voice> online = new ArrayList<>();
        for (Voice voice : voices) {
            if (voice == null || voice.getLocale() == null) continue;
            if (!"es".equalsIgnoreCase(voice.getLocale().getLanguage())) continue;
            if (voice.isNetworkConnectionRequired()) online.add(voice);
            else offline.add(voice);
        }
        Collections.sort(offline, VOICE_ORDER);
        Collections.sort(online, VOICE_ORDER);

        // Primero las voces que no necesitan internet; solo si no hay, las que sí.
        for (Voice voice : offline) {
            if (selectVoice(tts, voice)) {
                applyAudioAttributes(tts);
                return describeVoice(voice, voice.getLocale());
            }
        }
        for (Voice voice : online) {
            if (selectVoice(tts, voice)) {
                applyAudioAttributes(tts);
                return describeVoice(voice, voice.getLocale());
            }
        }
        return null;
    }

    private static int voiceScore(Voice voice) {
        int score = Math.max(0, voice.getQuality());
        Locale locale = voice.getLocale();
        String country = locale == null ? "" : locale.getCountry();
        if ("CL".equalsIgnoreCase(country)) score += 3000;
        else if ("ES".equalsIgnoreCase(country)) score += 2000;
        else score += 1000;
        return score;
    }

    private static String nameOf(Voice voice) {
        return voice.getName() == null ? "" : voice.getName();
    }

    private static String describeVoice(Voice voice, Locale fallbackLocale) {
        if (voice != null) {
            Locale locale = voice.getLocale() != null ? voice.getLocale() : fallbackLocale;
            String tag = locale == null ? "es" : locale.toLanguageTag();
            String name = voice.getName() == null ? "voz del sistema" : voice.getName();
            return name + " (" + tag + (voice.isNetworkConnectionRequired() ? ", red" : "") + ")";
        }
        String tag = fallbackLocale == null ? "es" : fallbackLocale.toLanguageTag();
        return "voz del sistema (" + tag + ")";
    }

    private static Set<Voice> safeGetVoices(TextToSpeech tts) {
        try {
            return tts.getVoices();
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    private static Voice safeGetVoice(TextToSpeech tts) {
        try {
            return tts.getVoice();
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    private static boolean selectVoice(TextToSpeech tts, Voice voice) {
        try {
            return tts.setVoice(voice) == TextToSpeech.SUCCESS;
        } catch (RuntimeException error) {
            return false;
        }
    }

    private static void applyAudioAttributes(TextToSpeech tts) {
        try {
            tts.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
        } catch (RuntimeException ignored) {
            // El motor puede no aceptar atributos de audio; la voz sigue funcionando.
        }
    }

    private static Context toAppContext(Context context) {
        if (context == null) return null;
        Context app = context.getApplicationContext();
        return app != null ? app : context;
    }

    /**
     * Habla en español. Devuelve false solo si no hay voz o el motor falló al arrancar. Si la
     * comprobación de disponibilidad dejó el motor cerrado, se recrea para esta locución y se
     * vuelve a cerrar al terminar.
     */
    public static boolean speak(String text, UtteranceProgressListener listener) {
        if (text == null || text.trim().isEmpty()) return false;
        TextToSpeech active = null;
        SpeechRequest request;
        boolean online;
        boolean launchEngine = false;
        int initGeneration = 0;
        synchronized (LOCK) {
            if (state != State.AVAILABLE) return false;
            online = onlineFallback;
            if (online) {
                request = null;
            } else {
                long generation = ++speechGeneration;
                request = new SpeechRequest(generation, text, listener,
                        "vibem3u-" + System.nanoTime());
                active = engine;
                if (active != null) {
                    pendingSpeech = null;
                } else {
                    pendingSpeech = request;
                    if (engineStarting) return true;
                    engineStarting = true;
                    initGeneration = ++engineInitGeneration;
                    launchEngine = true;
                }
            }
        }
        if (online) return speakOnline(text, listener);
        if (request == null) return false;
        if (active != null) {
            boolean started = speakWithEngine(active, request);
            if (!started) releaseEngineIfGeneration(request.generation);
            return started;
        }
        if (launchEngine) {
            launchSpeechEngine(initGeneration);
            return true;
        }
        return false;
    }

    private static void launchSpeechEngine(int initGeneration) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN.post(() -> launchSpeechEngine(initGeneration));
            return;
        }
        Context app;
        synchronized (LOCK) {
            if (!engineStarting || initGeneration != engineInitGeneration) return;
            app = appContext;
        }
        if (app == null) {
            onSpeechInit(null, null, TextToSpeech.ERROR, initGeneration);
            return;
        }
        final TextToSpeech[] created = new TextToSpeech[1];
        try {
            created[0] = new TextToSpeech(app, status -> MAIN.post(
                    () -> onSpeechInit(app, created[0], status, initGeneration)));
        } catch (RuntimeException error) {
            Log.w(TAG, "No se pudo crear el motor TTS para responder.", error);
            onSpeechInit(app, null, TextToSpeech.ERROR, initGeneration);
            return;
        }
        boolean tracked;
        synchronized (LOCK) {
            tracked = engineStarting && initGeneration == engineInitGeneration;
            if (tracked) connectingEngine = created[0];
        }
        if (!tracked) safeShutdown(created[0]);
    }

    private static void onSpeechInit(Context app, TextToSpeech tts, int status, int generation) {
        String nextDetail = ONLINE_DETAIL;
        boolean nextOnline = true;
        TextToSpeech ready = null;
        if (status == TextToSpeech.SUCCESS && tts != null) {
            try {
                String configured = configureSystemVoice(tts);
                if (configured != null) {
                    nextDetail = configured;
                    nextOnline = false;
                    ready = tts;
                }
            } catch (RuntimeException error) {
                Log.w(TAG, "El motor TTS falló al consultar sus voces.", error);
            }
        }
        SpeechRequest request = null;
        boolean useOnline = false;
        TextToSpeech keep = null;
        synchronized (LOCK) {
            if (connectingEngine == tts) connectingEngine = null;
            boolean current = generation == engineInitGeneration;
            boolean stale = !engineStarting || !current
                    || state != State.AVAILABLE;
            // Un callback viejo no debe apagar la inicialización de una locución nueva.
            if (current) engineStarting = false;
            if (!stale) {
                if (nextOnline) {
                    engine = null;
                    onlineFallback = true;
                    if (app != null) appContext = app;
                    detail = nextDetail;
                    useOnline = true;
                } else {
                    engine = ready;
                    keep = ready;
                    onlineFallback = false;
                    detail = nextDetail;
                }
                request = pendingSpeech;
                pendingSpeech = null;
                if (request != null && request.generation != speechGeneration) request = null;
                if (request == null) {
                    if (engine == ready) engine = null;
                    keep = null;
                }
            }
        }
        if (tts != null && tts != keep) safeShutdown(tts);
        if (request == null) return;
        if (useOnline) {
            if (!speakOnline(request.text, request.listener, request.generation)) {
                safeOnError(request.listener, request.utteranceId);
            }
            return;
        }
        if (ready != null) {
            if (!speakWithEngine(ready, request)) {
                releaseEngineIfGeneration(request.generation);
                safeOnError(request.listener, request.utteranceId);
            }
            return;
        }
        safeOnError(request.listener, request.utteranceId);
    }

    private static boolean speakWithEngine(TextToSpeech active, SpeechRequest request) {
        final GuardedListener guarded = new GuardedListener(
                request.listener, request.generation, request.utteranceId);
        synchronized (LOCK) {
            if (state != State.AVAILABLE || onlineFallback || engine != active
                    || request.generation != speechGeneration) return false;
        }
        try {
            active.setOnUtteranceProgressListener(guarded);
            active.setSpeechRate(1.0f);
            active.setPitch(1.0f);
            int result = active.speak(request.text, TextToSpeech.QUEUE_FLUSH, null,
                    request.utteranceId);
            if (result == TextToSpeech.SUCCESS) return true;
            return switchToOnlineAfterEngineFailure(active, request.text, request.listener,
                    request.generation);
        } catch (RuntimeException error) {
            Log.w(TAG, "El motor TTS del sistema falló al hablar.", error);
            return switchToOnlineAfterEngineFailure(active, request.text, request.listener,
                    request.generation);
        }
    }

    private static void releaseEngineIfGeneration(long generation) {
        TextToSpeech active;
        synchronized (LOCK) {
            if (generation != speechGeneration || engine == null) return;
            active = engine;
            engine = null;
        }
        safeShutdown(active);
    }

    private static final class SpeechRequest {
        final long generation;
        final String text;
        final UtteranceProgressListener listener;
        final String utteranceId;

        SpeechRequest(long generation, String text, UtteranceProgressListener listener,
                      String utteranceId) {
            this.generation = generation;
            this.text = text;
            this.listener = listener;
            this.utteranceId = utteranceId;
        }
    }

    /**
     * Si el motor del sistema existía pero falló al hablar, se pasa al respaldo en línea para
     * no dejar la respuesta muda. La siguiente consulta seguirá usando el respaldo.
     */
    private static boolean switchToOnlineAfterEngineFailure(TextToSpeech failed, String text,
                                                             UtteranceProgressListener listener,
                                                             long failedGeneration) {
        long onlineGeneration = -1L;
        boolean switched = false;
        synchronized (LOCK) {
            if (state == State.AVAILABLE && !onlineFallback && engine == failed
                    && failedGeneration == speechGeneration) {
                engine = null;
                onlineFallback = true;
                detail = ONLINE_DETAIL;
                onlineGeneration = ++speechGeneration;
                switched = true;
            }
        }
        if (!switched) return false;
        safeShutdown(failed);
        return speakOnline(text, listener, onlineGeneration);
    }

    private static boolean speakOnline(String text, UtteranceProgressListener listener) {
        return speakOnline(text, listener, -1L);
    }

    private static boolean speakOnline(String text, UtteranceProgressListener listener,
                                       long expectedGeneration) {
        OnlineUtterance next;
        Thread worker;
        synchronized (LOCK) {
            if (state != State.AVAILABLE || !onlineFallback) return false;
            if (expectedGeneration >= 0L && expectedGeneration != speechGeneration) return false;
            long generation = ++speechGeneration;
            next = new OnlineUtterance(generation, text, listener, appContext,
                    "vibem3u-online-" + generation + "-" + System.nanoTime());
            worker = new Thread(() -> runOnline(next), "vibem3u-tts-online");
            worker.setDaemon(true);
            next.worker = worker;
            OnlineUtterance previous = activeOnline;
            activeOnline = next;
            if (previous != null) cancelOnlineLocked(previous);
        }
        worker.start();
        return true;
    }

    private static void runOnline(OnlineUtterance utterance) {
        boolean success = false;
        try {
            Context context = utterance.context;
            if (context == null || context.getCacheDir() == null) {
                Log.w(TAG, "No hay caché para reproducir la voz en línea.");
                return;
            }
            List<String> chunks = VoiceTtsText.split(utterance.text, ONLINE_CHUNK_CHARS);
            if (chunks.isEmpty()) return;
            File cacheDir = context.getCacheDir();
            for (String chunk : chunks) {
                if (!isCurrentOnline(utterance)) return;
                File file;
                try {
                    file = File.createTempFile("vibem3u-tts-", ".mp3", cacheDir);
                } catch (IOException | RuntimeException error) {
                    Log.w(TAG, "No se pudo crear el temporal de la voz en línea.", error);
                    return;
                }
                utterance.currentFile = file;
                try {
                    if (!downloadChunk(utterance, chunk, file)) return;
                    if (!isCurrentOnline(utterance)) return;
                    if (!playChunk(utterance, file)) return;
                } finally {
                    utterance.currentFile = null;
                    deleteQuietly(file);
                }
            }
            success = true;
        } catch (RuntimeException error) {
            Log.w(TAG, "Fallo inesperado de la voz en línea.", error);
        } finally {
            File leftover = utterance.currentFile;
            if (leftover != null) {
                utterance.currentFile = null;
                deleteQuietly(leftover);
            }
            finishOnline(utterance, success);
        }
    }

    private static boolean downloadChunk(OnlineUtterance utterance, String chunk, File target) {
        for (String endpoint : GOOGLE_TTS_ENDPOINTS) {
            if (!isCurrentOnline(utterance)) return false;
            HttpUrl base = HttpUrl.parse(endpoint);
            if (base == null) continue;
            HttpUrl url = base.newBuilder()
                    .addQueryParameter("ie", "UTF-8")
                    .addQueryParameter("client", "tw-ob")
                    .addQueryParameter("tl", "es")
                    .addQueryParameter("q", chunk)
                    .build();
            Request request = new Request.Builder()
                    .url(url)
                    .header("User-Agent", BROWSER_USER_AGENT)
                    .header("Accept", "audio/mpeg, audio/*;q=0.9, */*;q=0.5")
                    .build();
            Call call = OnlineHttp.CLIENT.newCall(request);
            utterance.call = call;
            Response response = null;
            try {
                response = call.execute();
                if (!isCurrentOnline(utterance)) return false;
                if (!response.isSuccessful()) {
                    Log.w(TAG, "Google TTS respondió HTTP " + response.code() + ".");
                    continue;
                }
                String type = response.header("Content-Type", "");
                String lowerType = type == null ? "" : type.toLowerCase(Locale.US);
                if (!lowerType.isEmpty()
                        && !lowerType.startsWith("audio/")
                        && !lowerType.startsWith("application/octet-stream")) {
                    Log.w(TAG, "Google TTS devolvió un tipo inesperado: " + type + ".");
                    continue;
                }
                ResponseBody body = response.body();
                if (body == null) continue;
                long total = 0;
                try (InputStream input = body.byteStream();
                     OutputStream output = new FileOutputStream(target)) {
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = input.read(buffer)) != -1) {
                        if (!isCurrentOnline(utterance)) return false;
                        total += read;
                        if (total > MAX_AUDIO_BYTES) {
                            Log.w(TAG, "Google TTS devolvió un audio demasiado grande.");
                            return false;
                        }
                        output.write(buffer, 0, read);
                    }
                    output.flush();
                }
                if (target.length() > 0) return true;
            } catch (IOException | RuntimeException error) {
                if (!isCurrentOnline(utterance)) return false;
                Log.w(TAG, "No se pudo descargar la voz en línea: "
                        + error.getClass().getSimpleName() + ".");
            } finally {
                utterance.call = null;
                if (response != null) {
                    try {
                        response.close();
                    } catch (RuntimeException ignored) {
                        // La conexión ya estaba cerrada.
                    }
                }
            }
        }
        return false;
    }

    private static boolean playChunk(OnlineUtterance utterance, File file) {
        if (!isCurrentOnline(utterance)) return false;
        ChunkWait wait = new ChunkWait();
        utterance.wait = wait;
        MAIN.post(() -> startOnlinePlayback(utterance, file, wait));
        boolean completed = wait.await(PLAY_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        utterance.wait = null;
        if (!completed) MAIN.post(() -> releaseOnlinePlayer(utterance));
        return completed;
    }

    private static void startOnlinePlayback(OnlineUtterance utterance, File file, ChunkWait wait) {
        if (!isCurrentOnline(utterance)) {
            wait.complete(false);
            return;
        }
        try {
            MediaPlayer player = new MediaPlayer();
            synchronized (LOCK) {
                if (!isCurrentOnlineLocked(utterance)) {
                    wait.complete(false);
                    releaseMediaPlayer(player);
                    return;
                }
                utterance.player = player;
            }
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build());
            player.setDataSource(file.getAbsolutePath());
            player.setOnPreparedListener(mp -> {
                if (!isCurrentOnline(utterance)) {
                    wait.complete(false);
                    releaseOnlinePlayer(utterance);
                    return;
                }
                try {
                    mp.start();
                } catch (RuntimeException error) {
                    Log.w(TAG, "No se pudo iniciar la reproducción de la voz en línea.", error);
                    releaseOnlinePlayer(utterance);
                    wait.complete(false);
                    return;
                }
                if (!utterance.started) {
                    utterance.started = true;
                    safeOnStart(utterance.listener, utterance.utteranceId);
                }
            });
            player.setOnCompletionListener(mp -> {
                releaseOnlinePlayer(utterance);
                wait.complete(true);
            });
            player.setOnErrorListener((mp, what, extra) -> {
                Log.w(TAG, "MediaPlayer falló con la voz en línea (" + what + "/" + extra + ").");
                releaseOnlinePlayer(utterance);
                wait.complete(false);
                return true;
            });
            player.prepareAsync();
        } catch (IOException | RuntimeException error) {
            Log.w(TAG, "No se pudo preparar la voz en línea.", error);
            releaseOnlinePlayer(utterance);
            wait.complete(false);
        }
    }

    private static void finishOnline(OnlineUtterance utterance, boolean success) {
        MAIN.post(() -> {
            boolean current;
            synchronized (LOCK) {
                current = !utterance.cancelled
                        && utterance.generation == speechGeneration
                        && activeOnline == utterance;
                if (current) activeOnline = null;
            }
            if (!current) return;
            releaseOnlinePlayer(utterance);
            if (success) {
                if (!utterance.started) {
                    utterance.started = true;
                    safeOnStart(utterance.listener, utterance.utteranceId);
                }
                safeOnDone(utterance.listener, utterance.utteranceId);
            } else {
                safeOnError(utterance.listener, utterance.utteranceId);
            }
        });
    }

    private static boolean isCurrentOnline(OnlineUtterance utterance) {
        synchronized (LOCK) {
            return isCurrentOnlineLocked(utterance);
        }
    }

    private static boolean isCurrentOnlineLocked(OnlineUtterance utterance) {
        return !utterance.cancelled
                && utterance.generation == speechGeneration
                && activeOnline == utterance;
    }

    /** Cancela una locución en línea. Se llama con {@link #LOCK} tomado. */
    private static void cancelOnlineLocked(OnlineUtterance utterance) {
        utterance.cancelled = true;
        Call call = utterance.call;
        if (call != null) {
            try {
                call.cancel();
            } catch (RuntimeException ignored) {
                // La descarga ya había terminado.
            }
        }
        ChunkWait wait = utterance.wait;
        if (wait != null) wait.complete(false);
        Thread worker = utterance.worker;
        if (worker != null && worker != Thread.currentThread()) worker.interrupt();
        File file = utterance.currentFile;
        Runnable release = () -> {
            releaseOnlinePlayer(utterance);
            deleteQuietly(file);
        };
        if (Looper.myLooper() == Looper.getMainLooper()) release.run();
        else MAIN.post(release);
    }

    private static void releaseOnlinePlayer(OnlineUtterance utterance) {
        MediaPlayer player;
        synchronized (LOCK) {
            player = utterance.player;
            utterance.player = null;
        }
        releaseMediaPlayer(player);
    }

    private static void releaseMediaPlayer(MediaPlayer player) {
        if (player == null) return;
        try {
            player.stop();
        } catch (RuntimeException ignored) {
            // No estaba preparado o ya se había detenido.
        }
        try {
            player.release();
        } catch (RuntimeException ignored) {
            // Ya estaba liberado.
        }
    }

    private static void deleteQuietly(File file) {
        if (file == null) return;
        try {
            if (file.exists()) file.delete();
        } catch (RuntimeException ignored) {
            // La caché del sistema se encargará del archivo.
        }
    }

    private static final class ChunkWait {
        private final CountDownLatch latch = new CountDownLatch(1);
        private boolean done;
        private boolean succeeded;

        synchronized void complete(boolean success) {
            if (done) return;
            done = true;
            succeeded = success;
            latch.countDown();
        }

        boolean await(long timeout, TimeUnit unit) {
            try {
                return latch.await(timeout, unit) && succeeded;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
    }

    private static final class OnlineUtterance {
        final long generation;
        final String text;
        final UtteranceProgressListener listener;
        final Context context;
        final String utteranceId;
        volatile boolean cancelled;
        volatile boolean started;
        volatile Call call;
        volatile MediaPlayer player;
        volatile Thread worker;
        volatile ChunkWait wait;
        volatile File currentFile;

        OnlineUtterance(long generation, String text, UtteranceProgressListener listener,
                        Context context, String utteranceId) {
            this.generation = generation;
            this.text = text;
            this.listener = listener;
            this.context = context;
            this.utteranceId = utteranceId;
        }
    }

    /**
     * Envuelve al listener del sistema para que un {@code onDone} o {@code onError} atrasado
     * de una locución reemplazada o detenida no llegue al reproductor.
     */
    private static final class GuardedListener extends UtteranceProgressListener {
        private final UtteranceProgressListener delegate;
        private final long generation;
        private final String utteranceId;

        GuardedListener(UtteranceProgressListener delegate, long generation, String utteranceId) {
            this.delegate = delegate;
            this.generation = generation;
            this.utteranceId = utteranceId;
        }

        private boolean alive(String id) {
            if (id == null || !utteranceId.equals(id)) return false;
            synchronized (LOCK) {
                return generation == speechGeneration;
            }
        }

        @Override
        public void onStart(String id) {
            if (alive(id)) safeOnStart(delegate, id);
        }

        @Override
        public void onDone(String id) {
            if (!alive(id)) return;
            safeOnDone(delegate, id);
            releaseEngineIfGeneration(generation);
        }

        @Override
        public void onError(String id) {
            if (!alive(id)) return;
            safeOnError(delegate, id);
            releaseEngineIfGeneration(generation);
        }

        @Override
        public void onError(String id, int errorCode) {
            if (!alive(id)) return;
            if (delegate != null) {
                try {
                    delegate.onError(id, errorCode);
                } catch (RuntimeException error) {
                    Log.w(TAG, "El listener TTS falló en onError.", error);
                }
            }
            releaseEngineIfGeneration(generation);
        }

        @Override
        public void onStop(String id, boolean interrupted) {
            if (!alive(id)) return;
            if (delegate != null) {
                try {
                    delegate.onStop(id, interrupted);
                } catch (RuntimeException error) {
                    Log.w(TAG, "El listener TTS falló en onStop.", error);
                }
            }
            releaseEngineIfGeneration(generation);
        }

        @Override
        public void onBeginSynthesis(String id, int sampleRateInHz, int audioFormat,
                                     int channelCount) {
            if (!alive(id) || delegate == null) return;
            try {
                delegate.onBeginSynthesis(id, sampleRateInHz, audioFormat, channelCount);
            } catch (RuntimeException error) {
                Log.w(TAG, "El listener TTS falló en onBeginSynthesis.", error);
            }
        }

        @Override
        public void onAudioAvailable(String id, byte[] audio) {
            if (!alive(id) || delegate == null) return;
            try {
                delegate.onAudioAvailable(id, audio);
            } catch (RuntimeException error) {
                Log.w(TAG, "El listener TTS falló en onAudioAvailable.", error);
            }
        }
    }

    private static void safeOnStart(UtteranceProgressListener listener, String utteranceId) {
        if (listener == null) return;
        try {
            listener.onStart(utteranceId);
        } catch (RuntimeException error) {
            Log.w(TAG, "El listener TTS falló en onStart.", error);
        }
    }

    private static void safeOnDone(UtteranceProgressListener listener, String utteranceId) {
        if (listener == null) return;
        try {
            listener.onDone(utteranceId);
        } catch (RuntimeException error) {
            Log.w(TAG, "El listener TTS falló en onDone.", error);
        }
    }

    private static void safeOnError(UtteranceProgressListener listener, String utteranceId) {
        if (listener == null) return;
        try {
            listener.onError(utteranceId);
        } catch (RuntimeException error) {
            Log.w(TAG, "El listener TTS falló en onError.", error);
        }
    }

    /**
     * Detiene la locución actual y libera el motor del sistema y el respaldo. Conserva la
     * disponibilidad ya comprobada: la próxima locución recrea el motor. Una locución en
     * línea cancelada no emite {@code onDone} ni {@code onError}; además se libera el
     * MediaPlayer, se borra el temporal y se descartan callbacks de sonda pendientes.
     */
    public static void stop() {
        TextToSpeech active;
        TextToSpeech connecting;
        synchronized (LOCK) {
            speechGeneration++;
            engineInitGeneration++;
            engineStarting = false;
            pendingSpeech = null;
            active = engine;
            engine = null;
            connecting = connectingEngine;
            connectingEngine = null;
            OnlineUtterance online = activeOnline;
            activeOnline = null;
            WAITING.clear();
            if (online != null) cancelOnlineLocked(online);
        }
        safeShutdown(active);
        safeShutdown(connecting);
    }

    /**
     * Cierra motor, sonda y locución conservando la disponibilidad ya comprobada. La próxima
     * locución recrea el TextToSpeech. Si la sonda estaba en curso se descarta y el estado
     * vuelve a «sin comprobar» para que la próxima apertura la repita.
     */
    public static void releaseEngine() {
        TextToSpeech active;
        TextToSpeech connecting;
        TextToSpeech probe;
        synchronized (LOCK) {
            probeGeneration++;
            speechGeneration++;
            engineInitGeneration++;
            engineStarting = false;
            pendingSpeech = null;
            active = engine;
            engine = null;
            connecting = connectingEngine;
            connectingEngine = null;
            probe = probeTts;
            probeTts = null;
            OnlineUtterance online = activeOnline;
            activeOnline = null;
            if (online != null) cancelOnlineLocked(online);
            WAITING.clear();
            if (state != State.AVAILABLE) {
                onlineFallback = false;
                appContext = null;
                state = State.UNCHECKED;
                detail = "";
            }
        }
        safeShutdown(active);
        safeShutdown(connecting);
        safeShutdown(probe);
    }

    /** Cierra motor y respaldo; la próxima consulta vuelve a iniciar todo. */
    public static void close() {
        TextToSpeech active;
        TextToSpeech connecting;
        TextToSpeech probe;
        synchronized (LOCK) {
            probeGeneration++;
            speechGeneration++;
            engineInitGeneration++;
            engineStarting = false;
            pendingSpeech = null;
            active = engine;
            engine = null;
            connecting = connectingEngine;
            connectingEngine = null;
            probe = probeTts;
            probeTts = null;
            OnlineUtterance online = activeOnline;
            activeOnline = null;
            if (online != null) cancelOnlineLocked(online);
            onlineFallback = false;
            appContext = null;
            state = State.UNCHECKED;
            detail = "";
            WAITING.clear();
        }
        safeShutdown(active);
        safeShutdown(connecting);
        safeShutdown(probe);
    }

    private static void safeShutdown(TextToSpeech tts) {
        if (tts == null) return;
        try {
            tts.setOnUtteranceProgressListener(null);
        } catch (RuntimeException ignored) {
            // El motor ya no acepta listeners; abajo se intenta cerrar igual.
        }
        try {
            tts.stop();
            tts.shutdown();
        } catch (RuntimeException ignored) {
            // Nada que hacer: el proceso está terminando o el motor ya se fue.
        }
    }

    public static String stateText() {
        switch (state) {
            case AVAILABLE:
                return "disponible (" + detail + ")";
            case MISSING:
                return "sin voz offline (" + detail + ")";
            case ERROR:
                return "error (" + detail + ")";
            case CHECKING:
                return "comprobando";
            default:
                return "sin comprobar";
        }
    }

    static Locale preferredLocale() {
        return Locale.forLanguageTag("es-CL");
    }
}
