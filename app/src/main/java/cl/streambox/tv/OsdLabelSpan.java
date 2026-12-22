package cl.streambox.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.Spannable;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.MetricAffectingSpan;
import android.text.style.ReplacementSpan;

/**
 * Etiqueta del OSD dentro de una línea de texto («QUEDAN 8 MIN», «DESPUÉS · 19:00»): 7,5 sp
 * Medium con interletrado y color propios, sin cambiar el resto de la línea.
 */
final class OsdLabelSpan extends MetricAffectingSpan {
    static final float SIZE_SP = 7.5f;
    /** Aire entre la etiqueta y lo que sigue. */
    static final float GAP_DP = 7f;

    private final android.graphics.Typeface typeface;
    private final float sizePx;
    private final float tracking;
    private final int color;

    private OsdLabelSpan(Context context, float sizePx, float tracking, int color) {
        this.typeface = AppFonts.medium(context);
        this.sizePx = sizePx;
        this.tracking = tracking;
        this.color = color;
    }

    /** Aplica la etiqueta a {@code [0, end)}; el carácter {@code end} pasa a ser el aire. */
    static void apply(Context context, Spannable text, int end, float tracking, int color) {
        apply(context, text, end, tracking, color, GAP_DP);
    }

    /** Como {@link #apply(Context, Spannable, int, float, int)} con otro aire tras la etiqueta. */
    static void apply(Context context, Spannable text, int end, float tracking, int color,
                      float gapDp) {
        float sizePx = SIZE_SP * context.getResources().getDisplayMetrics().scaledDensity;
        float gapPx = gapDp * context.getResources().getDisplayMetrics().density;
        text.setSpan(new OsdLabelSpan(context, sizePx, tracking, color), 0, end,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        // La última letra ya deja su interletrado.
        text.setSpan(new Gap(Math.round(gapPx - tracking * sizePx)), end, end + 1,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    @Override
    public void updateMeasureState(TextPaint paint) {
        paint.setTypeface(typeface);
        paint.setTextSize(sizePx);
        paint.setLetterSpacing(tracking);
    }

    @Override
    public void updateDrawState(TextPaint paint) {
        updateMeasureState(paint);
        paint.setColor(color);
    }

    private static final class Gap extends ReplacementSpan {
        private final int widthPx;

        Gap(int widthPx) {
            this.widthPx = Math.max(0, widthPx);
        }

        @Override
        public int getSize(Paint paint, CharSequence text, int start, int end,
                           Paint.FontMetricsInt metrics) {
            return widthPx;
        }

        @Override
        public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top,
                         int y, int bottom, Paint paint) {
        }
    }
}
