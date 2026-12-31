package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;

import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

import cl.streambox.tv.voice.VoiceIntent;

public final class LabsSettingsTest {
    @Test
    public void activationHasThreeOptionsAndFallsBackToOnScreen() {
        assertEquals(0, LabsSettings.ACTIVATION_ON_SCREEN);
        assertEquals(1, LabsSettings.ACTIVATION_VOICE_BUTTON);
        assertEquals(2, LabsSettings.ACTIVATION_PLAY_PAUSE);
        assertNotEquals(LabsSettings.ACTIVATION_ON_SCREEN, LabsSettings.ACTIVATION_VOICE_BUTTON);
        assertNotEquals(LabsSettings.ACTIVATION_VOICE_BUTTON, LabsSettings.ACTIVATION_PLAY_PAUSE);
        assertNotEquals(LabsSettings.ACTIVATION_ON_SCREEN, LabsSettings.ACTIVATION_PLAY_PAUSE);

        assertEquals(LabsSettings.ACTIVATION_ON_SCREEN,
                LabsSettings.normalizeActivation(LabsSettings.ACTIVATION_ON_SCREEN));
        assertEquals(LabsSettings.ACTIVATION_VOICE_BUTTON,
                LabsSettings.normalizeActivation(LabsSettings.ACTIVATION_VOICE_BUTTON));
        assertEquals(LabsSettings.ACTIVATION_PLAY_PAUSE,
                LabsSettings.normalizeActivation(LabsSettings.ACTIVATION_PLAY_PAUSE));
        assertEquals(LabsSettings.ACTIVATION_ON_SCREEN, LabsSettings.normalizeActivation(-1));
        assertEquals(LabsSettings.ACTIVATION_ON_SCREEN, LabsSettings.normalizeActivation(3));
        assertEquals(LabsSettings.ACTIVATION_ON_SCREEN, LabsSettings.normalizeActivation(99));
    }

    @Test
    public void everyActionBelongsToOneFamilyAndUnknownHasNone() {
        int channels = 0;
        int controls = 0;
        int guide = 0;
        int none = 0;
        for (VoiceIntent.Action action : VoiceIntent.Action.values()) {
            LabsSettings.VoiceFamily family = LabsSettings.voiceFamilyOf(action);
            if (family == null) {
                assertEquals(VoiceIntent.Action.UNKNOWN, action);
                none++;
            } else if (family == LabsSettings.VoiceFamily.CHANNELS) {
                channels++;
            } else if (family == LabsSettings.VoiceFamily.CONTROLS) {
                controls++;
            } else if (family == LabsSettings.VoiceFamily.GUIDE) {
                guide++;
            }
        }
        assertEquals(5, channels);
        assertEquals(9, controls);
        assertEquals(3, guide);
        assertEquals(1, none);
        assertNull(LabsSettings.voiceFamilyOf(null));
        assertNull(LabsSettings.voiceFamilyOf(VoiceIntent.Action.UNKNOWN));
    }

    @Test
    public void channelZappingActionsAreTheChannelsFamily() {
        assertFamily(LabsSettings.VoiceFamily.CHANNELS,
                VoiceIntent.Action.ZAP_CHANNEL,
                VoiceIntent.Action.CHANNEL_NEXT,
                VoiceIntent.Action.CHANNEL_PREVIOUS,
                VoiceIntent.Action.FILTER_CATEGORY,
                VoiceIntent.Action.FILTER_ALL);
    }

    @Test
    public void playbackAndGuideControlsAreTheirOwnFamily() {
        assertFamily(LabsSettings.VoiceFamily.CONTROLS,
                VoiceIntent.Action.VOLUME_UP,
                VoiceIntent.Action.VOLUME_DOWN,
                VoiceIntent.Action.VOLUME_MUTE,
                VoiceIntent.Action.GUIDE_OPEN,
                VoiceIntent.Action.GUIDE_CLOSE,
                VoiceIntent.Action.SUBTITLES_ON,
                VoiceIntent.Action.SUBTITLES_OFF,
                VoiceIntent.Action.SETTINGS_OPEN,
                VoiceIntent.Action.SOURCES_OPEN);
    }

    @Test
    public void epgQueriesAreTheGuideFamily() {
        assertFamily(LabsSettings.VoiceFamily.GUIDE,
                VoiceIntent.Action.EPG_GENRE,
                VoiceIntent.Action.EPG_CHANNEL,
                VoiceIntent.Action.EPG_NOW);
    }

