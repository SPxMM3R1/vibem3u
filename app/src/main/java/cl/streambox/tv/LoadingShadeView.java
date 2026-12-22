package cl.streambox.tv;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * Sombra ovalada del aviso «Señal inestable» sobre el video: una sola mancha suave
 * {@code #020509} tras la onda y los textos, sin borde visible. Geometría de la sombra de
 * {@code docs/diseno/rediseno-24/codigo/conectando_24.py} (1920 × 1080, 1 px = 0,5 dp):
 * elipse de 220 × 202 a 740 × 346 dp, alfa 205 y desenfoque de 18 px a un cuarto de escala
 * (36 dp a escala completa). Skia pide el radio, que es (desviación − 0,5) / 0,57735.
 */
public final class LoadingShadeView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final RectF bounds = new RectF();

    public LoadingShadeView(Context context) { this(context, null); }

    public LoadingShadeView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
        // El desenfoque de máscara exige capa de software; es un dibujo quieto tras el texto.
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        float density = getResources().getDisplayMetrics().density;
        bounds.set(220f * density, 202f * density, 740f * density, 346f * density);
        paint.setColor(0xCD020509);
        paint.setMaskFilter(new BlurMaskFilter((36f * density - 0.5f) / 0.57735f, BlurMaskFilter.Blur.NORMAL));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawOval(bounds, paint);
    }
}
