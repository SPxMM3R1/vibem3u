package cl.streambox.tv;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.text.style.ReplacementSpan;

/**
 * «▲» o «▼» dibujados con las medidas de DejaVu Sans, como en los mockups: la flecha de la
 * fuente del sistema es más chica y va más separada. Cubre la flecha y, si lo hay, el espacio que
 * la sigue, y toma el color del texto.
 */
final class ArrowSpan extends ReplacementSpan {
    /** Medidas en fracción del tamaño de la letra. */
    private static final float ADVANCE = 0.769f;
    private static final float SPACE = 0.318f;
    private static final float LEFT = 0.003f;
    private static final float SIDE = 0.763f;
    private static final float DESCENT = 0.123f;

    private final boolean up;
    private final float sizePx;
    private final Path arrow = new Path();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);

    ArrowSpan(boolean up, float sizePx) {
        this.up = up;
        this.sizePx = sizePx;
    }

    @Override
    public int getSize(Paint paint, CharSequence text, int start, int end,
                       Paint.FontMetricsInt metrics) {
        if (metrics != null) paint.getFontMetricsInt(metrics);
        return Math.round((ADVANCE + (end - start > 1 ? SPACE : 0f)) * sizePx);
    }

    @Override
    public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top,
                     int y, int bottom, Paint paint) {
        float left = x + LEFT * sizePx;
        float right = left + SIDE * sizePx;
        float low = y + DESCENT * sizePx;
        float high = low - SIDE * sizePx;
        arrow.rewind();
        arrow.moveTo(left, up ? low : high);
        arrow.lineTo(right, up ? low : high);
        arrow.lineTo((left + right) / 2f, up ? high : low);
        arrow.close();
        fill.setColor(paint.getColor());
        canvas.drawPath(arrow, fill);
    }
}