    @Test
    public void switchingOffOneFamilyOnlyBlocksItsOwnActions() {
        for (VoiceIntent.Action action : VoiceIntent.Action.values()) {
            LabsSettings.VoiceFamily family = LabsSettings.voiceFamilyOf(action);
            if (family == null) continue;
            boolean channels = family != LabsSettings.VoiceFamily.CHANNELS;
            boolean controls = family != LabsSettings.VoiceFamily.CONTROLS;
            boolean guide = family != LabsSettings.VoiceFamily.GUIDE;
            assertFalse(action + " sigue permitida con su familia apagada",
                    LabsSettings.voiceFamilyEnabled(channels, controls, guide, action));
            assertTrue(action + " se bloqueó por una familia ajena",
                    LabsSettings.voiceFamilyEnabled(
                            family == LabsSettings.VoiceFamily.CHANNELS,
                            family == LabsSettings.VoiceFamily.CONTROLS,
                            family == LabsSettings.VoiceFamily.GUIDE,
                            action));
            assertTrue(action + " no pasa con todas encendidas",
                    LabsSettings.voiceFamilyEnabled(true, true, true, action));
        }
    }

    @Test
    public void unknownIsNeverReportedAsDisabledFunction() {
        assertTrue(LabsSettings.voiceFamilyEnabled(false, false, false,
                VoiceIntent.Action.UNKNOWN));
        assertTrue(LabsSettings.voiceFamilyEnabled(true, true, true,
                VoiceIntent.Action.UNKNOWN));
    }

    @Test
    public void familiesStartOnAndCanBeTurnedOffSeparately() {
        SharedPreferences prefs = preferences();
        prefs.edit().putBoolean(LabsSettings.KEY_VOICE_ENABLED, true).apply();

        assertTrue(LabsSettings.voiceChannelsEnabled(prefs));
        assertTrue(LabsSettings.voiceControlsEnabled(prefs));
        assertTrue(LabsSettings.voiceGuideEnabled(prefs));
        assertTrue(LabsSettings.voiceFunctionEnabled(prefs, VoiceIntent.Action.ZAP_CHANNEL));
        assertTrue(LabsSettings.voiceFunctionEnabled(prefs, VoiceIntent.Action.VOLUME_UP));
        assertTrue(LabsSettings.voiceFunctionEnabled(prefs, VoiceIntent.Action.EPG_NOW));

        prefs.edit().putBoolean(LabsSettings.KEY_VOICE_CHANNELS, false).apply();
        assertFalse(LabsSettings.voiceFunctionEnabled(prefs, VoiceIntent.Action.ZAP_CHANNEL));
        assertFalse(LabsSettings.voiceFunctionEnabled(prefs, VoiceIntent.Action.FILTER_ALL));
        assertTrue(LabsSettings.voiceFunctionEnabled(prefs, VoiceIntent.Action.VOLUME_UP));
        assertTrue(LabsSettings.voiceFunctionEnabled(prefs, VoiceIntent.Action.EPG_NOW));

        prefs.edit().putBoolean(LabsSettings.KEY_VOICE_CONTROLS, false).apply();
        assertFalse(LabsSettings.voiceFunctionEnabled(prefs, VoiceIntent.Action.GUIDE_OPEN));
        assertTrue(LabsSettings.voiceFunctionEnabled(prefs, VoiceIntent.Action.EPG_NOW));

        prefs.edit().putBoolean(LabsSettings.KEY_VOICE_GUIDE, false).apply();
        assertFalse(LabsSettings.voiceFunctionEnabled(prefs, VoiceIntent.Action.EPG_NOW));
        assertTrue(LabsSettings.voiceFunctionEnabled(prefs, VoiceIntent.Action.UNKNOWN));
    }

    @Test
    public void masterSwitchOffBlocksEveryFunctionEvenWithFamiliesOn() {
        SharedPreferences prefs = preferences();
        for (VoiceIntent.Action action : VoiceIntent.Action.values()) {
            assertFalse(action + " no debería ejecutarse con el maestro apagado",
                    LabsSettings.voiceFunctionEnabled(prefs, action));
        }
        assertFalse(LabsSettings.voiceEnabled(prefs));
    }

