package cl.streambox.tv.voice;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.MicrophoneInfo;
import android.os.Process;

import java.util.ArrayList;
import java.util.List;

/**
 * Captura push-to-talk: 16 kHz, mono, PCM 16. El micrófono se abre al empezar a hablar y se
 * cierra al soltar. Guarda la locución completa para la segunda pasada de TinyASR.
 */
public final class VoiceRecorder {
    public static final int SAMPLE_RATE = 16000;
    public static final int MAX_SECONDS = 12;

    public interface Callback {
        /** Nivel normalizado 0..1 para el medidor; se llama desde el hilo de audio. */
        void onLevel(float level);

        /** Se alcanzó el tope de duración y la captura se detuvo sola. */
        void onLimit();

        void onError(String message);
    }

    private static final int[] SOURCES = {
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC
    };

    private final Object lock = new Object();
    private final List<float[]> chunks = new ArrayList<>();
    private AudioRecord recorder;
    private Thread thread;
    private Callback callback;
    private volatile boolean recording;
    private volatile boolean limitReached;
    private volatile String error = "";
    private int totalSamples;
    private int sourceUsed = -1;
    private String route = "";

    public synchronized boolean start(Context context, Callback callback) {
        if (recording) return false;
        error = "";
        limitReached = false;
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            error = "Falta el permiso de micrófono.";
            return false;
        }
        synchronized (lock) {
            chunks.clear();
            totalSamples = 0;
        }
        this.callback = callback;
        route = "";
        int minBuffer = AudioRecord.getMinBufferSize(SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (minBuffer <= 0) minBuffer = 3200;
        int bufferBytes = Math.max(minBuffer * 2, 6400);
        AudioRecord created = null;
        int source = -1;
        for (int candidate : SOURCES) {
            try {
                AudioRecord attempt = new AudioRecord(candidate, SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufferBytes);
                if (attempt.getState() == AudioRecord.STATE_INITIALIZED) {
                    created = attempt;
                    source = candidate;
                    break;
                }
                attempt.release();
            } catch (SecurityException denied) {
                error = "Falta el permiso de micrófono.";
                return false;
            } catch (RuntimeException unavailable) {
                // Probar la siguiente fuente.
            }
        }
        if (created == null) {
            error = "No se pudo abrir el micrófono en este equipo.";
            return false;
        }
        try {
            created.startRecording();
        } catch (RuntimeException failed) {
            try {
                created.release();
            } catch (RuntimeException ignored) {
                // Nada más que liberar.
            }
            error = "El micrófono no respondió.";
            return false;
        }
        recorder = created;
        sourceUsed = source;
        recording = true;
        thread = new Thread(this::readLoop, "vibem3u-voice-mic");
        thread.start();
        return true;
    }

