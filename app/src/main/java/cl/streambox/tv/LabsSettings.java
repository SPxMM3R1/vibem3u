package cl.streambox.tv;

import android.content.SharedPreferences;

import cl.streambox.tv.voice.VoiceIntent;

/**
 * Preferencias del módulo Labs. Todas viven en el mismo archivo de Opciones y se borran con
 * «Restablecer Labs»; las preferencias normales de la app no se tocan.
 */
final class LabsSettings {
    static final String KEY_VOICE_ENABLED = "labs_voice_enabled";
    static final String KEY_VOICE_RESPOND = "labs_voice_respond";
    /**
     * Familias de funciones de voz que se pueden apagar por separado. Por omisión están
     * encendidas: el maestro «Búsqueda y comandos por voz» decide si la voz entera está activa.
     */
    static final String KEY_VOICE_CHANNELS = "labs_voice_channels";
    static final String KEY_VOICE_CONTROLS = "labs_voice_controls";
    static final String KEY_VOICE_GUIDE = "labs_voice_guide";
    /** 0 = en pantalla (Labs › Probar búsqueda); 1 = botón de voz; 2 = mantener Play/Pausa. */
    static final String KEY_ACTIVATION = "labs_voice_activation";
    static final int ACTIVATION_ON_SCREEN = 0;
    static final int ACTIVATION_VOICE_BUTTON = 1;
    static final int ACTIVATION_PLAY_PAUSE = 2;

    /** Familias de comandos que se encienden y apagan juntas en «Funciones de voz». */
    enum VoiceFamily {
        CHANNELS,
        CONTROLS,
        GUIDE
    }

    private LabsSettings() {
    }

    static boolean voiceEnabled(SharedPreferences prefs) {
        return prefs.getBoolean(KEY_VOICE_ENABLED, false);
    }

    static boolean respondEnabled(SharedPreferences prefs) {
        return prefs.getBoolean(KEY_VOICE_RESPOND, false);
    }

    /** Canales y zapeo: encendida salvo que el usuario la apague. */
    static boolean voiceChannelsEnabled(SharedPreferences prefs) {
        return prefs.getBoolean(KEY_VOICE_CHANNELS, true);
    }

    /** Controles de reproducción y Guía: encendida salvo que el usuario la apague. */
    static boolean voiceControlsEnabled(SharedPreferences prefs) {
        return prefs.getBoolean(KEY_VOICE_CONTROLS, true);
    }

    /** Consultas de la guía (EPG): encendida salvo que el usuario la apague. */
    static boolean voiceGuideEnabled(SharedPreferences prefs) {
        return prefs.getBoolean(KEY_VOICE_GUIDE, true);
    }

    static int activation(SharedPreferences prefs) {
        return normalizeActivation(prefs.getInt(KEY_ACTIVATION, ACTIVATION_ON_SCREEN));
    }

    /** Una opción desconocida vuelve a «En pantalla», la de fábrica. */
    static int normalizeActivation(int value) {
        if (value == ACTIVATION_VOICE_BUTTON || value == ACTIVATION_PLAY_PAUSE) return value;
        return ACTIVATION_ON_SCREEN;
    }

    /**
     * Familia a la que pertenece una acción. {@link VoiceIntent.Action#UNKNOWN} no tiene
     * familia y devuelve {@code null}: su aviso («No entendí ese pedido») no es una función
     * que se pueda apagar.
     */
    static VoiceFamily voiceFamilyOf(VoiceIntent.Action action) {
        if (action == null) return null;
        switch (action) {
            case ZAP_CHANNEL:
            case CHANNEL_NEXT:
            case CHANNEL_PREVIOUS:
            case FILTER_CATEGORY:
            case FILTER_ALL:
                return VoiceFamily.CHANNELS;
            case VOLUME_UP:
            case VOLUME_DOWN:
            case VOLUME_MUTE:
            case GUIDE_OPEN:
            case GUIDE_CLOSE:
            case SUBTITLES_ON:
            case SUBTITLES_OFF:
            case SETTINGS_OPEN:
            case SOURCES_OPEN:
                return VoiceFamily.CONTROLS;
            case EPG_GENRE:
            case EPG_CHANNEL:
            case EPG_NOW:
                return VoiceFamily.GUIDE;
            case UNKNOWN:
            default:
                return null;
        }
    }

    /**
     * ¿La familia de la acción está encendida? Sin familia (UNKNOWN) siempre se deja pasar
     * para que el panel muestre su propio aviso.
     */
    static boolean voiceFamilyEnabled(boolean channels, boolean controls, boolean guide,
                                      VoiceIntent.Action action) {
        VoiceFamily family = voiceFamilyOf(action);
        if (family == null) return true;
        switch (family) {
            case CHANNELS:
                return channels;
            case CONTROLS:
                return controls;
            case GUIDE:
                return guide;
            default:
                return true;
        }
    }

    /** Comprueba maestro y familia con las preferencias guardadas. */
    static boolean voiceFunctionEnabled(SharedPreferences prefs, VoiceIntent.Action action) {
        return voiceEnabled(prefs) && voiceFamilyEnabled(voiceChannelsEnabled(prefs),
                voiceControlsEnabled(prefs), voiceGuideEnabled(prefs), action);
    }

    /** Deja Labs como recién instalado, sin tocar listas, canales ni preferencias normales. */
    static void reset(SharedPreferences prefs) {
        prefs.edit()
                .remove(KEY_VOICE_ENABLED)
                .remove(KEY_VOICE_RESPOND)
                .remove(KEY_VOICE_CHANNELS)
                .remove(KEY_VOICE_CONTROLS)
                .remove(KEY_VOICE_GUIDE)
                .remove(KEY_ACTIVATION)
                .remove(ImageQuality.KEY_ENABLED)
                .remove(ImageQuality.KEY_SCALE)
                .remove(ImageQuality.KEY_DETAIL)
                .remove(ImageQuality.KEY_LIGHT)
                .remove(ImageQuality.KEY_DEBAND)
                .apply();
    }
}
