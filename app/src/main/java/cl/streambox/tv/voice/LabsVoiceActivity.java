package cl.streambox.tv.voice;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;

import cl.streambox.tv.AppFonts;
import cl.streambox.tv.R;

/**
 * Labs › Probar búsqueda por voz y Diagnóstico del micrófono. Captura push-to-talk: el micrófono
 * solo se abre mientras se mantiene apretado OK (o el botón de voz del control) y se cierra al
 * soltar. La prueba de reconocimiento usa el modelo incluido y no necesita red.
 */
public final class LabsVoiceActivity extends Activity {
    public static final String EXTRA_MODE = "cl.streambox.tv.extra.LABS_VOICE_MODE";
    public static final int MODE_TEST = 0;
    public static final int MODE_DIAGNOSTIC = 1;
    private static final int REQUEST_MIC = 4201;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final VoiceRecorder recorder = new VoiceRecorder();
    private final Object engineLock = new Object();
    private long engineLease;
    private boolean engineLeaseStarted;

    private TextView state;
    private TextView transcript;
    private TextView result;
    private TextView diagnostic;
    private TextView transcriptLabel;
    private TextView resultLabel;
    private Button talk;
    private ProgressBar level;

    private int mode;
    private boolean recording;
    private volatile boolean destroyed;
    private long captureStartMs;
    private float peakLevel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_labs_voice);
        AppFonts.exact(getWindow().getDecorView());
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        enterImmersiveMode();

        mode = getIntent().getIntExtra(EXTRA_MODE, MODE_TEST);
        boolean diagnosticMode = mode == MODE_DIAGNOSTIC;
        state = findViewById(R.id.labs_voice_state);
        transcript = findViewById(R.id.labs_voice_transcript);
        result = findViewById(R.id.labs_voice_result);
        diagnostic = findViewById(R.id.labs_voice_diagnostic);
        transcriptLabel = findViewById(R.id.labs_voice_transcript_label);
        resultLabel = findViewById(R.id.labs_voice_result_label);
        talk = findViewById(R.id.labs_voice_talk);
        level = findViewById(R.id.labs_voice_level);

        ((TextView) findViewById(R.id.labs_voice_title)).setText(diagnosticMode
                ? R.string.labs_voice_diag_title : R.string.labs_voice_test_title);
        ((TextView) findViewById(R.id.labs_voice_intro)).setText(diagnosticMode
                ? R.string.labs_voice_diag_intro : R.string.labs_voice_intro_test);
        setVisibility(diagnosticMode, diagnostic, transcriptLabel, transcript,
                resultLabel, result);
        talk.requestFocus();
        if (diagnosticMode) {
            diagnostic.setText(diagnosticText(null));
        } else {
            result.setText(R.string.labs_voice_result_empty);
        }
        state.setText(R.string.labs_voice_state_ready);
    }

    private static void setVisibility(boolean diagnosticMode, View... views) {
        for (View view : views) {
            if (view != null) view.setVisibility(diagnosticMode ? View.GONE : View.VISIBLE);
        }
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        if (isTalkKey(key)) {
            if (event.getAction() == KeyEvent.ACTION_DOWN) {
                if (event.getRepeatCount() == 0) beginTalk();
                return true;
            }
            if (event.getAction() == KeyEvent.ACTION_UP) {
                finishTalk();
                return true;
            }
            return true;
        }
        return super.dispatchKeyEvent(event);
    }

    private static boolean isTalkKey(int key) {
        return key == KeyEvent.KEYCODE_DPAD_CENTER
                || key == KeyEvent.KEYCODE_ENTER
                || key == KeyEvent.KEYCODE_NUMPAD_ENTER
                || key == KeyEvent.KEYCODE_VOICE_ASSIST
                || key == KeyEvent.KEYCODE_ASSIST
                || key == KeyEvent.KEYCODE_SEARCH;
    }

    private void beginTalk() {
        if (recording || destroyed) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            state.setText(R.string.labs_voice_state_permission);
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, REQUEST_MIC);
            return;
        }
        captureStartMs = SystemClock.elapsedRealtime();
        peakLevel = 0f;
        level.setProgress(0);
        if (mode == MODE_TEST) preloadEngine();
        recording = recorder.start(getApplicationContext(), new VoiceRecorder.Callback() {
            @Override
            public void onLevel(float value) {
                main.post(() -> {
                    if (!recording || destroyed) return;
                    peakLevel = Math.max(peakLevel, value);
                    level.setProgress(Math.round(value * 100f));
                });
            }

            @Override
            public void onLimit() {
                main.post(LabsVoiceActivity.this::finishTalk);
            }

            @Override
            public void onError(String message) {
                main.post(() -> {
                    recording = false;
                    showError(message);
                });
            }
        });
        if (!recording) {
            showError(recorder.lastError().isEmpty()
                    ? getString(R.string.labs_voice_state_permission) : recorder.lastError());
            return;
        }
        state.setText(R.string.labs_voice_state_listening);
        state.setTextColor(0xFF00B8D9);
        talk.setText(R.string.labs_voice_talk_listening);
    }

    private void preloadEngine() {
        synchronized (engineLock) {
            if (engineLeaseStarted || destroyed) return;
            engineLeaseStarted = true;
        }
        Thread loader = new Thread(() -> {
            if (destroyed) return;
            long lease = VoiceEngine.loadLease(getApplicationContext());
            long toRelease = 0L;
            synchronized (engineLock) {
                engineLease = lease;
                if (destroyed) {
                    toRelease = engineLease;
                    engineLease = 0L;
                }
            }
            if (toRelease != 0L) VoiceEngine.releaseLease(toRelease);
        }, "vibem3u-voice-preload");
        loader.start();
    }

    private void finishTalk() {
        if (!recording || destroyed) return;
        recording = false;
        float[] pcm = recorder.stop();
        level.setProgress(0);
        talk.setText(R.string.labs_voice_talk);
        if (destroyed) return;
        if (pcm.length == 0) {
            showNoSpeech();
            return;
        }
        if (mode == MODE_DIAGNOSTIC) {
            showCaptureDiagnostics(pcm);
            return;
        }
        state.setText(R.string.labs_voice_state_recognizing);
        state.setTextColor(0xBDFFFFFF);
        final float[] audio = pcm;
        Thread worker = new Thread(() -> {
            String text = VoiceEngine.transcribe(getApplicationContext(), audio, VoiceEngine.BEAM);
            String error = VoiceEngine.lastError();
            main.post(() -> {
                if (!destroyed) onRecognized(text, error);
            });
        }, "vibem3u-voice-recognize");
        worker.start();
    }

    private void onRecognized(String text, String error) {
        if (text == null) {
            showError(error == null || error.isEmpty()
                    ? getString(R.string.labs_voice_state_permission) : error);
            return;
        }
        if (text.trim().isEmpty()) {
            showNoSpeech();
            return;
        }
        transcript.setText("«" + text.trim() + "»");
        result.setText("");
        state.setText(R.string.labs_voice_state_talk_again);
        state.setTextColor(0xBDFFFFFF);
    }

    private void showCaptureDiagnostics(float[] pcm) {
        int ms = Math.round(pcm.length * 1000f / VoiceRecorder.SAMPLE_RATE);
        state.setText(R.string.labs_voice_state_captured);
        state.setTextColor(0xFF00B8D9);
        diagnostic.setText(diagnosticText(pcm));
        result.setText(getString(R.string.labs_voice_diag_capture, ms, peakLevel));
    }

    private String diagnosticText(float[] pcm) {
        boolean mic = checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
        StringBuilder out = new StringBuilder();
        out.append(getString(mic ? R.string.labs_voice_diag_permission_granted
                : R.string.labs_voice_diag_permission_denied));
        out.append("\n\n").append(getString(R.string.labs_voice_diag_inputs)).append('\n');
        out.append(VoiceRecorder.listInputs(this));
        out.append("\n\n").append(getString(R.string.labs_voice_diag_route)).append('\n');
        out.append(getString(R.string.labs_voice_diag_route_value,
                recorder.sourceLabel(), recorder.routeLabel().isEmpty()
                        ? "—" : recorder.routeLabel()));
        out.append('\n');
        out.append(diagnosticSuffix(pcm));
        return out.toString();
    }

    private String diagnosticSuffix(float[] pcm) {
        if (pcm == null) return getString(R.string.labs_voice_diag_capture_none);
        int ms = Math.round(pcm.length * 1000f / VoiceRecorder.SAMPLE_RATE);
        float peak = 0f;
        for (float sample : pcm) peak = Math.max(peak, Math.abs(sample));
        return getString(R.string.labs_voice_diag_capture, ms, peak);
    }

    private void showNoSpeech() {
        recording = false;
        state.setText(R.string.labs_voice_state_nospeech);
        state.setTextColor(0xFFFFC266);
        if (mode == MODE_TEST) {
            transcript.setText(R.string.labs_voice_transcript_empty);
            result.setText(R.string.labs_voice_result_empty);
        } else {
            diagnostic.setText(diagnosticText(null));
        }
    }

    private void showError(String message) {
        state.setText(R.string.labs_voice_state_error);
        state.setTextColor(0xFFFFC266);
        String detail = message == null ? "" : message;
        if (mode == MODE_TEST) {
            result.setText(detail);
        } else {
            diagnostic.setText(diagnosticText(null) + "\n" + detail);
        }
        talk.setText(R.string.labs_voice_talk);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQUEST_MIC) return;
        boolean granted = grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        state.setText(granted ? R.string.labs_voice_state_ready
                : R.string.labs_voice_state_permission);
        state.setTextColor(0xBDFFFFFF);
        if (mode == MODE_DIAGNOSTIC) diagnostic.setText(diagnosticText(null));
    }

    @Override
    protected void onPause() {
        if (recording) {
            recording = false;
            recorder.cancel();
            level.setProgress(0);
            talk.setText(R.string.labs_voice_talk);
        }
        VoiceTts.stop();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        if (recording) {
            recording = false;
            recorder.cancel();
        }
        VoiceTts.stop();
        long lease;
        synchronized (engineLock) {
            lease = engineLease;
            engineLease = 0L;
        }
        if (lease != 0L) VoiceEngine.releaseLeaseAsync(lease);
        super.onDestroy();
    }

    private void enterImmersiveMode() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController controller = getWindow().getInsetsController();
            if (controller != null) {
                controller.hide(WindowInsets.Type.statusBars() | WindowInsets.Type.navigationBars());
                controller.setSystemBarsBehavior(
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(
                    View.SYSTEM_UI_FLAG_FULLSCREEN
                            | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }
}
