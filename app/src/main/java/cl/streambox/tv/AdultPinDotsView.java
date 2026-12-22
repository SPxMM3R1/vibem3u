package cl.streambox.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.AttributeSet;
import android.view.View;

/**
 * Puntos de la clave de adultos (mockup 24): círculos blancos de 7,5 dp de diámetro, con
 * centros cada 17 dp desde el borde izquierdo. Se dibujan, no son el carácter «•».
 */
public final class AdultPinDotsView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int count;

    public AdultPinDotsView(Context context) {
        this(context, null);
    }

    public AdultPinDotsView(Context context, AttributeSet attrs) {
        super(context, attrs);
        paint.setColor(Color.WHITE);
        setWillNotDraw(false);
    }

    void setCount(int count) {
        if (this.count == count) return;
        this.count = count;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float density = getResources().getDisplayMetrics().density;
        float radius = 3.75f * density;
        float step = 17f * density;
        float centerY = getHeight() / 2f;
        for (int index = 0; index < count; index++) {
            canvas.drawCircle(radius + index * step, centerY, radius, paint);
        }
    }
}
