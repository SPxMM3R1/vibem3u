package cl.streambox.tv;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.text.Layout;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Velo del OSD que se adapta a lo que hay en pantalla. El contenido forma una V: sube a los dos
 * lados y baja al medio. El negro es una sola V que sigue el contorno de las dos columnas
 * ({@link #contours}), unidas por abajo y desenfocadas. Medidas de
 * {@code docs/diseno/rediseno-24/codigo/osd_velo.py}. El color es negro puro, no azulado: el azul
 * encendía las zonas de luz de la tele mini-LED.
 *
 * <p>Solo mira el contenido después de un layout y solo redibuja si cambió el contorno, a 1 punto
 * cada 4 dp: nada de trabajo por cuadro.
 */
public final class OsdScrimView extends View
        implements ViewTreeObserver.OnPreDrawListener, ViewTreeObserver.OnGlobalLayoutListener {
    private static final float OPACITY = .92f;
    private static final float AIR_DP = 20f;
    private static final float BLUR_DP = 20f;
    private static final float CELL_DP = 4f;
    /** Los polígonos siguen fuera de la pantalla para que el borde no se aclare. */
    private static final float BEYOND_DP = 160f;
    private static final long CHANGE_MS = 180L;

    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final RectF target = new RectF();
    private final Rect bounds = new Rect();
    private final float density;
    private final float cell;

    /** Contornos (en celdas) de lo dibujado y de lo que se vio en el cuadro anterior. */
    private float[][] drawn;
    private float[][] seen;
    private Bitmap shade;
    private Bitmap previous;
    private float progress = 1f;
    private ValueAnimator change;
    private boolean appearing = true;
    /** Hubo un layout (o el contenido aún se mueve): hay que volver a mirar el contorno. */
    private boolean stale = true;

    public OsdScrimView(Context context) { this(context, null); }

    public OsdScrimView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
        density = getResources().getDisplayMetrics().density;
        cell = CELL_DP * density;
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(this);
        getViewTreeObserver().addOnGlobalLayoutListener(this);
        stale = true;
    }

    @Override
    protected void onDetachedFromWindow() {
        getViewTreeObserver().removeOnPreDrawListener(this);
        getViewTreeObserver().removeOnGlobalLayoutListener(this);
        finishChange();
        super.onDetachedFromWindow();
    }

    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        if (visible) return;
        finishChange();
        appearing = true;
        stale = true;
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        drawn = null;
        appearing = true;
        stale = true;
    }

    @Override
    public void onGlobalLayout() {
        stale = true;
    }

    @Override
    public boolean onPreDraw() {
        if (!stale || !isShown() || getWidth() <= 0 || !(getParent() instanceof ViewGroup)) return true;
        float[][] now = contours(columnBoxes(true), columnBoxes(false), getWidth(), getHeight(),
                AIR_DP * density, BEYOND_DP * density, cell);
        if (Arrays.deepEquals(now, drawn)) {
            seen = now;
            stale = false;
            appearing = false;
            return true;
        }
        // Al aparecer se dibuja de inmediato. Ya visible, espera a que el contenido se quede
        // quieto: la columna derecha se acomoda animada cuando llega la línea técnica.
        if (appearing || Arrays.deepEquals(now, seen)) {
            show(now);
            stale = false;
        } else {
            postInvalidateOnAnimation();
        }
        seen = now;
        return true;
    }

    private void show(float[][] contours) {
        finishChange();
        Bitmap next = render(contours);
        boolean animate = !appearing && shade != null;
        previous = animate ? shade : null;
        shade = next;
        drawn = contours;
        appearing = false;
        invalidate();
        if (!animate) return;
        progress = 0f;
        change = ValueAnimator.ofFloat(0f, 1f).setDuration(CHANGE_MS);
        change.addUpdateListener(animator -> {
            progress = (float) animator.getAnimatedValue();
            if (progress >= 1f) previous = null;
            invalidate();
        });
        change.start();
    }

    private void finishChange() {
        if (change != null) {
            change.removeAllUpdateListeners();
            change.cancel();
            change = null;
        }
        previous = null;
        progress = 1f;
    }

    /** Cajas (izquierda, arriba, derecha, abajo) de lo visible en una columna. */
    private List<float[]> columnBoxes(boolean start) {
        ViewGroup overlay = (ViewGroup) getParent();
        List<float[]> boxes = new ArrayList<>();
        collect(overlay, overlay.findViewById(start ? R.id.osd_hero : R.id.osd_right_column), boxes);
        if (start) {
            View adjust = overlay.findViewById(R.id.logo_size_adjust);
            if (adjust != null && adjust.getVisibility() == VISIBLE) {
                // El control de tamaño del logo se ubica con setX/setY.
                boxes.add(new float[] {adjust.getX(), adjust.getY(),
                        adjust.getX() + adjust.getWidth(), adjust.getY() + adjust.getHeight()});
            }
        }
        return boxes;
    }

    /** Cajas de textos, logo y barra, sin contar las traslaciones de la animación de entrada. */
    private void collect(ViewGroup overlay, View view, List<float[]> boxes) {
        if (view == null || view.getVisibility() != VISIBLE || view.getWidth() <= 0) return;
        float width = view.getWidth();
        if (view instanceof ContinuousMarqueeTextView) {
            width = Math.min(width, ((ContinuousMarqueeTextView) view).textWidth());
        } else if (view instanceof TextView) {
            width = Math.min(width, textWidth((TextView) view));
        } else if (view instanceof ImageView) {
            if (((ImageView) view).getDrawable() == null) return;
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) {
                collect(overlay, group.getChildAt(index), boxes);
            }
            return;
        }
        if (width <= 0f) return;
        bounds.set(0, 0, view.getWidth(), view.getHeight());
        overlay.offsetDescendantRectToMyCoords(view, bounds);
        boxes.add(new float[] {bounds.left, bounds.top, bounds.left + width, bounds.bottom});
    }

    /** Ancho de la línea más larga: la descripción mide siempre 450 dp, aunque sea corta. */
    private static float textWidth(TextView view) {
        Layout layout = view.getLayout();
        if (view.length() == 0 || layout == null) return 0f;
        float width = 0f;
        for (int line = 0; line < layout.getLineCount(); line++) {
            width = Math.max(width, layout.getLineWidth(line));
        }
        return width + view.getCompoundPaddingLeft() + view.getCompoundPaddingRight();
    }

    /**
     * Contorno de cada columna: envolvente convexa de sus cajas con {@code air} de margen, hasta la
     * esquina de abajo de su lado y hasta el vértice de la V, a media distancia entre las dos y a
     * la altura de la última línea. Una columna sin nada queda vacía. Puntos x, y seguidos, en
     * celdas enteras: un dígito que cambia de ancho no mueve el velo.
     */
    static float[][] contours(List<float[]> left, List<float[]> right, float width, float height,
                              float air, float beyond, float cell) {
        float[] vertex = null;
        if (!left.isEmpty() && !right.isEmpty()) {
            float leftEnd = Float.NEGATIVE_INFINITY;
            float rightStart = Float.POSITIVE_INFINITY;
            float lastTop = Float.NEGATIVE_INFINITY;
            for (float[] box : left) {
                leftEnd = Math.max(leftEnd, box[2]);
                lastTop = Math.max(lastTop, box[1]);
            }
            for (float[] box : right) {
                rightStart = Math.min(rightStart, box[0]);
                lastTop = Math.max(lastTop, box[1]);
            }
            vertex = new float[] {Math.round((leftEnd + rightStart) / 2f / cell),
                    (float) Math.floor((lastTop - air) / cell)};
        }
        return new float[][] {contour(left, true, vertex, width, height, air, beyond, cell),
                contour(right, false, vertex, width, height, air, beyond, cell)};
    }

    private static float[] contour(List<float[]> boxes, boolean start, float[] vertex, float width,
                                   float height, float air, float beyond, float cell) {
        List<float[]> points = new ArrayList<>();
        float outer = Math.round((start ? -beyond : width + beyond) / cell);
        float floor = Math.round((height + beyond) / cell);
        for (float[] box : boxes) {
            float inner = start ? (float) Math.ceil((box[2] + air) / cell)
                    : (float) Math.floor((box[0] - air) / cell);
            float top = (float) Math.floor((box[1] - air) / cell);
            points.add(new float[] {outer, top});
            points.add(new float[] {inner, top});
            points.add(new float[] {inner, floor});
            points.add(new float[] {outer, floor});
        }
        if (points.isEmpty()) return new float[0];
        if (vertex != null) {
            points.add(vertex);
            points.add(new float[] {vertex[0], floor});
        }
        points.sort((a, b) -> a[0] != b[0] ? Float.compare(a[0], b[0]) : Float.compare(a[1], b[1]));
        List<float[]> hull = new ArrayList<>(halfHull(points));
        java.util.Collections.reverse(points);
        hull.addAll(halfHull(points));
        float[] result = new float[hull.size() * 2];
        for (int index = 0; index < hull.size(); index++) {
            result[index * 2] = hull.get(index)[0];
            result[index * 2 + 1] = hull.get(index)[1];
        }
        return result;
    }

    /** Media envolvente (cadena monótona), sin su último punto. */
    private static List<float[]> halfHull(List<float[]> points) {
        List<float[]> out = new ArrayList<>();
        for (float[] point : points) {
            while (out.size() > 1) {
                float[] a = out.get(out.size() - 2);
                float[] b = out.get(out.size() - 1);
                if ((b[0] - a[0]) * (point[1] - a[1]) - (b[1] - a[1]) * (point[0] - a[0]) > 0f) break;
                out.remove(out.size() - 1);
            }
            out.add(point);
        }
        out.remove(out.size() - 1);
        return out;
    }

    private Bitmap render(float[][] contours) {
        int width = Math.max(1, Math.round(getWidth() / cell));
        int height = Math.max(1, Math.round(getHeight() / cell));
        Bitmap mask = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(mask);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(0xFF000000);
        for (float[] points : contours) {
            if (points.length == 0) continue;
            Path path = new Path();
            path.moveTo(points[0], points[1]);
            for (int index = 2; index < points.length; index += 2) {
                path.lineTo(points[index], points[index + 1]);
            }
            path.close();
            canvas.drawPath(path, fill);
        }
        int[] pixels = new int[width * height];
        mask.getPixels(pixels, 0, width, 0, 0, width, height);
        mask.recycle();
        float[] alpha = new float[pixels.length];
        for (int index = 0; index < pixels.length; index++) alpha[index] = pixels[index] >>> 24;
        SoftGlow.blur(alpha, width, height, BLUR_DP / CELL_DP);
        for (int index = 0; index < pixels.length; index++) {
            pixels[index] = Math.min(255, Math.round(alpha[index] * OPACITY)) << 24;
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (shade == null) return;
        target.set(0f, 0f, getWidth(), getHeight());
        if (previous != null) {
            paint.setAlpha(Math.round(255f * (1f - progress)));
            canvas.drawBitmap(previous, null, target, paint);
        }
        paint.setAlpha(Math.round(255f * progress));
        canvas.drawBitmap(shade, null, target, paint);
    }
}
