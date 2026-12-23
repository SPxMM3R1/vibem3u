package cl.streambox.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/**
 * Velo del OSD: una franja pegada al borde inferior, detrás del texto; el resto del video queda sin
 * oscurecer. Con el detalle abierto se suma otra más alta, solo a la izquierda, tras la
 * descripción. Paradas de {@code velo_osd} en {@code docs/diseno/rediseno-24/codigo/lib.py}. El
 * color es negro puro, no azulado: el azul encendía las zonas de luz de la tele mini-LED.
 */
public final class OsdScrimView extends View {
    private static final int VEIL = 0x000000;
    private static final float[] BAND_Y = {0f, .56f, .66f, .75f, .84f, .92f, 1f};
    private static final float[] BAND_ALPHA = {0f, 0f, .24f, .60f, .86f, .94f, .97f};

    /** Franja extra del detalle: opacidad vertical por horizontal. */
    private static final float[] DETAIL_Y = {0f, .44f, .58f, .72f, .84f, 1f};
    private static final float[] DETAIL_Y_ALPHA = {0f, 0f, .36f, .62f, .50f, 0f};
    private static final float[] DETAIL_X = {0f, .46f, .74f, 1f};
    private static final float[] DETAIL_X_ALPHA = {1f, .92f, 0f, 0f};

    private final Paint bandPaint = new Paint(Paint.DITHER_FLAG);
    private final Paint detailPaint = new Paint(Paint.DITHER_FLAG);
    private boolean detail;

    public OsdScrimView(Context context) { this(context, null); }

    public OsdScrimView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
    }

    void setDetail(boolean detail) {
        if (this.detail == detail) return;
        this.detail = detail;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        updateShaders(width, height);
    }

    private void updateShaders(int width, int height) {
        if (width <= 0 || height <= 0) return;
        bandPaint.setShader(new LinearGradient(0f, 0f, 0f, height,
                veil(BAND_ALPHA), BAND_Y, Shader.TileMode.CLAMP));
        detailPaint.setShader(new ComposeShader(
                new LinearGradient(0f, 0f, 0f, height,
                        veil(DETAIL_Y_ALPHA), DETAIL_Y, Shader.TileMode.CLAMP),
                new LinearGradient(0f, 0f, width, 0f,
                        veil(DETAIL_X_ALPHA), DETAIL_X, Shader.TileMode.CLAMP),
                PorterDuff.Mode.DST_IN));
    }

    private static int[] veil(float[] alphas) {
        int[] colors = new int[alphas.length];
        for (int i = 0; i < alphas.length; i++) colors[i] = (Math.round(alphas[i] * 255f) << 24) | VEIL;
        return colors;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        // Nada que pintar sobre la primera parada visible: la GPU de la tele es el cuello.
        float height = getHeight();
        canvas.drawRect(0f, BAND_Y[1] * height, getWidth(), height, bandPaint);
        if (detail) canvas.drawRect(0f, DETAIL_Y[1] * height, getWidth(), height, detailPaint);
    }
}
