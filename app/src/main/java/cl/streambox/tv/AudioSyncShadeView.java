package cl.streambox.tv;

import android.content.Context;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * Sombra ovalada de la sincronía del audio: una sola mancha suave {@code #020509} abajo a la
 * izquierda, sin borde visible. Geometría de {@code shade(240, 1100, 1250, 330, 1)} de
 * {@code docs/diseno/rediseno-24/codigo/ventanas_24.py} (1920 × 1080, 1 px = 0,5 dp):
 * centro (120, 550) dp, radios 625 × 165 dp. El desenfoque reproduce el del script
 * (28 px de desviación a un cuarto de escala ⇒ 112 px, 56 dp a escala completa); Skia pide
 * el radio, que es (desviación − 0,5) / 0,57735.
 */
public final class AudioSyncShadeView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final RectF bounds = new RectF();

    public AudioSyncShadeView(Context context) { this(context, null); }

    public AudioSyncShadeView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
        // El desenfoque de máscara exige capa de software; es un dibujo quieto tras el texto.
        setLayerType(LAYER_TYPE_SOFTWARE, null);
        float density = getResources().getDisplayMetrics().density;
        bounds.set((120f - 625f) * density, (550f - 165f) * density,
                (120f + 625f) * density, (550f + 165f) * density);
        paint.setColor(0xFF020509);
        paint.setMaskFilter(new BlurMaskFilter((56f * density - 0.5f) / 0.57735f, BlurMaskFilter.Blur.NORMAL));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawOval(bounds, paint);
    }
}
