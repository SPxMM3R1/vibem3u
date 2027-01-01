package cl.streambox.tv;

import android.Manifest;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.UtteranceProgressListener;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.ExoPlayer;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import cl.streambox.tv.voice.VoiceChannelIndex;
import cl.streambox.tv.voice.VoiceCommandParser;
import cl.streambox.tv.voice.VoiceEngine;
import cl.streambox.tv.voice.VoiceIntent;
import cl.streambox.tv.voice.VoiceRecorder;
import cl.streambox.tv.voice.VoiceTts;

/**
 * Voz en reproducción: panel sobre el video, captura push-to-talk, reconocimiento local,
 * órdenes de reproducción y consultas de la guía. El reproductor sigue detrás; el audio del
 * canal solo se silencia mientras habla el TTS.
 */
@UnstableApi
final class VoicePlaybackSession {
    private static final long HOUR_MS = 3_600_000L;
    private static final int MAX_RESULTS = 6;
    private static final int COLOR_FOCUS = 0xFFFFD54A;
    private static final int COLOR_TEXT = 0xBDFFFFFF;

    private enum State {
        IDLE,
        LISTENING,
        PROCESSING,
        RESULTS,
        MESSAGE
    }

    private final MainActivity activity;
    private final SharedPreferences prefs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final VoiceRecorder recorder = new VoiceRecorder();
    private final Object engineLock = new Object();
    private long engineLease;
    private boolean engineLoadStarted;

    private Dialog dialog;
    private TextView stateView;
    private TextView transcriptView;
    private TextView resultsView;
    private TextView hintView;
    private ProgressBar levelView;

    private State state = State.IDLE;
    private boolean recording;
    private boolean destroyed;
    private int recordingKeyCode;
    private int activeHardwareKey;

    private List<Choice> choices = Collections.emptyList();
    private int selectedChoice;
    private int extraChoices;

    private boolean speechMuted;
    private ExoPlayer speechPlayer;
    private float volumeBeforeSpeech;
    private int speechGeneration;
    private String pendingSpeech;
    private SimpleDateFormat timeFormat;

    private final VoiceRecorder.Callback captureCallback = new VoiceRecorder.Callback() {
        @Override
        public void onLevel(float level) {
            main.post(() -> {
                if (destroyed || !recording || state != State.LISTENING) return;
                levelView.setProgress(Math.round(level * 100f));
            });
        }

        @Override
        public void onLimit() {
            main.post(() -> {
                if (!destroyed && recording) finishTalk();
            });
        }

        @Override
        public void onError(String message) {
            main.post(() -> {
                if (destroyed) return;
                recording = false;
                showMessage(message == null || message.isEmpty()
                        ? "No se pudo leer el micrófono." : message, null);
            });
        }
    };

    private static final class Choice {
        final int channelIndex;
        final String label;
        final String spoken;

        Choice(int channelIndex, String label, String spoken) {
            this.channelIndex = channelIndex;
            this.label = label;
            this.spoken = spoken;
        }
    }

    private static final class ChannelCandidates {
        final VoiceChannelIndex index;
        final List<Integer> channelIndexes;

        ChannelCandidates(VoiceChannelIndex index, List<Integer> channelIndexes) {
            this.index = index;
            this.channelIndexes = channelIndexes;
        }
    }

    private interface KeyDispatcher {
        boolean dispatch(KeyEvent event);
    }

    private static final class KeyDialog extends Dialog {
        private final KeyDispatcher dispatcher;

        KeyDialog(Context context, KeyDispatcher dispatcher) {
            super(context, R.style.Theme_VibeM3U_Scene);
            this.dispatcher = dispatcher;
        }

        @Override
        public boolean dispatchKeyEvent(KeyEvent event) {
            return dispatcher.dispatch(event) || super.dispatchKeyEvent(event);
        }
    }

    VoicePlaybackSession(MainActivity activity) {
        this.activity = activity;
        this.prefs = activity.getSharedPreferences(SettingsActivity.PREFS,
                Context.MODE_PRIVATE);
    }

