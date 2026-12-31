package cl.streambox.tv;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.OptIn;
import androidx.media3.common.Effect;
import androidx.media3.common.util.UnstableApi;

import java.util.ArrayList;
import java.util.List;

/**
 * Modo experimental de imagen SDR: escala (FSR), detalle (CAS), luz y deband.
 * Todo apagado por defecto. El modo y sus niveles viven en preferencias separadas
 * y se leen al crear el reproductor.
 */
@OptIn(markerClass = UnstableApi.class)
final class ImageQuality {
    static final String KEY_ENABLED = "image_quality_enabled";
    static final String KEY_SCALE = "image_quality_scale";
    static final String KEY_DETAIL = "image_quality_detail";
    static final String KEY_LIGHT = "image_quality_light";
    static final String KEY_DEBAND = "image_quality_deband";

    static final int SCALE_NORMAL = 0;
    static final int SCALE_FSR = 1;
    static final int DETAIL_OFF = 0;
    static final int DETAIL_SOFT = 1;
    static final int DETAIL_NORMAL = 2;
    static final int DETAIL_STRONG = 3;
    static final int LIGHT_OFF = 0;
    static final int LIGHT_SOFT = 1;
    static final int LIGHT_NIGHT = 2;
    static final int DEBAND_OFF = 0;
    static final int DEBAND_AUTO = 1;
    static final int DEBAND_STRONG = 2;
    static final int MAX_HEIGHT = 1080;
    static final int MAX_WIDTH = 1920;

    private ImageQuality() {
    }

    static final class Config {
        final boolean enabled;
        final int scale;
        final int detail;
        final int light;
        final int deband;

        Config(boolean enabled, int scale, int detail, int light, int deband) {
            this.enabled = enabled;
            this.scale = clamp(scale, SCALE_NORMAL, SCALE_FSR);
            this.detail = clamp(detail, DETAIL_OFF, DETAIL_STRONG);
            this.light = clamp(light, LIGHT_OFF, LIGHT_NIGHT);
            this.deband = clamp(deband, DEBAND_OFF, DEBAND_STRONG);
        }

        static Config defaults() {
            return new Config(false, SCALE_NORMAL, DETAIL_OFF, LIGHT_OFF, DEBAND_OFF);
        }

        static Config from(Context context) {
            SharedPreferences prefs = context.getSharedPreferences(
                    SettingsActivity.PREFS, Context.MODE_PRIVATE);
            return new Config(
                    prefs.getBoolean(KEY_ENABLED, false),
                    prefs.getInt(KEY_SCALE, SCALE_NORMAL),
                    prefs.getInt(KEY_DETAIL, DETAIL_OFF),
                    prefs.getInt(KEY_LIGHT, LIGHT_OFF),
                    prefs.getInt(KEY_DEBAND, DEBAND_OFF));
        }

        boolean hasEffects() {
            return enabled && (scale != SCALE_NORMAL || detail != DETAIL_OFF
                    || light != LIGHT_OFF || deband != DEBAND_OFF);
        }

        String signature() {
            return enabled + ":" + scale + ":" + detail + ":" + light + ":" + deband;
        }

        List<Effect> buildEffects() {
            return buildEffects(true);
        }

        /** Sin FSR cuando la fuente ya llega a 1080p (no hay nada que ampliar). */
        List<Effect> buildEffects(boolean allowFsr) {
            List<Effect> effects = new ArrayList<>();
            if (!enabled) return effects;
            if (deband != DEBAND_OFF) {
                effects.add(new ImageDebandEffect(deband));
            }
            if (scale == SCALE_FSR && allowFsr) {
                ImageFsrShared shared = new ImageFsrShared();
                effects.add(new ImageFsrEasuEffect(shared));
                effects.add(new ImageFsrRcasEffect(shared));
            }
            if (detail != DETAIL_OFF) {
                effects.add(new ImageCasEffect(detail));
            }
            if (light != LIGHT_OFF) {
                effects.add(new ImageLightEffect(light));
            }
            return effects;
        }
    }

    /** Tamano de salida de FSR: hasta 1080p, conservando la proporcion y sin ampliar de mas. */
    static int[] targetSize(int inputWidth, int inputHeight) {
        if (inputWidth <= 0 || inputHeight <= 0) {
            return new int[]{inputWidth, inputHeight};
        }
        float scale = Math.min(MAX_HEIGHT / (float) inputHeight,
                MAX_WIDTH / (float) inputWidth);
        if (scale <= 1.001f) {
            return new int[]{inputWidth, inputHeight};
        }
        int width = Math.min(MAX_WIDTH,
                Math.max(2, Math.round(inputWidth * scale / 2f) * 2));
        int height = Math.min(MAX_HEIGHT,
                Math.max(2, Math.round(inputHeight * scale / 2f) * 2));
        return new int[]{width, height};
    }

    static boolean fsrUpscales(int inputWidth, int inputHeight) {
        int[] target = targetSize(inputWidth, inputHeight);
        return target[0] > inputWidth && target[1] > inputHeight;
    }

    static float casSharpening(int level) {
        if (level == DETAIL_STRONG) return 1.0f;
        if (level == DETAIL_NORMAL) return 0.72f;
        return 0.45f;
    }

    static float debandThreshold(int level) {
        return level == DEBAND_STRONG ? 0.05f : 0.03f;
    }

    static float debandStrength(int level) {
        return level == DEBAND_STRONG ? 0.85f : 0.65f;
    }

    static int debandRadius(int level) {
        return level == DEBAND_STRONG ? 2 : 1;
    }

    private static int clamp(int value, int minimum, int maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }
}
