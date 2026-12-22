package cl.streambox.tv;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * Sombra ovalada del aviso «Mejor calidad disponible»: una sola mancha suave
 * {@code #020509} a la derecha, tras el texto y sin borde visible. Geometría de la sombra de
 * {@code docs/diseno/rediseno-24/codigo/escenas_24.py} (1920 × 1080, 1 px = 0,5 dp):
 * elipse de 552 × 96 a 1120 × 444 dp (se recorta en el borde derecho), alfa 250 y
 * desenfoque de 28 px a un cuarto de escala (56 dp a escala completa). Skia pide el radio,
 * que es (desviación − 0,5) / 0,57735.
 */
public final class QualityUpgradeShadeView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final RectF bounds = new RectF();

    public QualityUpgradeShadeView(Context context) { this(context, null); }

    public QualityUpgradeShadeView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
        // El desenfoque de máscara exige capa de software; es un dibujo quieto tras el texto.
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        float density = getResources().getDisplayMetrics().density;
        bounds.set(552f * density, 96f * density, 1120f * density, 444f * density);
        paint.setColor(0xFA020509);
        paint.setMaskFilter(new BlurMaskFilter((56f * density - 0.5f) / 0.57735f, BlurMaskFilter.Blur.NORMAL));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawOval(bounds, paint);
    }
}