    @Test
    public void resetForgetsLabsFamiliesAndActivationButLeavesNormalPreferences() {
        SharedPreferences prefs = preferences();
        prefs.edit()
                .putBoolean(LabsSettings.KEY_VOICE_ENABLED, true)
                .putBoolean(LabsSettings.KEY_VOICE_RESPOND, true)
                .putBoolean(LabsSettings.KEY_VOICE_CHANNELS, false)
                .putBoolean(LabsSettings.KEY_VOICE_CONTROLS, false)
                .putBoolean(LabsSettings.KEY_VOICE_GUIDE, false)
                .putInt(LabsSettings.KEY_ACTIVATION, LabsSettings.ACTIVATION_PLAY_PAUSE)
                .putBoolean(ImageQuality.KEY_ENABLED, true)
                .putInt(ImageQuality.KEY_SCALE, ImageQuality.SCALE_FSR)
                .putInt(ImageQuality.KEY_DETAIL, ImageQuality.DETAIL_STRONG)
                .putInt(ImageQuality.KEY_LIGHT, ImageQuality.LIGHT_NIGHT)
                .putInt(ImageQuality.KEY_DEBAND, ImageQuality.DEBAND_STRONG)
                .putBoolean("normal_pref", true)
                .apply();

        LabsSettings.reset(prefs);

        assertFalse(prefs.getBoolean(LabsSettings.KEY_VOICE_ENABLED, false));
        assertFalse(prefs.getBoolean(LabsSettings.KEY_VOICE_RESPOND, false));
        assertFalse(prefs.contains(LabsSettings.KEY_VOICE_CHANNELS));
        assertFalse(prefs.contains(LabsSettings.KEY_VOICE_CONTROLS));
        assertFalse(prefs.contains(LabsSettings.KEY_VOICE_GUIDE));
        assertFalse(prefs.contains(LabsSettings.KEY_ACTIVATION));
        assertFalse(prefs.contains(ImageQuality.KEY_ENABLED));
        assertFalse(prefs.contains(ImageQuality.KEY_SCALE));
        assertFalse(prefs.contains(ImageQuality.KEY_DETAIL));
        assertFalse(prefs.contains(ImageQuality.KEY_LIGHT));
        assertFalse(prefs.contains(ImageQuality.KEY_DEBAND));
        // Tras restablecer, las familias vuelven a su valor de fábrica (encendidas).
        assertTrue(LabsSettings.voiceChannelsEnabled(prefs));
        assertTrue(LabsSettings.voiceControlsEnabled(prefs));
        assertTrue(LabsSettings.voiceGuideEnabled(prefs));
        assertEquals(LabsSettings.ACTIVATION_ON_SCREEN, LabsSettings.activation(prefs));
        assertTrue(prefs.getBoolean("normal_pref", false));
    }

    private static void assertFamily(LabsSettings.VoiceFamily expected,
                                     VoiceIntent.Action... actions) {
        for (VoiceIntent.Action action : actions) {
            assertEquals(action.name(), expected, LabsSettings.voiceFamilyOf(action));
        }
    }

    /** SharedPreferences en memoria: suficiente para probar defaults, roles y reset en JVM. */
    private static SharedPreferences preferences() {
        Map<String, Object> values = new HashMap<>();
        return (SharedPreferences) Proxy.newProxyInstance(
                SharedPreferences.class.getClassLoader(),
                new Class<?>[]{SharedPreferences.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getBoolean":
                            return values.getOrDefault((String) args[0], (Boolean) args[1]);
                        case "getInt":
                            return values.getOrDefault((String) args[0], (Integer) args[1]);
                        case "contains":
                            return values.containsKey((String) args[0]);
                        case "getAll":
                            return new HashMap<>(values);
                        case "edit":
                            return editor(values);
                        case "toString":
                            return "FakeSharedPreferences" + values;
                        default:
                            return defaultValue(method.getReturnType());
                    }
                });
    }

    private static SharedPreferences.Editor editor(Map<String, Object> values) {
        return (SharedPreferences.Editor) Proxy.newProxyInstance(
                SharedPreferences.Editor.class.getClassLoader(),
                new Class<?>[]{SharedPreferences.Editor.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "putBoolean":
                        case "putInt":
                        case "putLong":
                        case "putFloat":
                        case "putString":
                            values.put((String) args[0], args[1]);
                            return proxy;
                        case "remove":
                            values.remove((String) args[0]);
                            return proxy;
                        case "clear":
                            values.clear();
                            return proxy;
                        case "apply":
                            return null;
                        case "commit":
                            return Boolean.TRUE;
                        default:
                            return defaultValue(method.getReturnType());
                    }
                });
    }

    private static Object defaultValue(Class<?> type) {
        if (type == boolean.class) return false;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        if (type == short.class) return (short) 0;
        if (type == byte.class) return (byte) 0;
        if (type == char.class) return '\0';
        return null;
    }
}
