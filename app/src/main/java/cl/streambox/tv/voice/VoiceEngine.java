package cl.streambox.tv.voice;

import android.content.Context;
import android.os.Build;
import android.util.Log;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.GZIPInputStream;

/**
 * Motor TinyASR local. Los modelos vienen comprimidos como assets; se descomprimen una vez a
 * filesDir para que el motor los lea desde disco sin duplicar 37 MB en memoria. El modelo se
 * carga al primer uso (o al abrir la prueba de voz) y se libera al salir de Labs o de la app.
 */
public final class VoiceEngine {
    static final int SAMPLE_RATE = 16000;
    static final String LANGUAGE = "es";
    public static final int BEAM = 4;
    static final String MODEL_ID = "en-es-it-pt@c2e03f26442ab2e4b9e14c3919a85eede2f86d84";
    private static final String TAG = "VibeM3U-Voice";
    // El empaquetador de Android descomprime los assets .gz y les quita la extensión; en
    // algunas variantes de build pueden quedar comprimidos. Se aceptan las dos formas.
    private static final String MODEL_ASSET = "models/en-es-it-pt.tzf";
    private static final String MODEL_ASSET_GZ = MODEL_ASSET + ".gz";
    private static final String VAD_ASSET = "models/silero_vad.onnx";
    private static final String VAD_ASSET_GZ = VAD_ASSET + ".gz";
    private static final String MODEL_FILE = "en-es-it-pt.tzf";
    private static final String VAD_FILE = "silero_vad.onnx";
    private static final String MARKER_FILE = "model.id";

    public enum State {
        UNLOADED,
        LOADING,
        READY,
        UNAVAILABLE,
        ERROR
    }

    private static final Object LOCK = new Object();
    private static volatile State state = State.UNLOADED;
    private static volatile String lastError = "";
    private static volatile String version = "";
    private static volatile boolean libraryChecked;
    private static volatile boolean libraryOk;
    private static long handle;

    private VoiceEngine() {
    }

    public static State state() {
        return state;
    }

    public static String lastError() {
        return lastError;
    }

    public static boolean isSupportedAbi() {
        if (Build.SUPPORTED_ABIS == null) return false;
        for (String abi : Build.SUPPORTED_ABIS) {
            if ("armeabi-v7a".equals(abi) || "arm64-v8a".equals(abi) || "x86_64".equals(abi)) {
                return true;
            }
        }
        return false;
    }

    public static boolean libraryAvailable() {
        if (!libraryChecked) {
            try {
                version = TinyAsrNative.version();
                libraryOk = version != null && !version.isEmpty();
            } catch (Throwable error) {
                libraryOk = false;
                lastError = "No se pudo cargar el motor nativo (" + error.getClass().getSimpleName() + ").";
            }
            libraryChecked = true;
        }
        return libraryOk;
    }

    public static String version() {
        return libraryAvailable() ? version : "";
    }

