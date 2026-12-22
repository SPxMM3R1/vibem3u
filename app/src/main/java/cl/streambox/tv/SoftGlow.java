package cl.streambox.tv;

import android.graphics.Bitmap;

/**
 * Resplandor de lo encendido en el control: el {@code GaussianBlur} de Pillow que usa el mockup
 * (tres pasadas de caja), sobre los colores sin premultiplicar. Solo trabaja en el recuadro que
 * tiene algo dibujado.
 */
final class SoftGlow {
    private static final int PASSES = 3;

    private SoftGlow() {}

    static Bitmap of(Bitmap source, float deviation) {
        int width = source.getWidth();
        int height = source.getHeight();
        Bitmap glow = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        int[] pixels = new int[width * height];
        source.getPixels(pixels, 0, width, 0, 0, width, height);
        int left = width;
        int top = height;
        int right = -1;
        int bottom = -1;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (pixels[y * width + x] >>> 24 == 0) continue;
                left = Math.min(left, x);
                right = Math.max(right, x);
                top = Math.min(top, y);
                bottom = y;
            }
        }
        if (right < 0) return glow;
        float radius = boxRadius(deviation);
        int reach = PASSES * ((int) radius + 1);
        left = Math.max(0, left - reach);
        top = Math.max(0, top - reach);
        right = Math.min(width - 1, right + reach);
        bottom = Math.min(height - 1, bottom + reach);
        int areaWidth = right - left + 1;
        int areaHeight = bottom - top + 1;
        int[] result = new int[areaWidth * areaHeight];
        float[] channel = new float[areaWidth * areaHeight];
        float[] line = new float[Math.max(areaWidth, areaHeight)];
        for (int shift = 0; shift <= 24; shift += 8) {
            for (int y = 0; y < areaHeight; y++) {
                for (int x = 0; x < areaWidth; x++) {
                    channel[y * areaWidth + x] =
                            pixels[(top + y) * width + left + x] >>> shift & 0xFF;
                }
            }
            for (int pass = 0; pass < PASSES; pass++) {
                for (int y = 0; y < areaHeight; y++) {
                    boxBlur(channel, y * areaWidth, 1, areaWidth, radius, line);
                }
                for (int x = 0; x < areaWidth; x++) {
                    boxBlur(channel, x, areaWidth, areaHeight, radius, line);
                }
            }
            for (int index = 0; index < result.length; index++) {
                result[index] |= Math.min(255, Math.round(channel[index])) << shift;
            }
        }
        glow.setPixels(result, 0, areaWidth, left, top, areaWidth, areaHeight);
        return glow;
    }

    /** Radio de caja, con decimales, que en tres pasadas equivale a la desviación pedida. */
    static float boxRadius(float deviation) {
        float variance = deviation * deviation / PASSES;
        int whole = (int) Math.floor((Math.sqrt(12d * variance + 1d) - 1d) / 2d);
        float rest = (2 * whole + 1) * (whole * (whole + 1) - 3f * variance)
                / (6f * (variance - (whole + 1) * (whole + 1)));
        return whole + rest;
    }

    /** Media móvil de una fila o columna; los extremos fraccionarios del radio pesan su parte. */
    static void boxBlur(float[] values, int offset, int step, int count, float radius,
                        float[] line) {
        int whole = (int) radius;
        float edge = radius - whole;
        float weight = 1f / (2f * radius + 1f);
        for (int index = 0; index < count; index++) line[index] = values[offset + index * step];
        float sum = 0f;
        for (int index = 0; index <= Math.min(whole, count - 1); index++) sum += line[index];
        for (int index = 0; index < count; index++) {
            int before = index - whole - 1;
            int after = index + whole + 1;
            float sides = (before >= 0 ? line[before] : 0f) + (after < count ? line[after] : 0f);
            values[offset + index * step] = Math.max(0f, (sum + edge * sides) * weight);
            if (after < count) sum += line[after];
            if (index - whole >= 0) sum -= line[index - whole];
        }
    }
}
