package cl.streambox.tv;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ReplacementSpan;

/**
 * Código de vinculación del rediseño: cada carácter ocupa su ancho real más una separación fija,
 * sin aire antes del primero ni después del último. El interletrado de Android reparte la mitad
 * a cada lado y correría el inicio.
 */
final class SpacedCodeSpan extends ReplacementSpan {
    private final float gapPx;

    private SpacedCodeSpan(float gapPx) {
        this.gapPx = gapPx;
    }

    static CharSequence of(String code, float gapPx) {
        if (code == null || code.isEmpty()) return "";
        SpannableString text = new SpannableString(code);
        text.setSpan(new SpacedCodeSpan(gapPx), 0, code.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return text;
    }

    @Override
    public int getSize(Paint paint, CharSequence text, int start, int end,
                       Paint.FontMetricsInt metrics) {
        if (metrics != null) paint.getFontMetricsInt(metrics);
        float width = -gapPx;
        for (int index = start; index < end; index++) width += advance(paint, text, index) + gapPx;
        return (int) Math.ceil(width);
    }

    @Override
    public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top,
                     int y, int bottom, Paint paint) {
        for (int index = start; index < end; index++) {
            canvas.drawText(text, index, index + 1, x, y, paint);
            x += advance(paint, text, index) + gapPx;
        }
    }

    private static float advance(Paint paint, CharSequence text, int index) {
        return paint.getRunAdvance(text, index, index + 1, index, index + 1, false, index + 1);
    }
}