    /** Detiene la captura y devuelve el audio; vacío si no se alcanzó a captar nada. */
    public float[] stop() {
        recording = false;
        Thread current;
        AudioRecord active;
        synchronized (this) {
            current = thread;
            active = recorder;
        }
        if (active != null) {
            try {
                active.stop();
            } catch (IllegalStateException ignored) {
                // Ya estaba detenido.
            }
        }
        if (current != null && current != Thread.currentThread()) {
            try {
                current.join(900L);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
        closeRecorder();
        return takeSamples();
    }

    public void cancel() {
        recording = false;
        Thread current;
        AudioRecord active;
        synchronized (this) {
            current = thread;
            active = recorder;
        }
        if (active != null) {
            try {
                active.stop();
            } catch (IllegalStateException ignored) {
                // Ya estaba detenido.
            }
        }
        if (current != null && current != Thread.currentThread()) {
            try {
                current.join(600L);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
        closeRecorder();
        synchronized (lock) {
            chunks.clear();
            totalSamples = 0;
        }
    }

    public boolean isRecording() {
        return recording;
    }

    public boolean isLimitReached() {
        return limitReached;
    }

    public String lastError() {
        return error;
    }

    public String sourceLabel() {
        switch (sourceUsed) {
            case MediaRecorder.AudioSource.VOICE_RECOGNITION:
                return "VOICE_RECOGNITION";
            case MediaRecorder.AudioSource.MIC:
                return "MIC";
            default:
                return "—";
        }
    }

    public String routeLabel() {
        return route;
    }

    @SuppressLint("MissingPermission")
    private void readLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
        String initialRoute = describeRoute();
        synchronized (this) {
            route = initialRoute;
        }
        short[] buffer = new short[1600]; // 100 ms
        int maxSamples = SAMPLE_RATE * MAX_SECONDS;
        while (recording) {
            AudioRecord active;
            synchronized (this) {
                active = recorder;
            }
            if (active == null) break;
            int read;
            try {
                read = active.read(buffer, 0, buffer.length);
            } catch (RuntimeException failed) {
                if (recording) fail("No se pudo leer el micrófono.");
                break;
            }
            if (read < 0) {
                if (recording) fail("El micrófono devolvió un error.");
                break;
            }
            if (read == 0) continue;
            float[] chunk = new float[read];
            double sumSquares = 0d;
            for (int index = 0; index < read; index++) {
                float value = buffer[index] / 32768f;
                chunk[index] = value;
                sumSquares += (double) value * value;
            }
            synchronized (lock) {
                chunks.add(chunk);
                totalSamples += read;
            }
            double rms = Math.sqrt(sumSquares / read);
            float level = (float) Math.min(1d, rms * 5d);
            Callback listener = callback;
            if (listener != null) {
                try {
                    listener.onLevel(level);
                } catch (RuntimeException ignored) {
                    // La pantalla se cerró mientras llegaba el nivel.
                }
            }
            synchronized (lock) {
                if (totalSamples >= maxSamples) {
                    limitReached = true;
                    recording = false;
                    break;
                }
            }
        }
        if (limitReached) {
            Callback listener = callback;
            if (listener != null) {
                try {
                    listener.onLimit();
                } catch (RuntimeException ignored) {
                    // La pantalla ya no está.
                }
            }
        }
    }

    private void fail(String message) {
        error = message;
        recording = false;
        Callback listener = callback;
        if (listener != null) {
            try {
                listener.onError(message);
            } catch (RuntimeException ignored) {
                // Sin pantalla que avisar.
            }
        }
    }

    @SuppressLint("MissingPermission")
    private String describeRoute() {
        try {
            AudioRecord active;
            synchronized (this) {
                active = recorder;
            }
            if (active == null) return "";
            AudioDeviceInfo routed = active.getRoutedDevice();
            String device = routed == null ? "sin ruta"
                    : (routed.getProductName() == null ? "" : routed.getProductName().toString())
                            + " [" + deviceType(routed.getType()) + "]";
            StringBuilder microphones = new StringBuilder();
            for (MicrophoneInfo mic : active.getActiveMicrophones()) {
                if (microphones.length() > 0) microphones.append(", ");
                microphones.append(mic.getDescription() == null ? "—" : mic.getDescription())
                        .append(" [").append(deviceType(mic.getType())).append("]");
            }
            return "ruta=" + device
                    + (microphones.length() > 0 ? " · micrófonos activos=" + microphones : "");
        } catch (Exception unavailable) {
            return "";
        }
    }

    private void closeRecorder() {
        AudioRecord active;
        synchronized (this) {
            active = recorder;
            recorder = null;
            thread = null;
        }
        if (active != null) {
            try {
                active.release();
            } catch (RuntimeException ignored) {
                // Ya liberado.
            }
        }
    }

    private float[] takeSamples() {
        synchronized (lock) {
            if (totalSamples == 0) return new float[0];
            float[] result = new float[totalSamples];
            int offset = 0;
            for (float[] chunk : chunks) {
                System.arraycopy(chunk, 0, result, offset, chunk.length);
                offset += chunk.length;
            }
            chunks.clear();
            totalSamples = 0;
            return result;
        }
    }

    public static String listInputs(Context context) {
        AudioManager manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (manager == null) return "AudioManager no disponible";
        StringBuilder out = new StringBuilder();
        for (AudioDeviceInfo device : manager.getDevices(AudioManager.GET_DEVICES_INPUTS)) {
            if (out.length() > 0) out.append('\n');
            out.append(deviceType(device.getType()))
                    .append(" · ").append(device.getProductName() == null ? "—" : device.getProductName())
                    .append(" · id ").append(device.getId());
        }
        return out.length() == 0 ? "Sin entradas de audio informadas." : out.toString();
    }

    private static String deviceType(int type) {
        switch (type) {
            case AudioDeviceInfo.TYPE_BUILTIN_MIC:
                return "micrófono integrado";
            case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER:
                return "altavoz";
            case AudioDeviceInfo.TYPE_HDMI:
                return "HDMI";
            case AudioDeviceInfo.TYPE_USB_DEVICE:
                return "USB";
            case AudioDeviceInfo.TYPE_USB_HEADSET:
                return "USB headset";
            case AudioDeviceInfo.TYPE_BLUETOOTH_SCO:
                return "Bluetooth SCO";
            case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
                return "Bluetooth A2DP";
            case AudioDeviceInfo.TYPE_REMOTE_SUBMIX:
                return "remote submix";
            case AudioDeviceInfo.TYPE_TELEPHONY:
                return "telefonía";
            case AudioDeviceInfo.TYPE_FM_TUNER:
                return "radio FM";
            case AudioDeviceInfo.TYPE_TV_TUNER:
                return "sintonizador TV";
            case AudioDeviceInfo.TYPE_LINE_ANALOG:
                return "línea analógica";
            case AudioDeviceInfo.TYPE_LINE_DIGITAL:
                return "línea digital";
            case AudioDeviceInfo.TYPE_HDMI_ARC:
                return "HDMI ARC";
            case AudioDeviceInfo.TYPE_HDMI_EARC:
                return "HDMI eARC";
            case AudioDeviceInfo.TYPE_AUX_LINE:
                return "AUX";
            case AudioDeviceInfo.TYPE_IP:
                return "IP";
            case AudioDeviceInfo.TYPE_BUS:
                return "bus";
            default:
                return "tipo " + type;
        }
    }
}