    /** Carga los modelos si hace falta. Bloquea; llamar fuera del hilo principal. */
    public static boolean load(Context context) {
        synchronized (LOCK) {
            if (handle != 0L) {
                state = State.READY;
                return true;
            }
            if (!isSupportedAbi() || !libraryAvailable()) {
                if (lastError == null || lastError.isEmpty()) {
                    lastError = "Este equipo no tiene una arquitectura compatible con el motor de voz.";
                }
                state = State.UNAVAILABLE;
                return false;
            }
            state = State.LOADING;
            lastError = "";
            try {
                File dir = ensureModels(context.getApplicationContext());
                if (dir == null) {
                    state = State.ERROR;
                    return false;
                }
                File asr = new File(dir, MODEL_FILE);
                File vad = new File(dir, VAD_FILE);
                int threads = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors()));
                long loaded = TinyAsrNative.load(asr.getAbsolutePath(), vad.getAbsolutePath(), threads);
                if (loaded == 0L) {
                    setError("TinyASR no pudo cargar el modelo: " + safeNativeError());
                    state = State.ERROR;
                    return false;
                }
                String languages = TinyAsrNative.languages(loaded);
                if (!hasLanguage(languages, LANGUAGE)) {
                    TinyAsrNative.free(loaded);
                    setError("El modelo cargado no incluye español (" + languages + ").");
                    state = State.ERROR;
                    return false;
                }
                handle = loaded;
                state = State.READY;
                return true;
            } catch (Throwable error) {
                setError("TinyASR: " + readable(error));
                state = State.ERROR;
                return false;
            }
        }
    }

    /**
     * Reconoce una locución completa. Devuelve el texto o null si falló; el detalle queda en
     * {@link #lastError()}. Bloquea durante la carga y el reconocimiento: llamar en segundo plano.
     */
    public static String transcribe(Context context, float[] pcm, int beam) {
        synchronized (LOCK) {
            if (handle == 0L && !load(context)) return null;
            if (pcm == null || pcm.length == 0) {
                setError("No se capturó audio.");
                return null;
            }
            try {
                String text = TinyAsrNative.transcribe(handle, pcm, LANGUAGE, Math.max(1, beam));
                if (text == null) {
                    setError("TinyASR no devolvió texto: " + safeNativeError());
                }
                return text;
            } catch (Throwable error) {
                setError("TinyASR: " + readable(error));
                return null;
            }
        }
    }

    /** Libera el modelo y la memoria asociada. Llamar al salir de Labs o de la app. */
    public static void release() {
        synchronized (LOCK) {
            long current = handle;
            handle = 0L;
            if (current != 0L) {
                try {
                    TinyAsrNative.free(current);
                } catch (Throwable ignored) {
                    // La librería ya no está o el proceso se está cerrando.
                }
            }
            if (state == State.READY || state == State.LOADING) state = State.UNLOADED;
        }
    }

    public static String diagnostics(Context context) {
        File dir = new File(context.getFilesDir(), "tinyasr");
        return "abi=" + String.join(",", Build.SUPPORTED_ABIS)
                + "\nestado=" + state
                + "\nversion=" + version()
                + "\nmodelo=" + new File(dir, MODEL_FILE).length() + " bytes"
                + "\nvad=" + new File(dir, VAD_FILE).length() + " bytes"
                + "\nerror=" + lastError;
    }

    private static File ensureModels(Context context) {
        File dir = new File(context.getFilesDir(), "tinyasr");
        if (!dir.isDirectory() && !dir.mkdirs()) {
            setError("No se pudo crear la carpeta del modelo de voz.");
            return null;
        }
        try {
            if (MODEL_ID.equals(readText(new File(dir, MARKER_FILE)))
                    && new File(dir, MODEL_FILE).length() > 1_000_000L
                    && new File(dir, VAD_FILE).length() > 100_000L) {
                return dir;
            }
            installAsset(context, MODEL_ASSET, MODEL_ASSET_GZ, new File(dir, MODEL_FILE));
            installAsset(context, VAD_ASSET, VAD_ASSET_GZ, new File(dir, VAD_FILE));
            writeText(new File(dir, MARKER_FILE), MODEL_ID);
            return dir;
        } catch (IOException error) {
            setError("No se pudieron preparar los modelos de voz: " + readable(error));
            return null;
        }
    }

    private static void installAsset(Context context, String plainAsset, String gzAsset,
                                     File target) throws IOException {
        File temp = new File(target.getParentFile(), target.getName() + ".tmp");
        try (InputStream source = openAsset(context, plainAsset, gzAsset);
             FileOutputStream out = new FileOutputStream(temp)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = source.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            out.getFD().sync();
        }
        if (target.exists() && !target.delete()) throw new IOException("No se pudo reemplazar " + target.getName());
        if (!temp.renameTo(target)) throw new IOException("No se pudo instalar " + target.getName());
    }

    private static InputStream openAsset(Context context, String plainAsset, String gzAsset)
            throws IOException {
        try {
            return context.getAssets().open(plainAsset);
        } catch (FileNotFoundException decompressedByBuild) {
            return new GZIPInputStream(context.getAssets().open(gzAsset));
        }
    }

    private static String readText(File file) {
        if (!file.isFile() || file.length() > 512) return "";
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] bytes = new byte[(int) file.length()];
            int offset = 0;
            while (offset < bytes.length) {
                int read = in.read(bytes, offset, bytes.length - offset);
                if (read < 0) break;
                offset += read;
            }
            return new String(bytes, 0, offset, StandardCharsets.UTF_8).trim();
        } catch (IOException error) {
            return "";
        }
    }

    private static void writeText(File file, String value) throws IOException {
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(value.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static boolean hasLanguage(String languages, String language) {
        if (languages == null) return false;
        for (String value : languages.split(",")) {
            if (language.equalsIgnoreCase(value.trim())) return true;
        }
        return false;
    }

    private static String safeNativeError() {
        try {
            String error = TinyAsrNative.lastError();
            return error == null || error.isEmpty() ? "error desconocido" : error;
        } catch (Throwable ignored) {
            return "error desconocido";
        }
    }

    private static void setError(String message) {
        lastError = message == null ? "" : message;
        Log.w(TAG, lastError);
    }

    private static String readable(Throwable error) {
        String message = error.getMessage();
        String type = error.getClass().getSimpleName();
        return message == null || message.isEmpty()
                ? type
                : String.format(Locale.ROOT, "%s (%s)", message, type);
    }
}
