package cl.streambox.tv;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * Sombra ovalada del rediseño: una sola mancha suave {@code #020509} tras un texto que va sobre
 * el video, sin borde visible. Cada layout da su geometría (ver {@code attrs.xml}), que sale de
 * los scripts de {@code docs/diseno/rediseno-24/codigo} (1 px = 0,5 dp).
 */
public final class OvalShadeView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final RectF bounds = new RectF();

    public OvalShadeView(Context context) { this(context, null); }

    public OvalShadeView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
        // El desenfoque de máscara exige capa de software; es un dibujo quieto tras el texto.
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        TypedArray values = context.obtainStyledAttributes(attrs, R.styleable.OvalShadeView);
        float centerX = values.getDimension(R.styleable.OvalShadeView_shadeCenterX, 0f);
        float centerY = values.getDimension(R.styleable.OvalShadeView_shadeCenterY, 0f);
        float radiusX = values.getDimension(R.styleable.OvalShadeView_shadeRadiusX, 0f);
        float radiusY = values.getDimension(R.styleable.OvalShadeView_shadeRadiusY, 0f);
        float blur = values.getDimension(R.styleable.OvalShadeView_shadeBlur, 0f);
        paint.setColor(values.getColor(R.styleable.OvalShadeView_shadeColor, 0xFF020509));
        values.recycle();
        bounds.set(centerX - radiusX, centerY - radiusY, centerX + radiusX, centerY + radiusY);
        // Skia pide el radio, que es (desviación − 0,5) / 0,57735.
        if (blur > 0.5f) {
            paint.setMaskFilter(new BlurMaskFilter((blur - 0.5f) / 0.57735f,
                    BlurMaskFilter.Blur.NORMAL));
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawOval(bounds, paint);
    }
}
