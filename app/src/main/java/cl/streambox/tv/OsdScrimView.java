package cl.streambox.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ComposeShader;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.text.Layout;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/**
 * Fondo del OSD con el lenguaje de la Guía: oscuro abajo a la izquierda (donde va el
 * texto) y abriéndose hacia la derecha y hacia arriba para dejar ver el video. Es negro
 * puro: sobre la pantalla negra de carga no aclara nada (en teles mini-LED, un gris
 * azulado encendía las zonas de luz detrás del OSD).
 *
 * <p>Desde la 0.5.60 todas las transiciones siguen una curva suave (smoothstep en
 * {@link #STOPS} paradas) en vez de una rampa recta: la rampa recta dejaba una línea
 * visible donde empezaba la sombra. La hora lleva su propia sombra elíptica difusa.
 *
 * <p>Ahora es menos alto: las tres sombras se achican juntas en vertical ({@link #scale})
 * para que el velo empiece {@link #AIR_DP} sobre el contenido, y sube con él si se abre el detalle.
 * Mockup: {@code docs/diseno/rediseno-24/codigo/osd_velo.py}.
 */
public final class OsdScrimView extends View {
    private static final int BASE = 0x000000;
    /** Aire entre el comienzo del velo y la fila del logo (dp). */
    private static final float AIR_DP = 58.5f;
    /** Altura de la sombra lateral y de la inferior (dp) con escala 1. */
    private static final float LEFT_HEIGHT_DP = 400f;
    private static final float BOTTOM_HEIGHT_DP = 190f;
    /** Parte de la sombra lateral en que el negro ya llegó a su máximo. */
    private static final float LEFT_FADE_PORTION = 0.6f;
    /** Sombra de la hora: radios de la elipse (dp, escala 1) y opacidad en el centro. */
    private static final float CLOCK_RADIUS_X_DP = 300f;
    private static final float CLOCK_RADIUS_Y_DP = 150f;
    private static final float CLOCK_ALPHA = 0.78f;
    /** Media altura de los dígitos de Roboto respecto del tamaño de letra. */
    private static final float DIGIT_HALF_HEIGHT = .355f;
    private static final int STOPS = 16;

    private final Paint leftPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint bottomPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Paint clockPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private final Matrix clockMatrix = new Matrix();
    private float scale = Float.NaN;
    private float clockCenterX = Float.NaN;
    private float clockCenterY = Float.NaN;

    public OsdScrimView(Context context) { this(context, null); }

