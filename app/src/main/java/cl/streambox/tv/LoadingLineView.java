package cl.streambox.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.View;

/**
 * Línea fina de carga (0.7.07): una pista blanca al 16 % con un tramo cian que recorre el ancho
 * de izquierda a derecha. Solo se redibuja mientras está visible; sin onda ni pista gruesa.
 */
public final class LoadingLineView extends View {
    private static final long CYCLE_MS = 1300L;
    private static final int TRACK_COLOR = 0x29FFFFFF;
    private static final int SEGMENT_COLOR = 0xFF00B8D9;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    public LoadingLineView(Context context) {
        this(context, null);
    }

    public LoadingLineView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) return;
        float radius = height / 2f;
        paint.setColor(TRACK_COLOR);
        canvas.drawRoundRect(0f, 0f, width, height, radius, radius, paint);
        float segment = width * 0.35f;
        float phase = (SystemClock.uptimeMillis() % CYCLE_MS) / (float) CYCLE_MS;
        float left = -segment + phase * (width + segment);
        canvas.save();
        canvas.clipRect(0f, 0f, width, height);
        paint.setColor(SEGMENT_COLOR);
        canvas.drawRoundRect(left, 0f, left + segment, height, radius, radius, paint);
        canvas.restore();
        if (isShown()) postInvalidateOnAnimation();
    }
}
