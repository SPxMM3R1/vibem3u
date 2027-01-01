package cl.streambox.tv;

import android.Manifest;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import cl.streambox.tv.voice.VoiceEngine;
import cl.streambox.tv.voice.LabsVoiceActivity;
import cl.streambox.tv.voice.VoiceTts;

/**
 * Opciones › Labs: página, candado y acciones del módulo experimental. Todo lo de Labs está
 * aquí y en {@link LabsVoiceActivity}; el resto de la app solo conoce la pestaña y el candado.
 */
final class LabsPanel {
    private final SettingsActivity activity;
    private final SharedPreferences prefs;

    private LinearLayout content;
    private LinearLayout lockedContainer;
    private LinearLayout lockedActions;
    private LinearLayout voiceActions;
    private LinearLayout statusContainer;
    private LinearLayout actions;
    private View sideColumn;
    private View imageEntry;
    private TextView intro;
    private Switch voiceSwitch;
    private Switch respondSwitch;
    private TextView voiceStatus;
    private TextView respondStatus;
    private View voiceRow;
    private View respondRow;
    private View lockedRow;
    private View testRow;
    private View diagRow;
    private View keyRow;
    private View copyRow;
    private View resetRow;
    private View lockRow;
    private View functionsRow;
    private TextView micValue;
    private TextView asrValue;
    private TextView ttsValue;
    private TextView keyValue;

    private boolean bound;
    private boolean suppress;
    private boolean destroyed;
    private boolean probingTts;
    private boolean tabVisible;
    private Dialog pinDialog;
    private Dialog functionsDialog;

    LabsPanel(SettingsActivity activity) {
        this.activity = activity;
        this.prefs = activity.getSharedPreferences(SettingsActivity.PREFS, Context.MODE_PRIVATE);
    }

