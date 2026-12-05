package cl.streambox.tv;

import android.graphics.Bitmap;

/**
 * Achica logos en la CPU con filtro de caja y cobertura fraccional. Android 12 dibuja los
 * bitmaps con bilineal simple y sin mipmaps, así que el logo debe llegar a la pantalla ya
 * reducido al tamaño exacto y dibujarse 1:1.
 */
final class LogoScaler {
    private LogoScaler() {}

    /**
     * Reduce {@code argb} de {@code srcW}×{@code srcH} a {@code dstW}×{@code dstH} con filtro
     * de caja. Cada píxel de destino promedia el rectángulo fuente que cubre, pesando la
     * fracción de cada píxel de borde. Promedia en alfa premultiplicado y devuelve ARGB no
     * premultiplicado; con alfa 0 el píxel queda 0.
     */
    static int[] areaDownscale(int[] argb, int srcW, int srcH, int dstW, int dstH) {
        if (argb == null || srcW <= 0 || srcH <= 0 || dstW <= 0 || dstH <= 0
                || argb.length < srcW * srcH) {
            return new int[Math.max(0, dstW) * Math.max(0, dstH)];
        }
        if (srcW == dstW && srcH == dstH) return argb.clone();

        int[] output = new int[dstW * dstH];
        for (int dy = 0; dy < dstH; dy++) {
            double y0 = (double) dy * srcH / dstH;
            double y1 = (double) (dy + 1) * srcH / dstH;
            int syStart = Math.max(0, (int) Math.floor(y0));
            int syEnd = Math.min(srcH, (int) Math.ceil(y1));
            for (int dx = 0; dx < dstW; dx++) {
                double x0 = (double) dx * srcW / dstW;
                double x1 = (double) (dx + 1) * srcW / dstW;
                int sxStart = Math.max(0, (int) Math.floor(x0));
                int sxEnd = Math.min(srcW, (int) Math.ceil(x1));

                double sumAlpha = 0;
                double sumRed = 0;
                double sumGreen = 0;
                double sumBlue = 0;
                double sumWeight = 0;
                for (int sy = syStart; sy < syEnd; sy++) {
                    double overlapY = Math.min(y1, sy + 1.0) - Math.max(y0, sy);
                    if (overlapY <= 0) continue;
                    int row = sy * srcW;
                    for (int sx = sxStart; sx < sxEnd; sx++) {
                        double overlapX = Math.min(x1, sx + 1.0) - Math.max(x0, sx);
                        if (overlapX <= 0) continue;
                        double weight = overlapX * overlapY;
                        int pixel = argb[row + sx];
                        int alpha = (pixel >>> 24) & 0xFF;
                        double premultiplied = alpha / 255.0;
                        sumAlpha += alpha * weight;
                        sumRed += (((pixel >>> 16) & 0xFF) * premultiplied) * weight;
                        sumGreen += (((pixel >>> 8) & 0xFF) * premultiplied) * weight;
                        sumBlue += ((pixel & 0xFF) * premultiplied) * weight;
                        sumWeight += weight;
                    }
                }

                if (sumWeight <= 0) continue;
                double alpha = sumAlpha / sumWeight;
                if (alpha <= 0) {
                    output[dy * dstW + dx] = 0;
                    continue;
                }
                int outAlpha = clamp((int) Math.round(alpha));
                if (outAlpha == 0) {
                    output[dy * dstW + dx] = 0;
                    continue;
                }
                int red = clamp((int) Math.round((sumRed / sumWeight) * 255.0 / alpha));
                int green = clamp((int) Math.round((sumGreen / sumWeight) * 255.0 / alpha));
                int blue = clamp((int) Math.round((sumBlue / sumWeight) * 255.0 / alpha));
                output[dy * dstW + dx] = (outAlpha << 24) | (red << 16) | (green << 8) | blue;
            }
        }
        return output;
    }

    /**
     * Lleva {@code src} a {@code w}×{@code h}. Si agranda usa el escalado con filtro de Android;
     * si achica, {@link #areaDownscale}. El resultado nunca lleva mipmaps.
     */
    static Bitmap toSize(Bitmap src, int w, int h) {
        if (src == null || src.isRecycled() || w <= 0 || h <= 0) return src;
        if (src.getWidth() == w && src.getHeight() == h) {
            src.setHasMipMap(false);
            return src;
        }
        Bitmap result;
        if (w >= src.getWidth() && h >= src.getHeight()) {
            result = Bitmap.createScaledBitmap(src, w, h, true);
        } else {
            int srcW = src.getWidth();
            int srcH = src.getHeight();
            int[] pixels = new int[srcW * srcH];
            src.getPixels(pixels, 0, srcW, 0, 0, srcW, srcH);
            int[] scaled = areaDownscale(pixels, srcW, srcH, w, h);
            result = Bitmap.createBitmap(scaled, w, h, Bitmap.Config.ARGB_8888);
        }
        if (result != null) result.setHasMipMap(false);
        return result;
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(255, value));
    }
}
