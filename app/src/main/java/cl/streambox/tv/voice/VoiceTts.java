package cl.streambox.tv.voice;

import android.content.Context;
import android.media.AudioAttributes;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Respuesta hablada con el TextToSpeech del sistema. Solo se declara disponible si hay una
 * voz en español que no pida internet; si no, la respuesta queda en pantalla. El motor se
 * inicializa una vez y se comparte con la prueba y el reproductor.
 */
public final class VoiceTts {
    public enum State {
        UNCHECKED,
        CHECKING,
        AVAILABLE,
        MISSING,
        ERROR
    }

    private static final Object LOCK = new Object();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final List<Runnable> WAITING = new ArrayList<>();
    private static TextToSpeech engine;
    private static volatile State state = State.UNCHECKED;
    private static String detail = "";

    private VoiceTts() {
    }

    public static State state() {
        return state;
    }

    public static String detail() {
        return detail;
    }

    /**
     * Revisa la disponibilidad de una voz española offline. El resultado se entrega en el hilo
     * principal. Si ya se revisó, {@code changed} se ejecuta de inmediato.
     */
    public static void probe(Context context, Runnable changed) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            MAIN.post(() -> probe(context, changed));
            return;
        }
        synchronized (LOCK) {
            if (state != State.UNCHECKED) {
                if (state != State.CHECKING && changed != null) changed.run();
                else if (changed != null) WAITING.add(changed);
                return;
            }
            state = State.CHECKING;
            detail = "";
            if (changed != null) WAITING.add(changed);
        }
        Context app = context.getApplicationContext();
        TextToSpeech[] created = new TextToSpeech[1];
        created[0] = new TextToSpeech(app, status -> MAIN.post(() -> onInit(app, created[0], status)));
    }

    private static void onInit(Context context, TextToSpeech tts, int status) {
        State next;
        String nextDetail;
        if (status != TextToSpeech.SUCCESS || tts == null) {
            next = State.ERROR;
            nextDetail = "No se pudo iniciar el motor de voz del sistema.";
            safeShutdown(tts);
        } else {
            Voice offline = pickOfflineSpanish(tts);
            if (offline != null) {
                int result = tts.setVoice(offline);
                if (result == TextToSpeech.SUCCESS) {
                    next = State.AVAILABLE;
                    nextDetail = offline.getName() + " (" + offline.getLocale().toLanguageTag() + ")";
                } else {
                    next = State.MISSING;
                    nextDetail = "El motor no aceptó la voz en español.";
                }
            } else {
                next = State.MISSING;
                nextDetail = "No hay una voz en español sin internet.";
            }
            if (next == State.AVAILABLE) {
                tts.setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build());
            } else {
                safeShutdown(tts);
            }
        }
        List<Runnable> callbacks;
        synchronized (LOCK) {
            if (next == State.AVAILABLE) engine = tts;
            state = next;
            detail = nextDetail;
            callbacks = new ArrayList<>(WAITING);
            WAITING.clear();
        }
        for (Runnable callback : callbacks) {
            MAIN.post(callback);
        }
    }

    private static Voice pickOfflineSpanish(TextToSpeech tts) {
        Set<Voice> voices;
        try {
            voices = tts.getVoices();
        } catch (RuntimeException unavailable) {
            voices = null;
        }
        if (voices == null) return null;
        Voice best = null;
        int bestScore = Integer.MIN_VALUE;
        for (Voice voice : voices) {
            if (voice == null || voice.getLocale() == null) continue;
            if (!"es".equalsIgnoreCase(voice.getLocale().getLanguage())) continue;
            if (voice.isNetworkConnectionRequired()) continue;
            // Preferir es-CL, luego es-ES, y voces de calidad alta sin depender de red.
            String country = voice.getLocale().getCountry();
            int score = voice.getQuality();
            if ("CL".equalsIgnoreCase(country)) score += 1000;
            else if ("ES".equalsIgnoreCase(country)) score += 500;
            if (score > bestScore) {
                bestScore = score;
                best = voice;
            }
        }
        return best;
    }

    /** Habla en español. Devuelve false si no hay voz o el motor falló. */
    public static boolean speak(String text, UtteranceProgressListener listener) {
        if (text == null || text.trim().isEmpty()) return false;
        TextToSpeech active;
        synchronized (LOCK) {
            if (state != State.AVAILABLE || engine == null) return false;
            active = engine;
        }
        try {
            active.setOnUtteranceProgressListener(listener);
            active.setSpeechRate(1.0f);
            active.setPitch(1.0f);
            return active.speak(text, TextToSpeech.QUEUE_FLUSH, null,
                    "vibem3u-" + System.nanoTime()) == TextToSpeech.SUCCESS;
        } catch (RuntimeException error) {
            return false;
        }
    }

    public static void stop() {
        TextToSpeech active;
        synchronized (LOCK) {
            active = engine;
        }
        if (active == null) return;
        try {
            active.stop();
        } catch (RuntimeException ignored) {
            // El motor del sistema puede haber desaparecido.
        }
    }

    /** Cierra el motor; la próxima consulta lo vuelve a iniciar. */
    public static void close() {
        TextToSpeech active;
        synchronized (LOCK) {
            active = engine;
            engine = null;
            state = State.UNCHECKED;
            detail = "";
            WAITING.clear();
        }
        safeShutdown(active);
    }

    private static void safeShutdown(TextToSpeech tts) {
        if (tts == null) return;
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
