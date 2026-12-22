package cl.streambox.tv;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

/**
 * Sombra ovalada del rediseño: una sola mancha suave {@code #000000} tras un texto que va sobre
 * el video, sin borde visible. Cada layout da su geometría (ver {@code attrs.xml}), que sale de
 * los scripts de {@code docs/diseno/rediseno-24/codigo} (1 px = 0,5 dp). Como ahí, se calcula a
 * un cuarto del tamaño ({@link SoftGlow}) y se amplía: el desenfoque de Android, con radios tan
 * grandes, dejaba pasar el video.
 */
public final class OvalShadeView extends View {
    /** Un punto de la imagen chica cada 2 dp, como los scripts (480 × 270). */
    private static final float CELL_DP = 2f;

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final RectF oval = new RectF();
    private final RectF target = new RectF();
    private final float blur;
    private final int color;
    private Bitmap shade;

    public OvalShadeView(Context context) { this(context, null); }

    public OvalShadeView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
        TypedArray values = context.obtainStyledAttributes(attrs, R.styleable.OvalShadeView);
        float centerX = values.getDimension(R.styleable.OvalShadeView_shadeCenterX, 0f);
        float centerY = values.getDimension(R.styleable.OvalShadeView_shadeCenterY, 0f);
        float radiusX = values.getDimension(R.styleable.OvalShadeView_shadeRadiusX, 0f);
        float radiusY = values.getDimension(R.styleable.OvalShadeView_shadeRadiusY, 0f);
        blur = values.getDimension(R.styleable.OvalShadeView_shadeBlur, 0f);
        color = values.getColor(R.styleable.OvalShadeView_shadeColor, 0xFF000000);
        values.recycle();
        oval.set(centerX - radiusX, centerY - radiusY, centerX + radiusX, centerY + radiusY);
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        shade = null;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (getWidth() <= 0 || getHeight() <= 0) return;
        if (shade == null) {
            shade = render(getWidth(), getHeight(), oval, blur, color,
                    CELL_DP * getResources().getDisplayMetrics().density);
        }
        target.set(0f, 0f, getWidth(), getHeight());
        canvas.drawBitmap(shade, null, target, paint);
    }

    /** Mancha de {@code oval} en un área de esas medidas (px), con un punto cada {@code cell} px. */
    static Bitmap render(float areaWidth, float areaHeight, RectF oval, float blur, int color,
                         float cell) {
        int width = Math.max(1, Math.round(areaWidth / cell));
        int height = Math.max(1, Math.round(areaHeight / cell));
        Bitmap mask = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(mask);
        canvas.scale(width / areaWidth, height / areaHeight);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(0xFFFFFFFF);
        canvas.drawOval(oval, fill);
        int[] pixels = new int[width * height];
        mask.getPixels(pixels, 0, width, 0, 0, width, height);
        mask.recycle();
        float[] alpha = new float[pixels.length];
        for (int index = 0; index < pixels.length; index++) alpha[index] = pixels[index] >>> 24;
        SoftGlow.blur(alpha, width, height, blur / cell);
        float strength = (color >>> 24) / 255f;
        for (int index = 0; index < pixels.length; index++) {
            int value = Math.min(255, Math.round(alpha[index] * strength));
            pixels[index] = value << 24 | color & 0xFFFFFF;
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
    }
}
