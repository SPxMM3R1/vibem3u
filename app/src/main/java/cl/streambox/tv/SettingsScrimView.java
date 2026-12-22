package cl.streambox.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.util.AttributeSet;
import android.view.View;

/**
 * Velo de Opciones del rediseño: dos degradados de pantalla completa en {@code #020509}
 * (horizontal y vertical), con las paradas de {@code opciones_24.py} y {@code opciones_tabs.py}.
 * Reemplaza al drawable {@code menu_backdrop_center}, que no puede expresar cinco paradas.
 */
public final class SettingsScrimView extends View {
    private static final int VEIL = 0x020509;
    private static final float[] X = {0f, .38f, .56f, .74f, 1f};
    private static final float[] X_ALPHA = {.96f, .94f, .86f, .64f, .22f};
    private static final float[] Y = {0f, .12f, .34f, .60f, 1f};
    private static final float[] Y_ALPHA = {.94f, .86f, .72f, .64f, .88f};

    private final Paint horizontalPaint = new Paint(Paint.DITHER_FLAG);
    private final Paint verticalPaint = new Paint(Paint.DITHER_FLAG);

    public SettingsScrimView(Context context) { this(context, null); }

    public SettingsScrimView(Context context, AttributeSet attrs) {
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