    void open(boolean hardware, int keyCode) {
        if (dialog != null || destroyed) return;
        // El maestro apagado no abre el panel ni siquiera desde un camino de teclado.
        if (!LabsSettings.voiceEnabled(prefs)) {
            cleanup();
            return;
        }
        activeHardwareKey = hardware ? keyCode : 0;
        Dialog created = new KeyDialog(activity, this::handleKey);
        created.setContentView(R.layout.dialog_voice);
        AppFonts.exact(created.findViewById(android.R.id.content));
        created.setCanceledOnTouchOutside(false);
        Window window = created.getWindow();
        if (window != null) {
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        }
        stateView = created.findViewById(R.id.voice_state);
        transcriptView = created.findViewById(R.id.voice_transcript);
        resultsView = created.findViewById(R.id.voice_results);
        hintView = created.findViewById(R.id.voice_hint);
        levelView = created.findViewById(R.id.voice_level);
        stateView.setText(R.string.voice_state_idle);
        stateView.setTextColor(COLOR_TEXT);
        hintView.setText(R.string.voice_hint);
        transcriptView.setVisibility(View.GONE);
        resultsView.setVisibility(View.GONE);
        levelView.setVisibility(View.GONE);
        created.setOnDismissListener(ignored -> {
            if (!destroyed) cleanup();
            dialog = null;
        });
        dialog = created;
        created.show();
        SceneDialog.hideSystemBars(created);

        preloadEngine();
        if (LabsSettings.respondEnabled(prefs)) {
            VoiceTts.probe(activity, null);
        }
        if (hardware) beginTalk(activeHardwareKey);
    }

    /**
     * Reserva un lease de voz antes de cargar el modelo. Si la sesión se cierra mientras carga,
     * el propio hilo lo libera; así el modelo no queda retenido sin dueño.
     */
    private void preloadEngine() {
        synchronized (engineLock) {
            if (engineLoadStarted || destroyed) return;
            engineLoadStarted = true;
        }
        new Thread(() -> {
            long lease = VoiceEngine.loadLease(activity.getApplicationContext());
            long toRelease = 0L;
            synchronized (engineLock) {
                if (destroyed) {
                    toRelease = lease;
                } else {
                    engineLease = lease;
                }
            }
            if (toRelease != 0L) VoiceEngine.releaseLeaseAsync(toRelease);
        }, "vibem3u-voice-load").start();
    }

    /** Cierra el panel y libera micrófono, TTS y modelo. */
    void close() {
        if (destroyed) {
            Dialog stale = dialog;
            dialog = null;
            if (stale != null && stale.isShowing()) {
                try {
                    stale.dismiss();
                } catch (RuntimeException ignored) {
                    // La ventana ya no existe.
                }
            }
            return;
        }
        cleanup();
        Dialog current = dialog;
        dialog = null;
        if (current != null) {
            try {
                current.dismiss();
            } catch (RuntimeException ignored) {
                // La ventana ya no existe.
            }
        }
    }

    boolean isRecordingHardwareKey(int keyCode) {
        return !destroyed && recording && activeHardwareKey != 0
                && keyCode == activeHardwareKey && keyCode == recordingKeyCode;
    }

    void finishHardwareTalk() {
        if (!destroyed && recording) finishTalk();
    }

    private void cleanup() {
        if (destroyed) return;
        long lease;
        synchronized (engineLock) {
            destroyed = true;
            lease = engineLease;
            engineLease = 0L;
        }
        recording = false;
        activeHardwareKey = 0;
        recordingKeyCode = 0;
        try {
            recorder.cancel();
        } catch (RuntimeException ignored) {
            // Ya estaba libre.
        }
        speechGeneration++;
        pendingSpeech = null;
        VoiceTts.stop();
        restoreSpeechVolume();
        if (lease != 0L) VoiceEngine.releaseLeaseAsync(lease);
        activity.onVoiceSessionClosed(this);
    }