    public OsdScrimView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
    }

    private float dp(float value) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value,
                getResources().getDisplayMetrics());
    }

    private static int base(float alpha) {
        return (Math.round(Math.max(0f, Math.min(1f, alpha)) * 255f) << 24) | BASE;
    }

    /** Curva suave: pendiente cero al empezar y al terminar, sin línea visible. */
    static float smoothstep(float t) {
        float x = Math.max(0f, Math.min(1f, t));
        return x * x * (3f - 2f * x);
    }

    /** Escala vertical del velo; nunca pasa de 1, la altura completa de la 0.7.08. */
    static float scale(float height, float contentTop, float air, float fullHeight) {
        return Math.min(1f, (height - contentTop + air) / fullHeight);
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        scale = Float.NaN;
    }

    /** Rehace los degradados solo si cambió la altura del contenido. */
    private void updateScale(int width, int height) {
        View hero = getParent() instanceof ViewGroup
                ? ((ViewGroup) getParent()).findViewById(R.id.osd_hero) : null;
        if (watchedHero == null && hero != null && isAttachedToWindow()) {
            watchedHero = hero;
            hero.addOnLayoutChangeListener(contentMoved);
        }
        float next = hero == null || hero.getHeight() <= 0 ? 1f
                : scale(height, hero.getTop() - getTop(), dp(AIR_DP), dp(LEFT_HEIGHT_DP));
        if (next == scale) return;
        scale = next;
        float leftTop = height - dp(LEFT_HEIGHT_DP) * scale;
        // De izquierda a derecha, enmascarado para que se desvanezca hacia arriba.
        Shader horizontal = new LinearGradient(0f, 0f, width, 0f,
                new int[] {base(.96f), base(.90f), base(.55f), base(.25f)},
                new float[] {0f, .34f, .64f, 1f}, Shader.TileMode.CLAMP);
        int[] maskColors = new int[STOPS + 2];
        float[] maskStops = new float[STOPS + 2];
        for (int i = 0; i <= STOPS; i++) {
            float t = i / (float) STOPS;
            maskColors[i] = base(smoothstep(t)) | 0x00FFFFFF;
            maskStops[i] = t * LEFT_FADE_PORTION;
        }
        maskColors[STOPS + 1] = 0xFFFFFFFF;
        maskStops[STOPS + 1] = 1f;
        Shader fadeUp = new LinearGradient(0f, leftTop, 0f, height, maskColors, maskStops,
                Shader.TileMode.CLAMP);
        leftPaint.setShader(new ComposeShader(horizontal, fadeUp, PorterDuff.Mode.DST_IN));

        int[] bottomColors = new int[STOPS + 1];
        float[] bottomStops = new float[STOPS + 1];
        for (int i = 0; i <= STOPS; i++) {
            float t = i / (float) STOPS;
            bottomColors[i] = base(.92f * smoothstep(t));
            bottomStops[i] = t;
        }
        bottomPaint.setShader(new LinearGradient(0f, height - dp(BOTTOM_HEIGHT_DP) * scale, 0f, height,
                bottomColors, bottomStops, Shader.TileMode.CLAMP));

        // Sombra de la hora: círculo de radio Y, estirado a elipse con la matriz.
        int[] clockColors = new int[STOPS + 1];
        float[] clockStops = new float[STOPS + 1];
        for (int i = 0; i <= STOPS; i++) {
            float t = i / (float) STOPS;
            clockColors[i] = base(CLOCK_ALPHA * smoothstep(1f - t));
            clockStops[i] = t;
        }
        clockPaint.setShader(new RadialGradient(0f, 0f, dp(CLOCK_RADIUS_Y_DP), clockColors,
                clockStops, Shader.TileMode.CLAMP));
        clockCenterX = Float.NaN;
    }

    /**
     * Centro de la hora en coordenadas de este fondo, o false si no está visible. Desde la
     * 0.6.80 la hora va dentro de {@code osd_right_column}: se suman las posiciones de cada
     * contenedor hasta el padre común (antes se usaban coordenadas de la columna y la sombra
     * quedaba arriba a la izquierda).
     */
    private boolean updateClockCenter() {
        if (!(getParent() instanceof ViewGroup)) return false;
        ViewGroup root = (ViewGroup) getParent();
        if (watchedClock == null && isAttachedToWindow()) {
            watchedClock = root.findViewById(R.id.osd_right_column);
            if (watchedClock != null) watchedClock.addOnLayoutChangeListener(contentMoved);
        }
        View clock = root.findViewById(R.id.osd_clock);
        if (clock == null || clock.getVisibility() != View.VISIBLE || clock.getWidth() <= 0) {
            return false;
        }
        float x = clock.getWidth() / 2f;
        float y = clock.getHeight() / 2f;
        if (clock instanceof TextView && ((TextView) clock).getLayout() != null) {
            // Centro de los dígitos, no de la caja, que es más ancha y más alta que la hora.
            TextView text = (TextView) clock;
            Layout layout = text.getLayout();
            x = text.getCompoundPaddingLeft()
                    + (layout.getLineLeft(0) + layout.getLineRight(0)) / 2f;
            y = text.getBaseline() - text.getTextSize() * DIGIT_HALF_HEIGHT;
        }
        View view = clock;
        while (view != root) {
            if (view.getVisibility() != View.VISIBLE) return false;
            x += view.getLeft();
            y += view.getTop();
            if (!(view.getParent() instanceof View)) return false;
            view = (View) view.getParent();
        }
        x -= getLeft();
        y -= getTop();
        if (x != clockCenterX || y != clockCenterY) {
            clockCenterX = x;
            clockCenterY = y;
            clockMatrix.setScale(CLOCK_RADIUS_X_DP / CLOCK_RADIUS_Y_DP, scale);
            clockMatrix.postTranslate(x, y);
            clockPaint.getShader().setLocalMatrix(clockMatrix);
        }
        return true;
    }

    /** La hora se mueve con los datos técnicos y el logo con el detalle: el velo los sigue. */
    private final View.OnLayoutChangeListener contentMoved =
            (view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                if (top != oldTop || left != oldLeft || bottom != oldBottom) invalidate();
            };
    private View watchedClock;
    private View watchedHero;

    @Override
    protected void onDetachedFromWindow() {
        if (watchedClock != null) watchedClock.removeOnLayoutChangeListener(contentMoved);
        watchedClock = null;
        if (watchedHero != null) watchedHero.removeOnLayoutChangeListener(contentMoved);
        watchedHero = null;
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (width <= 0 || height <= 0) return;
        updateScale(width, height);
        canvas.drawRect(0f, height - dp(LEFT_HEIGHT_DP) * scale, width, height, leftPaint);
        canvas.drawRect(0f, height - dp(BOTTOM_HEIGHT_DP) * scale, width, height, bottomPaint);
        if (clockPaint.getShader() != null && updateClockCenter()) {
            float rx = dp(CLOCK_RADIUS_X_DP);
            float ry = dp(CLOCK_RADIUS_Y_DP) * scale;
            canvas.drawRect(clockCenterX - rx, clockCenterY - ry,
                    clockCenterX + rx, clockCenterY + ry, clockPaint);
        }
    }
}
