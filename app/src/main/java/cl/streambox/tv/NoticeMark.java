package cl.streambox.tv;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.drawable.Drawable;

/**
 * Marca del aviso (dentro y fuera de la Guía, y el relojito del recordatorio), en una
 * caja de 9 dp: relojito blanco (alfa 235) de 4,5 dp de radio y trazo de 1 dp —agujas
 * a las 12 y a las 3-4— o punto de 2,5 dp de radio centrado en la misma caja. La
 * TextView centra el dibujo sobre la línea, así el centro queda ~3,9 dp sobre la
 * línea base.
 */
final class NoticeMark extends Drawable {
    private final int sizePx;
    private final boolean clock;
    private final int dotColor;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int alpha = 255;
    private android.graphics.ColorFilter colorFilter;

    NoticeMark(int sizePx, boolean clock, int dotColor) {
        this.sizePx = sizePx;
        this.clock = clock;
        this.dotColor = dotColor;
    }

    @Override
    public void draw(Canvas canvas) {
        android.graphics.Rect bounds = getBounds();
        float cx = bounds.centerX();
        float cy = bounds.centerY();
        float radius = bounds.width() / 2f;
        paint.reset();
        paint.setAntiAlias(true);
        paint.setAlpha(alpha);
        paint.setColorFilter(colorFilter);
        if (clock) {
            // Trazo de 1 dp: la caja mide 9 dp.
            float stroke = bounds.width() / 9f;
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(stroke);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setColor(0xEBFFFFFF);
            canvas.drawCircle(cx, cy, radius - stroke / 2f, paint);
            canvas.drawLine(cx, cy, cx, cy - radius * 0.55f, paint);
            canvas.drawLine(cx, cy, cx + radius * 0.45f, cy + radius * 0.15f, paint);
        } else {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(dotColor);
            canvas.drawCircle(cx, cy, bounds.width() * (2.5f / 9f), paint);
        }
    }

    @Override
    public int getIntrinsicWidth() {
        return sizePx;
    }

    @Override
    public int getIntrinsicHeight() {
        return sizePx;
    }

    @Override
    public void setAlpha(int alpha) {
        this.alpha = alpha;
    }

    @Override
    public void setColorFilter(android.graphics.ColorFilter colorFilter) {
        this.colorFilter = colorFilter;
    }

    @Override
    public int getOpacity() {
        return android.graphics.PixelFormat.TRANSLUCENT;
    }
}
