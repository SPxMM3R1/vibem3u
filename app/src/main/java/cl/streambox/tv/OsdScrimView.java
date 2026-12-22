package cl.streambox.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/**
 * Velo del OSD del rediseño: dos degradados de pantalla completa (de izquierda a derecha y de
 * arriba abajo) que oscurecen donde va el texto y dejan ver el video. Paradas de
 * {@code docs/diseno/rediseno-24/codigo/osd_24.py} y {@code detalle_24.py}. El color es
 * el negro azulado {@code #020509} del mockup, a pedido del usuario (antes era negro puro para no
 * encender las zonas de luz de las teles mini-LED).
 */
public final class OsdScrimView extends View {
    private static final int VEIL = 0x020509;
    private static final float[] OSD_X = {0f, .36f, .68f, 1f};
    private static final float[] OSD_X_ALPHA = {.88f, .64f, .14f, 0f};
    private static final float[] OSD_Y = {0f, .34f, .58f, .84f, 1f};
    private static final float[] OSD_Y_ALPHA = {.26f, .24f, .62f, .95f, 1f};

    /** Detalle del programa: abierto arriba, oscuro solo tras el texto. */
    private static final float[] DETAIL_X = {0f, .34f, .62f, 1f};
    private static final float[] DETAIL_X_ALPHA = {.86f, .62f, .14f, 0f};
    private static final float[] DETAIL_Y = {0f, .30f, .52f, .78f, 1f};
    private static final float[] DETAIL_Y_ALPHA = {.02f, .06f, .50f, .92f, .98f};

    private final Paint horizontalPaint = new Paint(Paint.DITHER_FLAG);
    private final Paint verticalPaint = new Paint(Paint.DITHER_FLAG);
    private boolean detail;

    public OsdScrimView(Context context) { this(context, null); }

    public OsdScrimView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
    }

    void setDetail(boolean detail) {
        if (this.detail == detail) return;
        this.detail = detail;
        updateShaders(getWidth(), getHeight());
        invalidate();
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        updateShaders(width, height);
    }

    private void updateShaders(int width, int height) {
        if (width <= 0 || height <= 0) return;
        horizontalPaint.setShader(new LinearGradient(0f, 0f, width, 0f,
                veil(detail ? DETAIL_X_ALPHA : OSD_X_ALPHA), detail ? DETAIL_X : OSD_X,
                Shader.TileMode.CLAMP));
        verticalPaint.setShader(new LinearGradient(0f, 0f, 0f, height,
                veil(detail ? DETAIL_Y_ALPHA : OSD_Y_ALPHA), detail ? DETAIL_Y : OSD_Y,
                Shader.TileMode.CLAMP));
    }

    private static int[] veil(float[] alphas) {
        int[] colors = new int[alphas.length];
        for (int i = 0; i < alphas.length; i++) colors[i] = (Math.round(alphas[i] * 255f) << 24) | VEIL;
        return colors;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        canvas.drawRect(0f, 0f, getWidth(), getHeight(), horizontalPaint);
        canvas.drawRect(0f, 0f, getWidth(), getHeight(), verticalPaint);
    }
}