    private boolean handleKey(KeyEvent event) {
        if (destroyed) return true;
        int key = event.getKeyCode();
        int action = event.getAction();
        if (key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE) {
            if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) close();
            return true;
        }
        if (recording) {
            if (action == KeyEvent.ACTION_UP && key == recordingKeyCode) finishTalk();
            return true;
        }
        switch (state) {
            case PROCESSING:
                return true;
            case RESULTS:
                if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                    if (key == KeyEvent.KEYCODE_DPAD_UP) {
                        moveSelection(-1);
                    } else if (key == KeyEvent.KEYCODE_DPAD_DOWN) {
                        moveSelection(1);
                    } else if (key == KeyEvent.KEYCODE_DPAD_CENTER
                            || key == KeyEvent.KEYCODE_ENTER
                            || key == KeyEvent.KEYCODE_NUMPAD_ENTER) {
                        chooseSelected();
                    }
                }
                return true;
            case IDLE:
            case MESSAGE:
            default:
                if (isTalkKey(key)) {
                    if (action == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                        beginTalk(key);
                    }
                    return true;
                }
                // Mientras el panel está abierto las demás teclas no llegan al reproductor.
                return true;
        }
    }

    private static boolean isTalkKey(int key) {
        return key == KeyEvent.KEYCODE_DPAD_CENTER
                || key == KeyEvent.KEYCODE_ENTER
                || key == KeyEvent.KEYCODE_NUMPAD_ENTER
                || key == KeyEvent.KEYCODE_VOICE_ASSIST
                || key == KeyEvent.KEYCODE_ASSIST
                || key == KeyEvent.KEYCODE_SEARCH;
    }

    private void beginTalk(int keyCode) {
        if (recording || destroyed || state == State.PROCESSING) return;
        if (activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            showMessage("Permiso de micrófono necesario. Actívalo e inténtalo de nuevo.",
                    getString(R.string.voice_mic_permission));
            return;
        }
        if (state != State.LISTENING) VoiceTts.stop();
        restoreSpeechVolume();
        pendingSpeech = null;
        state = State.LISTENING;
        choices = Collections.emptyList();
        transcriptView.setVisibility(View.GONE);
        resultsView.setVisibility(View.GONE);
        levelView.setProgress(0);
        levelView.setVisibility(View.VISIBLE);
        stateView.setText(R.string.voice_state_listening);
        stateView.setTextColor(0xFF00B8D9);
        hintView.setText(R.string.voice_hint);
        recordingKeyCode = keyCode;
        recording = true;
        if (!recorder.start(activity.getApplicationContext(), captureCallback)) {
            recording = false;
            String error = recorder.lastError();
            showMessage(error == null || error.isEmpty()
                    ? "No se pudo abrir el micrófono." : error, null);
        }
    }

    private void finishTalk() {
        if (!recording || destroyed) return;
        recording = false;
        recordingKeyCode = 0;
        activeHardwareKey = 0;
        float[] pcm = recorder.stop();
        levelView.setProgress(0);
        levelView.setVisibility(View.GONE);
        if (destroyed) return;
        startRecognition(pcm);
    }

    private void startRecognition(float[] pcm) {
        if (destroyed) return;
        if (pcm.length == 0) {
            showMessage("No se escuchó nada. Mantén OK y habla.", "No se escuchó nada.");
            return;
        }
        state = State.PROCESSING;
        stateView.setText(R.string.voice_state_processing);
        stateView.setTextColor(COLOR_TEXT);
        hintView.setText("Un momento…");
        final float[] audio = pcm;
        new Thread(() -> {
            String text = VoiceEngine.transcribe(activity.getApplicationContext(), audio,
                    VoiceEngine.BEAM);
            String error = VoiceEngine.lastError();
            main.post(() -> {
                if (!destroyed) onRecognized(text, error);
            });
        }, "vibem3u-voice-recognize").start();
    }

    private void onRecognized(String text, String error) {
        if (destroyed) return;
        if (text == null) {
            showMessage("No pude entender el audio. Revisa Labs › Diagnóstico del micrófono.",
                    "No pude entender el audio.");
            return;
        }
        String clean = text.trim();
        if (clean.isEmpty()) {
            showMessage("No se escuchó ninguna palabra. Mantén OK y habla de nuevo.",
                    "No se escuchó ninguna palabra.");
            return;
        }
        transcriptView.setText("«" + clean + "»");
        transcriptView.setVisibility(View.VISIBLE);
        execute(VoiceCommandParser.parse(clean));
    }

    private void execute(VoiceIntent intent) {
        // Cada familia de funciones se apaga por separado en Labs › Funciones de voz. Si la
        // familia está apagada no se ejecuta nada: se avisa en el panel (y por TTS si «Responder
        // en voz» está activo). El maestro apagado ya impide abrir el panel.
        if (!LabsSettings.voiceFunctionEnabled(prefs, intent.action())) {
            String off = getString(R.string.labs_voice_function_off);
            showMessage(off, off);
            return;
        }
        switch (intent.action()) {
            case ZAP_CHANNEL:
                handleZap(intent);
                break;
            case CHANNEL_NEXT:
                closeAnd(() -> activity.zapBy(1, false));
                break;
            case CHANNEL_PREVIOUS:
                closeAnd(() -> activity.zapBy(-1, false));
                break;
            case VOLUME_UP:
                adjustVolume(AudioManager.ADJUST_RAISE);
                break;
            case VOLUME_DOWN:
                adjustVolume(AudioManager.ADJUST_LOWER);
                break;
            case VOLUME_MUTE:
                adjustVolume(AudioManager.ADJUST_MUTE);
                break;
            case GUIDE_OPEN:
                closeAnd(activity::openGuide);
                break;
            case GUIDE_CLOSE:
                closeAnd(() -> {
                    if (activity.isGuideVisible()) activity.closeGuide();
                });
                break;
            case SUBTITLES_ON:
            case SUBTITLES_OFF:
                handleSubtitles(intent.action() == VoiceIntent.Action.SUBTITLES_ON);
                break;
            case SETTINGS_OPEN:
                closeAnd(activity::openSettings);
                break;
            case SOURCES_OPEN:
                closeAnd(activity::openPlaybackSourceSelector);
                break;
            case FILTER_CATEGORY:
            case FILTER_ALL:
                handleFilter(intent);
                break;
            case EPG_GENRE:
            case EPG_CHANNEL:
            case EPG_NOW:
                handleEpg(intent);
                break;
            case UNKNOWN:
            default:
                showMessage("No entendí ese pedido. Prueba «pon TVN» o «qué películas de acción hay».",
                        "No entendí ese pedido.");
                break;
        }
    }

    private void closeAnd(Runnable action) {
        close();
        if (action != null) action.run();
    }

    private void adjustVolume(int direction) {
        AudioManager manager = (AudioManager) activity.getSystemService(Context.AUDIO_SERVICE);
        if (manager == null) {
            showMessage("No pude cambiar el volumen.", "No pude cambiar el volumen.");
            return;
        }
        try {
            manager.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction,
                    AudioManager.FLAG_SHOW_UI);
            close();
        } catch (RuntimeException error) {
            showMessage("No pude cambiar el volumen.", "No pude cambiar el volumen.");
        }
    }

    private void handleSubtitles(boolean enabled) {
        boolean changed = activity.applySubtitlesFromVoice(enabled);
        if (!changed) {
            showMessage("Este canal no tiene subtítulos disponibles.",
                    "Este canal no tiene subtítulos.");
        } else {
            showMessage(enabled ? "Subtítulos activados." : "Subtítulos desactivados.",
                    enabled ? "Subtítulos activados." : "Subtítulos desactivados.");
        }
    }

    private void handleZap(VoiceIntent intent) {
        ChannelCandidates candidates = buildChannelCandidates();
        if (candidates == null) {
            showMessage("Todavía no están disponibles los canales.", null);
            return;
        }
        List<VoiceChannelIndex.Match> matches = candidates.index.resolve(intent);
        if (matches.isEmpty()) {
            String wanted = intent.query() != null ? intent.query()
                    : (intent.channelNumber() >= 0 ? String.valueOf(intent.channelNumber())
                    : "ese canal");
            showMessage("No encontré «" + wanted + "».", "No encontré ese canal.");
            return;
        }
        if (matches.size() == 1) {
            int channel = candidates.channelIndexes.get(matches.get(0).index());
            closeAnd(() -> activity.playChannel(channel));
            return;
        }
        List<Choice> built = new ArrayList<>();
        for (int index = 0; index < matches.size() && index < MAX_RESULTS; index++) {
            VoiceChannelIndex.Match match = matches.get(index);
            int channel = candidates.channelIndexes.get(match.index());
            VoiceChannelIndex.Candidate candidate = match.candidate();
            String label = String.format(Locale.ROOT, "%03d  %s",
                    candidate.number(), candidate.name());
            built.add(new Choice(channel, label, candidate.name()));
        }
        extraChoices = Math.max(0, matches.size() - built.size());
        showChoices(built, 0);
        String speech = "Encontré varios canales. Elige con las flechas y pulsa OK.";
        maybeSpeak(speech);
    }

    private void handleFilter(VoiceIntent intent) {
        activity.rebuildGuideFilters();
        if (intent.action() == VoiceIntent.Action.FILTER_ALL) {
            closeAnd(() -> {
                activity.guideFilterIndex = 0;
                activity.openGuide();
            });
            return;
        }
        ChannelCandidates candidates = buildChannelCandidates();
        if (candidates == null) {
            showMessage("Todavía no están disponibles los canales.", null);
            return;
        }
        List<VoiceChannelIndex.Match> matches = candidates.index.resolve(intent);
        if (matches.isEmpty()) {
            String wanted = intent.query() != null ? intent.query() : "esa categoría";
            showMessage("No encontré canales de «" + wanted + "».",
                    "No encontré canales de esa categoría.");
            return;
        }
        String group = matches.get(0).candidate().group();
        int filter = -1;
        for (int index = 1; index < activity.guideFilters.size(); index++) {
            if (activity.guideFilters.get(index).equalsIgnoreCase(group)) {
                filter = index;
                break;
            }
        }
        if (filter < 0) {
            String wanted = intent.query() != null ? intent.query() : "esa categoría";
            showMessage("La Guía no tiene un filtro para «" + wanted + "».",
                    "La Guía no tiene ese filtro.");
            return;
        }
        final int selected = filter;
        closeAnd(() -> {
            activity.guideFilterIndex = selected;
            activity.openGuide();
        });
    }

    private void handleEpg(VoiceIntent intent) {
        EpgData epg = activity.epgData;
        if (epg == null || epg.getProgrammeCount() == 0) {
            showMessage("La guía todavía no está disponible.", "La guía todavía no está disponible.");
            return;
        }
        List<Channel> channels = activity.channels;
        if (channels.isEmpty()) {
            showMessage("Todavía no están disponibles los canales.", null);
            return;
        }
        VoiceIntent.Action action = intent.action();
        int filterChannel = -1;
        if (action == VoiceIntent.Action.EPG_NOW) {
            if (activity.channelIndex >= 0 && activity.channelIndex < channels.size()
                    && !AdultChannels.isAdult(channels.get(activity.channelIndex))) {
                filterChannel = activity.channelIndex;
            }
        } else if (action == VoiceIntent.Action.EPG_CHANNEL
                || intent.query() != null || intent.channelNumber() >= 0) {
            ChannelCandidates candidates = buildChannelCandidates();
            if (candidates == null) {
                showMessage("Todavía no están disponibles los canales.", null);
                return;
            }
            List<VoiceChannelIndex.Match> matches;
            if (intent.query() != null) {
                matches = candidates.index.search(intent.query());
            } else {
                matches = candidates.index.matchNumber(intent.channelNumber());
            }
            if (matches.isEmpty() && intent.channelNumber() >= 0) {
                matches = candidates.index.matchNumber(intent.channelNumber());
            }
            if (matches.isEmpty()) {
                String wanted = intent.query() != null ? intent.query()
                        : String.valueOf(intent.channelNumber());
                showMessage("No encontré el canal «" + wanted + "».",
                        "No encontré ese canal.");
                return;
            }
            filterChannel = candidates.channelIndexes.get(matches.get(0).index());
        }
        if (filterChannel < 0 && (intent.query() != null || intent.channelNumber() >= 0)) {
            showMessage("No encontré ese canal.", "No encontré ese canal.");
            return;
        }
        // Una pregunta de género sin canal («¿qué películas de acción hay?») no se ata al canal
        // actual. Solo las consultas sin género ni canal (EPG_NOW) usan el canal en reproducción.
        boolean explicitChannel = filterChannel >= 0;
        EpgCategories.Query query = epgQuery(intent);
        if (query != null && query.isEmpty()) query = null;
        if (filterChannel < 0 && query == null) {
            filterChannel = currentChannelIndex();
            if (filterChannel < 0) {
                showMessage("No hay un canal en reproducción.", null);
                return;
            }
        }

        long now = System.currentTimeMillis();
        long from = now;
        int hours = intent.hours();
        // Una pregunta abierta («¿qué películas de acción hay?») busca en una ventana útil:
        // seis horas. Las ventanas pedidas explícitamente («próximas 2 horas», «en 1 hora») y
        // el «ahora» se respetan tal cual.
        if (intent.action() == VoiceIntent.Action.EPG_GENRE && hours == 3
                && intent.seconds() < 0 && !intent.later()) {
            hours = 6;
        }
        if (intent.seconds() >= 0) {
            from = now + intent.seconds() * 1000L;
        } else if (intent.later()) {
            if (explicitChannel) {
                EpgProgramme current = epg.findCurrent(channels.get(filterChannel).getTvgId(), now);
                if (current != null) from = Math.max(now, current.getStopMillis());
            }
        }
        long to = hours <= 0 ? from + 1L : from + hours * HOUR_MS;
        if (to <= from) to = from + 1L;

        Map<String, Integer> guideToChannel = new HashMap<>();
        Map<String, String> aliases = epg.getGuideAliases();
        for (int index = 0; index < channels.size(); index++) {
            Channel channel = channels.get(index);
            if (AdultChannels.isAdult(channel)) continue;
            String tvgId = channel.getTvgId();
            if (tvgId == null || tvgId.isEmpty()) continue;
            guideToChannel.putIfAbsent(tvgId, index);
            String source = aliases.get(tvgId);
            if (source != null) guideToChannel.putIfAbsent(source, index);
        }

        List<EpgProgramme> found;
        if (query == null) {
            found = epg.findInWindow(channels.get(filterChannel).getTvgId(), from, to);
        } else {
            found = epg.findProgrammes(query, from, to);
            // Sin canal explícito (p. ej. «¿qué películas de acción hay?») no hay que mirar
            // channels.get(-1): la búsqueda es abierta y se filtra por los canales de la guía.
            Channel only = explicitChannel ? channels.get(filterChannel) : null;
            boolean onlyChannel = explicitChannel;
            List<EpgProgramme> kept = new ArrayList<>();
            for (EpgProgramme programme : found) {
                if (onlyChannel) {
                    if (!programmeMatchesChannel(programme, only, aliases)) continue;
                } else {
                    if (!guideToChannel.containsKey(programme.getChannelId())) continue;
                    if (intent.later() && intent.seconds() < 0
                            && programme.getStartMillis() < now) {
                        continue;
                    }
                }
                kept.add(programme);
            }
            found = kept;
        }

        List<Choice> built = new ArrayList<>();
        int total = found.size();
        for (int index = 0; index < found.size() && built.size() < MAX_RESULTS; index++) {
            EpgProgramme programme = found.get(index);
            int channel;
            if (query == null || explicitChannel) {
                channel = filterChannel;
            } else {
                Integer mapped = guideToChannel.get(programme.getChannelId());
                if (mapped == null) continue;
                channel = mapped;
            }
            if (channel < 0 || channel >= channels.size()) continue;
            String channelName = channels.get(channel).getName();
            boolean onAir = programme.getStartMillis() <= now && now < programme.getStopMillis();
            String when = onAir ? "Ahora" : formatClock(programme.getStartMillis());
            String title = programme.getTitle() == null ? "" : programme.getTitle().trim();
            String label = when + "  " + channelName + " · " + title;
            String spoken = (onAir ? "Ahora, en " : "A las " + formatClock(programme.getStartMillis())
                    + ", en ") + channelName + ", " + title + ".";
            built.add(new Choice(channel, label, spoken));
        }
        if (built.isEmpty()) {
            String when;
            if (intent.seconds() > 0) when = "en ese horario";
            else if (hours <= 0) when = "ahora";
            else if (intent.later()) when = "después";
            else when = "en las próximas " + hours + " horas";
            showMessage("No encontré programas para eso " + when + ".",
                    "No encontré programas para eso " + when + ".");
            return;
        }
        int selected = 0;
        for (int index = 0; index < built.size(); index++) {
            if (built.get(index).channelIndex == activity.channelIndex) {
                selected = index;
                break;
            }
        }
        extraChoices = Math.max(0, total - built.size());
        showChoices(built, selected);
        speakProgrammes(built, total);
    }

    private EpgCategories.Query epgQuery(VoiceIntent intent) {
        List<String> genres = new ArrayList<>();
        if (intent.genre() != null && !intent.genre().isEmpty()) genres.add(intent.genre());
        String type = null;
        if (intent.filmsOnly()) type = EpgCategories.MOVIE;
        else if (intent.seriesOnly()) type = EpgCategories.SERIES;
        if (type == null && genres.isEmpty()) return null;
        return EpgCategories.Query.of(type, genres.toArray(new String[0]));
    }

    private static boolean programmeMatchesChannel(EpgProgramme programme, Channel channel,
                                                   Map<String, String> aliases) {
        String id = programme.getChannelId();
        if (id == null) return false;
        String tvgId = channel.getTvgId();
        if (id.equals(tvgId)) return true;
        String source = tvgId == null ? null : aliases.get(tvgId);
        return source != null && source.equals(id);
    }

    private void speakProgrammes(List<Choice> built, int total) {
        if (built.isEmpty()) return;
        if (total <= 1) {
            maybeSpeak(built.get(0).spoken);
            return;
        }
        StringBuilder speech = new StringBuilder("Encontré ")
                .append(total).append(total == 1 ? " opción. " : " opciones. ");
        int limit = Math.min(3, built.size());
        for (int index = 0; index < limit; index++) {
            speech.append(built.get(index).spoken).append(' ');
        }
        if (total > limit) speech.append("Hay más en pantalla.");
        maybeSpeak(speech.toString().trim());
    }

    private void showChoices(List<Choice> built, int selected) {
        choices = built;
        selectedChoice = Math.max(0, Math.min(selected, Math.max(0, built.size() - 1)));
        state = State.RESULTS;
        stateView.setText(R.string.voice_state_results);
        stateView.setTextColor(COLOR_TEXT);
        hintView.setText("▲ ▼ elige · OK abre el canal · Atrás cierra.");
        levelView.setVisibility(View.GONE);
        renderChoices();
    }

    private void renderChoices() {
        SpannableStringBuilder text = new SpannableStringBuilder();
        for (int index = 0; index < choices.size(); index++) {
            if (index > 0) text.append('\n');
            int start = text.length();
            Choice choice = choices.get(index);
            text.append(index == selectedChoice ? "› " : "  ").append(choice.label);
            int end = text.length();
            text.setSpan(new StyleSpan(index == selectedChoice
                    ? Typeface.BOLD : Typeface.NORMAL), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            text.setSpan(new ForegroundColorSpan(index == selectedChoice
                    ? COLOR_FOCUS : COLOR_TEXT), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (extraChoices > 0) {
            text.append("\n  … y ").append(String.valueOf(extraChoices)).append(" más");
        }
        resultsView.setText(text);
        resultsView.setVisibility(View.VISIBLE);
    }

    private void moveSelection(int delta) {
        if (choices.isEmpty()) return;
        int next = Math.max(0, Math.min(choices.size() - 1, selectedChoice + delta));
        if (next == selectedChoice) return;
        selectedChoice = next;
        renderChoices();
    }

    private void chooseSelected() {
        if (choices.isEmpty() || selectedChoice < 0 || selectedChoice >= choices.size()) return;
        Choice choice = choices.get(selectedChoice);
        if (choice.channelIndex < 0) return;
        closeAnd(() -> activity.playChannel(choice.channelIndex));
    }

    private void showMessage(String display, String speech) {
        if (destroyed) return;
        state = State.MESSAGE;
        choices = Collections.emptyList();
        stateView.setText(R.string.voice_state_message);
        stateView.setTextColor(COLOR_TEXT);
        hintView.setText("Mantén OK para hablar · Atrás para cerrar.");
        levelView.setVisibility(View.GONE);
        resultsView.setText(display);
        resultsView.setVisibility(View.VISIBLE);
        if (speech != null) maybeSpeak(speech);
    }

    private ChannelCandidates buildChannelCandidates() {
        List<Channel> channels = activity.channels;
        if (channels.isEmpty()) return null;
        List<VoiceChannelIndex.Candidate> candidates = new ArrayList<>();
        List<Integer> channelIndexes = new ArrayList<>();
        for (int index = 0; index < channels.size(); index++) {
            Channel channel = channels.get(index);
            if (AdultChannels.isAdult(channel)) continue;
            int number = activity.publishedPlaybackCatalog.numberFor(channel, index + 1);
            candidates.add(new VoiceChannelIndex.Candidate(
                    channel.getName(), channel.getGroup(), number));
            channelIndexes.add(index);
        }
        if (candidates.isEmpty()) return null;
        return new ChannelCandidates(new VoiceChannelIndex(candidates), channelIndexes);
    }

    private int currentChannelIndex() {
        if (activity.channelIndex < 0 || activity.channelIndex >= activity.channels.size()) {
            return -1;
        }
        Channel channel = activity.channels.get(activity.channelIndex);
        return AdultChannels.isAdult(channel) ? -1 : activity.channelIndex;
    }

    private String formatClock(long millis) {
        if (timeFormat == null) {
            timeFormat = new SimpleDateFormat("HH:mm", Locale.getDefault());
        }
        return timeFormat.format(new Date(millis));
    }

    private void maybeSpeak(String text) {
        if (destroyed || text == null || text.trim().isEmpty()) return;
        if (!LabsSettings.respondEnabled(prefs)) return;
        VoiceTts.State tts = VoiceTts.state();
        if (tts == VoiceTts.State.AVAILABLE) {
            speakNow(text);
            return;
        }
        if (tts == VoiceTts.State.UNCHECKED || tts == VoiceTts.State.CHECKING) {
            pendingSpeech = text;
            VoiceTts.probe(activity, () -> {
                if (destroyed || pendingSpeech == null) return;
                String pending = pendingSpeech;
                pendingSpeech = null;
                if (VoiceTts.state() == VoiceTts.State.AVAILABLE) speakNow(pending);
            });
        }
    }

    private void speakNow(String text) {
        if (destroyed) return;
        restoreSpeechVolume();
        int generation = ++speechGeneration;
        ExoPlayer target = activity.player;
        if (target != null) {
            try {
                volumeBeforeSpeech = target.getVolume();
                target.setVolume(0f);
                speechPlayer = target;
                speechMuted = true;
            } catch (RuntimeException ignored) {
                speechPlayer = null;
                speechMuted = false;
            }
        }
        UtteranceProgressListener listener = new UtteranceProgressListener() {
            @Override
            public void onStart(String utteranceId) {
            }

            @Override
            public void onDone(String utteranceId) {
                main.post(() -> {
                    if (generation == speechGeneration) restoreSpeechVolume();
                });
            }

            @Override
            public void onError(String utteranceId) {
                main.post(() -> {
                    if (generation == speechGeneration) restoreSpeechVolume();
                });
            }
        };
        boolean started = VoiceTts.speak(text, listener);
        if (!started) {
            if (generation == speechGeneration) restoreSpeechVolume();
        }
    }

    private void restoreSpeechVolume() {
        if (speechMuted && speechPlayer != null) {
            try {
                speechPlayer.setVolume(volumeBeforeSpeech);
            } catch (RuntimeException ignored) {
                // El reproductor cambió o se liberó mientras hablaba el TTS.
            }
        }
        speechMuted = false;
        speechPlayer = null;
        volumeBeforeSpeech = 1f;
    }

    private String getString(int resource) {
        return activity.getString(resource);
    }
}
