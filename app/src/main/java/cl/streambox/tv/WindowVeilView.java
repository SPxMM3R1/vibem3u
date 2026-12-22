package cl.streambox.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/**
 * Velo de las ventanas chicas del rediseño (salir y papelera): dos degradados de pantalla
 * completa en {@code #000000}. Paradas de {@code docs/diseno/rediseno-24/codigo/ventanas_24.py}:
 * horizontal 0→86 %, .34→62 %, .62→24 %, 1→12 %; vertical 0→16 %, .30→20 %, .52→50 %,
 * .78→92 %, 1→98 %.
 */
public final class WindowVeilView extends View {
    private static final int VEIL = 0x000000;
    private static final float[] X = {0f, .34f, .62f, 1f};
    private static final float[] X_ALPHA = {.86f, .62f, .24f, .12f};
    private static final float[] Y = {0f, .30f, .52f, .78f, 1f};
    private static final float[] Y_ALPHA = {.16f, .20f, .50f, .92f, .98f};

    private final Paint horizontalPaint = new Paint(Paint.DITHER_FLAG);
    private final Paint verticalPaint = new Paint(Paint.DITHER_FLAG);

    public WindowVeilView(Context context) { this(context, null); }

    public WindowVeilView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        if (width <= 0 || height <= 0) return;
        horizontalPaint.setShader(new LinearGradient(0f, 0f, width, 0f,
                veil(X_ALPHA), X, Shader.TileMode.CLAMP));
        verticalPaint.setShader(new LinearGradient(0f, 0f, 0f, height,
                veil(Y_ALPHA), Y, Shader.TileMode.CLAMP));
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