    void bind() {
        content = activity.findViewById(R.id.labs_content);
        lockedContainer = activity.findViewById(R.id.labs_locked_container);
        lockedActions = activity.findViewById(R.id.labs_locked_actions);
        voiceActions = activity.findViewById(R.id.labs_voice_actions);
        statusContainer = activity.findViewById(R.id.labs_status_container);
        actions = activity.findViewById(R.id.labs_actions);
        sideColumn = activity.findViewById(R.id.labs_side_column);
        imageEntry = activity.findViewById(R.id.image_quality_enabled);
        intro = activity.findViewById(R.id.labs_intro);
        voiceSwitch = activity.findViewById(R.id.labs_voice_enabled);
        respondSwitch = activity.findViewById(R.id.labs_voice_respond);
        voiceStatus = activity.findViewById(R.id.labs_voice_enabled_status);
        respondStatus = activity.findViewById(R.id.labs_voice_respond_status);
        voiceRow = activity.findViewById(R.id.labs_voice_row);
        respondRow = activity.findViewById(R.id.labs_respond_row);
        if (content == null || lockedContainer == null || lockedActions == null
                || voiceActions == null || statusContainer == null || actions == null
                || intro == null || voiceSwitch == null || respondSwitch == null
                || voiceStatus == null || respondStatus == null || voiceRow == null
                || respondRow == null) {
            return;
        }
        bound = true;

        voiceSwitch.setText(activity.twoLine(
                activity.getString(R.string.labs_voice_title),
                activity.getString(R.string.labs_voice_description), 9f / 13f, activity.dp(15)));
        respondSwitch.setText(activity.twoLine(
                activity.getString(R.string.labs_respond_title),
                activity.getString(R.string.labs_respond_description), 9f / 13f, activity.dp(15)));

        lockedRow = activity.settingsActionRow(
                activity.getString(R.string.labs_unlock_title),
                activity.getString(R.string.labs_unlock_detail),
                activity.getString(R.string.labs_unlock_action));
        lockedRow.setOnClickListener(view -> promptUnlock());
        lockedActions.addView(lockedRow);

        testRow = actionRow(R.string.labs_voice_test_title, R.string.labs_voice_test_detail,
                R.string.labs_voice_test_action, () -> openVoice(false));
        voiceActions.addView(testRow);
        diagRow = actionRow(R.string.labs_mic_diag_title, R.string.labs_mic_diag_detail,
                R.string.labs_mic_diag_action, () -> openVoice(true));
        voiceActions.addView(diagRow);
        keyRow = activity.settingsActionRow(
                activity.getString(R.string.labs_key_title),
                activity.getString(R.string.labs_key_detail), "");
        keyValue = lastValueOf(keyRow);
        keyRow.setOnClickListener(view -> showActivationDialog());
        voiceActions.addView(keyRow);
        // La fila «Modelo» del mockup se reemplaza por «Funciones de voz» para que la columna
        // izquierda siga midiendo lo mismo; «Español incluido» pasa al estado de TinyASR.
        functionsRow = actionRow(R.string.labs_voice_functions_title,
                R.string.labs_voice_functions_detail,
                R.string.labs_voice_functions_action, this::showVoiceFunctionsDialog);
        setBottomMargin(functionsRow, 0);
        voiceActions.addView(functionsRow);

        micValue = addStatusRow(R.string.labs_state_mic);
        asrValue = addStatusRow(R.string.labs_state_asr);
        ttsValue = addStatusRow(R.string.labs_state_tts);

        copyRow = actionRow(R.string.labs_copy_title, R.string.labs_copy_detail,
                R.string.labs_copy_action, this::copyDiagnostics);
        actions.addView(copyRow);
        resetRow = actionRow(R.string.labs_reset_title, R.string.labs_reset_detail,
                R.string.labs_reset_action, this::confirmReset);
        actions.addView(resetRow);
        lockRow = actionRow(R.string.labs_lock_title, R.string.labs_lock_detail,
                R.string.labs_lock_action, this::confirmLock);
        actions.addView(lockRow);
        setBottomMargin(copyRow, 8);
        setBottomMargin(resetRow, 8);
        setBottomMargin(lockRow, 0);
        linkFocus();

        voiceSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (suppress) return;
            prefs.edit().putBoolean(LabsSettings.KEY_VOICE_ENABLED, checked).apply();
            if (!checked) {
                // stop() cierra el motor TTS y descarta callbacks de sonda; la disponibilidad
                // ya comprobada se conserva para que el estado visible no cambie.
                probingTts = false;
                VoiceTts.stop();
            }
            refresh();
        });
        respondSwitch.setOnCheckedChangeListener((button, checked) -> {
            if (suppress) return;
            prefs.edit().putBoolean(LabsSettings.KEY_VOICE_RESPOND, checked).apply();
            if (!checked) {
                probingTts = false;
                VoiceTts.stop();
            }
            refresh();
        });
        refresh();
    }

    private View actionRow(int title, int detail, int value, Runnable click) {
        View row = activity.settingsActionRow(
                activity.getString(title), activity.getString(detail), activity.getString(value));
        row.setOnClickListener(view -> click.run());
        return row;
    }

    private static TextView lastValueOf(View row) {
        if (!(row instanceof ViewGroup)) return null;
        ViewGroup group = (ViewGroup) row;
        if (group.getChildCount() == 0) return null;
        View heading = group.getChildAt(0);
        if (!(heading instanceof ViewGroup)) return null;
        ViewGroup line = (ViewGroup) heading;
        if (line.getChildCount() < 2) return null;
        View last = line.getChildAt(line.getChildCount() - 1);
        return last instanceof TextView ? (TextView) last : null;
    }

    private void setBottomMargin(View row, int marginDp) {
        ViewGroup.LayoutParams params = row.getLayoutParams();
        if (!(params instanceof ViewGroup.MarginLayoutParams)) return;
        ((ViewGroup.MarginLayoutParams) params).bottomMargin =
                marginDp == 0 ? 0 : activity.dp(marginDp);
        row.setLayoutParams(params);
    }

    /** Enlaza las dos columnas: ◀ ▶ pasa de una a la otra; las acciones comparten ESTADO. */
    private void linkFocus() {
        if (imageEntry == null || voiceSwitch == null) return;
        View[] leftColumn = {voiceSwitch, respondSwitch, testRow, diagRow, keyRow, functionsRow};
        for (View view : leftColumn) {
            if (view != null) view.setNextFocusRightId(imageEntry.getId());
        }
        imageEntry.setNextFocusLeftId(voiceSwitch.getId());
        View[] rightActions = {copyRow, resetRow, lockRow};
        for (View view : rightActions) {
            if (view != null) view.setNextFocusLeftId(voiceSwitch.getId());
        }
    }

    private TextView addStatusRow(int label) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);
        TextView title = activity.rowText(activity.getString(label), 13f,
                activity.getColorStateList(R.color.settings_row_title));
        row.addView(title, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        TextView value = activity.rowText("", 11f,
                ColorStateList.valueOf(0x9EFFFFFF));
        LinearLayout.LayoutParams valueParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        valueParams.setMarginStart(activity.dp(12));
        row.addView(value, valueParams);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        if (statusContainer.getChildCount() > 0) params.topMargin = activity.dp(8);
        statusContainer.addView(row, params);
        return value;
    }

    void onTabShown(boolean requestFocus) {
        if (!bound || destroyed) return;
        tabVisible = true;
        refresh();
        if (requestFocus && !LabsAccess.isUnlocked(activity)) promptUnlock();
    }

    void onTabHidden() {
        tabVisible = false;
        if (sideColumn != null) sideColumn.setVisibility(View.GONE);
    }

    void onResume() {
        if (bound && !destroyed && tabVisible) refresh();
    }

    void onDestroy() {
        destroyed = true;
        // La sonda de disponibilidad no debe dejar el motor TTS enlazado ni callbacks que
        // retengan la Activity de Opciones. Se conserva el estado AVAILABLE ya comprobado.
        VoiceTts.releaseEngine();
        if (pinDialog != null && pinDialog.isShowing()) {
            try {
                pinDialog.dismiss();
            } catch (RuntimeException ignored) {
                // La ventana ya se fue.
            }
        }
        pinDialog = null;
        if (functionsDialog != null && functionsDialog.isShowing()) {
            try {
                functionsDialog.dismiss();
            } catch (RuntimeException ignored) {
                // La ventana ya se fue.
            }
        }
        functionsDialog = null;
    }

    View firstFocus() {
        if (!bound) return null;
        if (!LabsAccess.isUnlocked(activity)) return lockedRow;
        if (voiceSwitch != null && voiceSwitch.isEnabled()) return voiceSwitch;
        if (diagRow != null) return diagRow;
        return lockedRow;
    }

    private void promptUnlock() {
        if (destroyed || LabsAccess.isUnlocked(activity)) {
            refresh();
            return;
        }
        if (pinDialog != null && pinDialog.isShowing()) return;
        Dialog dialog = AdultChannelScenes.showLabsUnlock(activity, () -> {
            refresh();
            View first = firstFocus();
            if (first != null) first.requestFocus();
        });
        final Dialog shown = dialog;
        pinDialog = dialog;
        SceneDialog.hideHostWhileShown(dialog, activity.findViewById(R.id.settings_root));
        dialog.setOnDismissListener(ignored -> {
            if (pinDialog == shown) pinDialog = null;
            if (!destroyed) refresh();
        });
    }

    void refresh() {
        if (!bound || destroyed) return;
        boolean unlocked = LabsAccess.isUnlocked(activity);
        content.setVisibility(unlocked ? View.VISIBLE : View.GONE);
        lockedContainer.setVisibility(unlocked ? View.GONE : View.VISIBLE);
        if (sideColumn != null) {
            sideColumn.setVisibility(unlocked && tabVisible ? View.VISIBLE : View.GONE);
        }
        intro.setText(unlocked ? R.string.labs_intro : R.string.labs_locked_intro);
        if (!unlocked) return;

        // Solo ABI: no cargar libtinyasr_jni.so por mostrar/desbloquear Labs. El motor se
        // carga recién al abrir una sesión de voz o una prueba real.
        boolean supported = VoiceEngine.isSupportedAbi();
        VoiceTts.State ttsState = VoiceTts.state();
        if (!probingTts && (ttsState == VoiceTts.State.UNCHECKED
                || ttsState == VoiceTts.State.CHECKING)) {
            probingTts = true;
            VoiceTts.probe(activity, () -> {
                probingTts = false;
                refresh();
            });
        }
        boolean ttsReady = ttsState == VoiceTts.State.AVAILABLE;
        boolean voiceWanted = prefs.getBoolean(LabsSettings.KEY_VOICE_ENABLED, false);
        boolean respondWanted = prefs.getBoolean(LabsSettings.KEY_VOICE_RESPOND, false);
        boolean voiceOn = supported && voiceWanted;

        suppress = true;
        voiceSwitch.setEnabled(supported);
        voiceSwitch.setChecked(voiceWanted && supported);
        voiceSwitch.setAlpha(supported ? 1f : 0.55f);
        voiceStatus.setAlpha(supported ? 1f : 0.55f);
        if (!supported) {
            setStatus(voiceStatus, R.string.labs_unavailable, 0x9EFFFFFF);
        } else {
            activity.updateSwitchStatus(voiceStatus, voiceWanted);
        }

        // «Responder en voz» es una función de la voz: apagado el maestro (o sin TTS) queda
        // deshabilitado y se muestra apagado, aunque la preferencia se conserve para cuando
        // vuelva a estar disponible.
        boolean respondEnabled = voiceOn && ttsReady;
        respondSwitch.setEnabled(respondEnabled);
        respondSwitch.setChecked(respondWanted && respondEnabled);
        respondSwitch.setAlpha(respondEnabled ? 1f : 0.45f);
        respondStatus.setAlpha(respondEnabled ? 1f : 0.45f);
        respondRow.setAlpha(respondEnabled ? 1f : 0.45f);
        if (!supported) {
            setStatus(respondStatus, R.string.labs_unavailable, 0x9EFFFFFF);
        } else if (ttsState == VoiceTts.State.AVAILABLE) {
            activity.updateSwitchStatus(respondStatus, respondWanted && respondEnabled);
        } else if (ttsState == VoiceTts.State.CHECKING || ttsState == VoiceTts.State.UNCHECKED) {
            setStatus(respondStatus, R.string.labs_tts_checking, 0x9EFFFFFF);
        } else {
            setStatus(respondStatus, R.string.labs_tts_missing, 0x9EFFFFFF);
        }

        boolean testEnabled = voiceOn;
        testRow.setEnabled(testEnabled);
        testRow.setAlpha(testEnabled ? 1f : 0.45f);
        diagRow.setEnabled(true);
        diagRow.setAlpha(1f);
        keyRow.setEnabled(voiceOn);
        keyRow.setAlpha(voiceOn ? 1f : 0.45f);
        if (functionsRow != null) {
            functionsRow.setEnabled(voiceOn);
            functionsRow.setAlpha(voiceOn ? 1f : 0.45f);
        }
        if (keyValue != null) {
            int activation = LabsSettings.activation(prefs);
            keyValue.setText(activation == LabsSettings.ACTIVATION_VOICE_BUTTON
                    ? R.string.labs_key_voice_button
                    : activation == LabsSettings.ACTIVATION_PLAY_PAUSE
                    ? R.string.labs_key_play_pause
                    : R.string.labs_key_onscreen);
        }

        boolean mic = activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
        setStatus(micValue, mic ? R.string.labs_mic_granted : R.string.labs_mic_denied,
                mic ? 0xFF00B8D9 : 0x9EFFFFFF);
        VoiceEngine.State engineState = VoiceEngine.state();
        int engineText;
        int engineColor = 0x9EFFFFFF;
        switch (engineState) {
            case READY:
                engineText = R.string.labs_asr_loaded;
                engineColor = 0xFF00B8D9;
                break;
            case LOADING:
                engineText = R.string.labs_asr_loading;
                break;
            case UNAVAILABLE:
                engineText = R.string.labs_asr_unavailable;
                break;
            case ERROR:
                engineText = R.string.labs_asr_error;
                engineColor = 0xFFFFC266;
                break;
            case UNLOADED:
            default:
                engineText = R.string.labs_asr_unloaded;
                break;
        }
        // «Español incluido» vive aquí: el estado del modelo sigue legible con su lenguaje.
        setStatus(asrValue, activity.getString(R.string.labs_asr_state_language,
                activity.getString(engineText)), engineColor);
        int ttsText;
        int ttsColor = 0x9EFFFFFF;
        switch (ttsState) {
            case AVAILABLE:
                ttsText = VoiceTts.usingOnlineFallback()
                        ? R.string.labs_tts_available_online
                        : R.string.labs_tts_available;
                ttsColor = 0xFF00B8D9;
                break;
            case MISSING:
                ttsText = R.string.labs_tts_missing;
                ttsColor = 0xFFFFC266;
                break;
            case ERROR:
                ttsText = R.string.labs_asr_unavailable;
                ttsColor = 0xFFFFC266;
                break;
            case UNCHECKED:
            case CHECKING:
            default:
                ttsText = R.string.labs_tts_checking;
                break;
        }
        setStatus(ttsValue, ttsText, ttsColor);
        suppress = false;
    }

    private void setStatus(TextView view, int text, int color) {
        if (view == null) return;
        setStatus(view, activity.getString(text), color);
    }

    private void setStatus(TextView view, CharSequence text, int color) {
        if (view == null) return;
        view.setText(text);
        view.setTextColor(color);
    }

    private void openVoice(boolean diagnostic) {
        if (!LabsAccess.isUnlocked(activity)) {
            promptUnlock();
            return;
        }
        if (!diagnostic) {
            // La prueba real se hace sobre el reproductor: necesita canales, EPG y el audio
            // del canal. Se guardan las opciones y MainActivity abre el panel al volver.
            activity.requestVoiceTest();
            return;
        }
        Intent intent = new Intent(activity, LabsVoiceActivity.class);
        intent.putExtra(LabsVoiceActivity.EXTRA_MODE, LabsVoiceActivity.MODE_DIAGNOSTIC);
        activity.startActivity(intent);
    }

    private void showActivationDialog() {
        if (!LabsAccess.isUnlocked(activity)) return;
        Dialog dialog = SceneDialog.create(activity, R.layout.dialog_scene);
        ((TextView) dialog.findViewById(R.id.scene_kicker)).setText(R.string.labs_pin_kicker);
        ((TextView) dialog.findViewById(R.id.scene_title)).setText(R.string.labs_key_title);
        ((TextView) dialog.findViewById(R.id.scene_message))
                .setText(R.string.labs_key_dialog_message);
        Button screen = dialog.findViewById(R.id.scene_primary);
        Button voice = dialog.findViewById(R.id.scene_danger);
        Button hold = dialog.findViewById(R.id.scene_secondary);
        if (screen == null || voice == null || hold == null) return;
        // La escena tiene tres acciones: el botón reservado a lo destructivo se reutiliza
        // aquí como opción neutra para «Botón de voz».
        voice.setVisibility(View.VISIBLE);
        voice.setBackgroundResource(R.drawable.scene24_button);
        voice.setTextColor(activity.getColorStateList(R.color.scene24_button_text));
        screen.setText(R.string.labs_key_dialog_screen);
        voice.setText(R.string.labs_key_dialog_voice);
        hold.setText(R.string.labs_key_dialog_play_pause);
        screen.setOnClickListener(view -> chooseActivation(dialog,
                LabsSettings.ACTIVATION_ON_SCREEN));
        voice.setOnClickListener(view -> chooseActivation(dialog,
                LabsSettings.ACTIVATION_VOICE_BUTTON));
        hold.setOnClickListener(view -> chooseActivation(dialog,
                LabsSettings.ACTIVATION_PLAY_PAUSE));
        int current = LabsSettings.activation(prefs);
        View initial = current == LabsSettings.ACTIVATION_VOICE_BUTTON ? voice
                : current == LabsSettings.ACTIVATION_PLAY_PAUSE ? hold : screen;
        dialog.setOnShowListener(ignored -> initial.requestFocus());
        dialog.show();
        SceneDialog.hideSystemBars(dialog);
        SceneDialog.hideHostWhileShown(dialog, activity.findViewById(R.id.settings_root));
    }

    private void chooseActivation(Dialog dialog, int activation) {
        prefs.edit().putInt(LabsSettings.KEY_ACTIVATION, activation).apply();
        dialog.dismiss();
        refresh();
    }

    /**
     * Labs › Funciones de voz: los tres interruptores que apagan por separado Canales y zapeo,
     * Reproducción y Guía, y Consultas de la guía. Se abre desde la fila de la columna izquierda
     * (donde estaba «Modelo»); el maestro de voz y «Responder en voz» siguen en la página.
     */
    private void showVoiceFunctionsDialog() {
        if (destroyed || !LabsAccess.isUnlocked(activity)) return;
        if (functionsDialog != null && functionsDialog.isShowing()) return;
        Dialog dialog = SceneDialog.create(activity, R.layout.dialog_labs_voice_functions);
        Switch channels = dialog.findViewById(R.id.labs_voice_fn_channels);
        Switch controls = dialog.findViewById(R.id.labs_voice_fn_controls);
        Switch guide = dialog.findViewById(R.id.labs_voice_fn_guide);
        TextView channelsStatus = dialog.findViewById(R.id.labs_voice_fn_channels_status);
        TextView controlsStatus = dialog.findViewById(R.id.labs_voice_fn_controls_status);
        TextView guideStatus = dialog.findViewById(R.id.labs_voice_fn_guide_status);
        TextView message = dialog.findViewById(R.id.labs_voice_functions_message);
        Button done = dialog.findViewById(R.id.labs_voice_functions_done);
        if (channels == null || controls == null || guide == null
                || channelsStatus == null || controlsStatus == null || guideStatus == null
                || message == null || done == null) {
            return;
        }
        channels.setText(functionText(R.string.labs_voice_fn_channels_title,
                R.string.labs_voice_fn_channels_detail));
        controls.setText(functionText(R.string.labs_voice_fn_controls_title,
                R.string.labs_voice_fn_controls_detail));
        guide.setText(functionText(R.string.labs_voice_fn_guide_title,
                R.string.labs_voice_fn_guide_detail));
        boolean supported = VoiceEngine.isSupportedAbi();
        boolean voiceOn = supported && prefs.getBoolean(LabsSettings.KEY_VOICE_ENABLED, false);
        message.setText(voiceOn ? R.string.labs_voice_functions_message
                : R.string.labs_voice_functions_message_locked);
        // Título con foco amarillo y descripción tenue, como las filas de la página; el estado
        // («Activada» / «Apagada») va a la derecha y también se apaga con el maestro.
        ColorStateList titleColors = new ColorStateList(
                new int[][]{new int[]{android.R.attr.state_focused}, new int[0]},
                new int[]{0xFFFFD54A, 0xDBFFFFFF});
        bindFunctionSwitch(channels, channelsStatus, LabsSettings.KEY_VOICE_CHANNELS,
                voiceOn, titleColors);
        bindFunctionSwitch(controls, controlsStatus, LabsSettings.KEY_VOICE_CONTROLS,
                voiceOn, titleColors);
        bindFunctionSwitch(guide, guideStatus, LabsSettings.KEY_VOICE_GUIDE,
                voiceOn, titleColors);
        done.setOnClickListener(view -> dialog.dismiss());
        dialog.setOnShowListener(ignored -> {
            View first = channels.isEnabled() ? channels
                    : controls.isEnabled() ? controls
                    : guide.isEnabled() ? guide : done;
            first.requestFocus();
        });
        dialog.setOnDismissListener(ignored -> {
            if (functionsDialog == dialog) functionsDialog = null;
            if (destroyed) return;
            refresh();
            if (functionsRow != null) functionsRow.requestFocus();
        });
        functionsDialog = dialog;
        dialog.show();
        SceneDialog.hideSystemBars(dialog);
        SceneDialog.hideHostWhileShown(dialog, activity.findViewById(R.id.settings_root));
    }

    /** Título blanco y descripción tenue, como los interruptores de la página de Labs. */
    private CharSequence functionText(int title, int detail) {
        return activity.twoLine(activity.getString(title), activity.getString(detail),
                9f / 13f, activity.dp(15));
    }

    private void bindFunctionSwitch(Switch toggle, TextView status, String key,
                                    boolean voiceOn, ColorStateList titleColors) {
        toggle.setTextColor(titleColors);
        toggle.setEnabled(voiceOn);
        toggle.setAlpha(voiceOn ? 1f : 0.45f);
        status.setAlpha(voiceOn ? 1f : 0.45f);
        boolean enabled = voiceOn && prefs.getBoolean(key, true);
        toggle.setChecked(enabled);
        renderFunctionStatus(status, enabled);
        toggle.setOnCheckedChangeListener((button, checked) -> {
            prefs.edit().putBoolean(key, checked).apply();
            renderFunctionStatus(status, checked);
        });
    }

    private void renderFunctionStatus(TextView status, boolean enabled) {
        status.setText(enabled ? R.string.labs_voice_fn_on : R.string.labs_voice_fn_off);
        status.setTextColor(enabled ? 0xFF00B8D9 : 0x9EFFFFFF);
    }

    private void copyDiagnostics() {
        StringBuilder out = new StringBuilder();
        out.append("VibeM3U ").append(BuildConfig.VERSION_NAME).append('\n');
        out.append("Equipo: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
        out.append("Android: ").append(Build.VERSION.RELEASE)
                .append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n");
        out.append("ABIs: ").append(String.join(",", Build.SUPPORTED_ABIS)).append('\n');
        out.append("Labs: ").append(LabsAccess.isUnlocked(activity) ? "abierto" : "bloqueado")
                .append('\n');
        out.append("Voz: ").append(prefs.getBoolean(LabsSettings.KEY_VOICE_ENABLED, false)
                        ? "activada" : "apagada")
                .append(" · responder=")
                .append(prefs.getBoolean(LabsSettings.KEY_VOICE_RESPOND, false)).append('\n');
        out.append("Activación: ").append(activationDiagnostic(
                LabsSettings.activation(prefs))).append('\n');
        out.append("Funciones de voz: canales=").append(onOff(
                        LabsSettings.voiceChannelsEnabled(prefs)))
                .append(", reproducción=").append(onOff(
                        LabsSettings.voiceControlsEnabled(prefs)))
                .append(", consultas=").append(onOff(
                        LabsSettings.voiceGuideEnabled(prefs))).append('\n');
        out.append(VoiceEngine.diagnostics(activity)).append('\n');
        out.append("TTS: ").append(VoiceTts.stateText()).append('\n');
        out.append("Imagen: ").append(ImageQuality.Config.from(activity).signature()).append('\n');
        if (VoiceEngine.lastError() != null && !VoiceEngine.lastError().isEmpty()) {
            out.append("Último error de voz: ").append(VoiceEngine.lastError()).append('\n');
        }
        ClipboardManager clipboard =
                (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("VibeM3U Labs", out.toString()));
            Toast.makeText(activity, R.string.labs_diagnostic_copied, Toast.LENGTH_SHORT).show();
        }
    }

    private static String activationDiagnostic(int activation) {
        if (activation == LabsSettings.ACTIVATION_VOICE_BUTTON) return "botón de voz";
        if (activation == LabsSettings.ACTIVATION_PLAY_PAUSE) return "mantén Play/Pausa";
        return "en pantalla";
    }

    private static String onOff(boolean enabled) {
        return enabled ? "encendida" : "apagada";
    }

    private void confirmReset() {
        confirm(R.string.labs_reset_confirm_title, R.string.labs_reset_confirm_message,
                R.string.labs_reset_title, () -> {
                    LabsSettings.reset(prefs);
                    probingTts = false;
                    VoiceTts.close();
                    VoiceEngine.releaseIfIdleAsync();
                    activity.refreshImageQuality();
                    refresh();
                    Toast.makeText(activity, R.string.labs_reset_done, Toast.LENGTH_SHORT).show();
                });
    }

    private void confirmLock() {
        confirm(R.string.labs_lock_confirm_title, R.string.labs_lock_confirm_message,
                R.string.labs_lock_title, () -> {
                    LabsAccess.lock();
                    probingTts = false;
                    VoiceTts.releaseEngine();
                    VoiceEngine.releaseIfIdleAsync();
                    refresh();
                    View first = firstFocus();
                    if (first != null) first.requestFocus();
                });
    }

    private void confirm(int title, int message, int primaryLabel, Runnable action) {
        Dialog dialog = SceneDialog.create(activity, R.layout.dialog_scene);
        ((TextView) dialog.findViewById(R.id.scene_kicker)).setText(R.string.labs_pin_kicker);
        ((TextView) dialog.findViewById(R.id.scene_title)).setText(title);
        ((TextView) dialog.findViewById(R.id.scene_message)).setText(message);
        Button primary = dialog.findViewById(R.id.scene_primary);
        Button secondary = dialog.findViewById(R.id.scene_secondary);
        primary.setText(primaryLabel);
        secondary.setText(R.string.cancel);
        primary.setOnClickListener(view -> {
            dialog.dismiss();
            action.run();
        });
        secondary.setOnClickListener(view -> dialog.dismiss());
        dialog.setOnShowListener(ignored -> secondary.requestFocus());
        dialog.show();
        SceneDialog.hideSystemBars(dialog);
    }
}
