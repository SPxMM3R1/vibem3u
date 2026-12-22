package cl.streambox.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

import java.util.Locale;

/**
 * Ajuste de la sincronía del audio («◀ 0 ms ▶», rótulo y ayuda), con las posiciones de
 * {@code docs/diseno/rediseno-24/codigo/ventanas_24.py} (1 px = 0,5 dp): línea base a 24 dp del
 * borde inferior, rótulo 16 dp más arriba y 32 dp a la izquierda. Si el valor se ensancha
 * («+1.250 ms»), lo que sigue se corre a la derecha. Los triángulos van dibujados: los de la
 * fuente del sistema cambian de tamaño según el equipo.
 */
public final class AudioSyncAdjustView extends View {
    private static final int WHITE = 0xFFFFFFFF;
    private static final int YELLOW = 0xFFFFD54A;
    /** Triángulo de 8,5 sp: avance, lado y cuánto baja de su línea base, en px del mockup. */
    private static final float ARROW_ADVANCE = 13.08f;
    private static final float ARROW_SIDE = 12.98f;
    private static final float ARROW_DESCENT = 2.1f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | AppFonts.TEXT_FLAGS);
    private final Path arrow = new Path();
    private final float px;
    private String value = "";

    public AudioSyncAdjustView(Context context) { this(context, null); }

    public AudioSyncAdjustView(Context context, AttributeSet attrs) {
        super(context, attrs);
        px = getResources().getDisplayMetrics().density / 2f;
    }

    void setValue(String text) {
        value = text;
        setContentDescription(getContext().getString(R.string.audio_sync_kicker) + ", " + text);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        Context context = getContext();
        Typeface regular = AppFonts.regular(context);
        Typeface semiBold = AppFonts.semiBold(context);
        float base = getHeight() - 48f * px;
        float x = arrow(canvas, 64f * px, base - 4f * px, 180f, .60f) + 14f * px;
        x = text(canvas, x, base, value, 48f, AppFonts.light(context), YELLOW, 1f) + 14f * px;
        x = arrow(canvas, x, base - 4f * px, 0f, .60f) + 44f * px;
        spacedText(canvas, x, base - 32f * px, context.getString(R.string.audio_sync_kicker)
                .toUpperCase(Locale.getDefault()), 15f, AppFonts.medium(context), .62f, .2f);
        x = help(canvas, x, base, R.string.audio_sync_help_ok, semiBold,
                R.string.audio_sync_help_save, regular);
        x = arrow(canvas, x, base, 90f, .92f) + 8f * px;
        x = text(canvas, x, base, context.getString(R.string.audio_sync_help_original), 18f,
                regular, WHITE, .66f) + 24f * px;
        help(canvas, x, base, R.string.audio_sync_help_back, semiBold,
                R.string.audio_sync_help_cancel, regular);
    }

    private float help(Canvas canvas, float x, float base, int key, Typeface keyFont,
            int action, Typeface actionFont) {
        x = text(canvas, x, base, getContext().getString(key), 18f, keyFont, WHITE, .92f) + 8f * px;
        return text(canvas, x, base, getContext().getString(action), 18f, actionFont, WHITE, .66f)
                + 24f * px;
    }

    private void prepare(float sizePx, Typeface typeface, int color, float alpha) {
        paint.setTextSize(sizePx * px);
        paint.setTypeface(typeface);
        paint.setColor(color);
        paint.setAlpha(Math.round(alpha * 255f));
        // La sombra suave de todos los textos sobre el video, como en la Guía.
        paint.setShadowLayer(10f * px, 0f, px, Math.round(alpha * 0x73) << 24);
    }

    /** Dibuja el texto desde {@code x} y devuelve dónde termina, con decimales. */
    private float text(Canvas canvas, float x, float base, String text, float sizePx,
            Typeface typeface, int color, float alpha) {
        prepare(sizePx, typeface, color, alpha);
        canvas.drawText(text, Math.round(x), base, paint);
        return x + advance(text);
    }

    private void spacedText(Canvas canvas, float x, float base, String text, float sizePx,
            Typeface typeface, float alpha, float spacingEm) {
        prepare(sizePx, typeface, WHITE, alpha);
        for (int index = 0; index < text.length(); index++) {
            String letter = text.substring(index, index + 1);
            canvas.drawText(letter, Math.round(x), base, paint);
            x += advance(letter) + spacingEm * paint.getTextSize();
        }
    }

    private float advance(String text) {
        int length = text.length();
        return paint.getRunAdvance(text, 0, length, 0, length, false, length);
    }

    /** Triángulo que apunta a la derecha girado {@code degrees}; devuelve dónde termina. */
    private float arrow(Canvas canvas, float x, float base, float degrees, float alpha) {
        prepare(17f, AppFonts.regular(getContext()), WHITE, alpha);
        float half = ARROW_SIDE * px / 2f;
        float centerX = Math.round(x) + ARROW_ADVANCE * px / 2f;
        float centerY = base + ARROW_DESCENT * px - half;
        arrow.rewind();
        arrow.moveTo(-half, -half);
        arrow.lineTo(half, 0f);
        arrow.lineTo(-half, half);
        arrow.close();
        canvas.save();
        canvas.translate(centerX, centerY);
        canvas.rotate(degrees);
        canvas.drawPath(arrow, paint);
        canvas.restore();
        return x + ARROW_ADVANCE * px;
    }
}
