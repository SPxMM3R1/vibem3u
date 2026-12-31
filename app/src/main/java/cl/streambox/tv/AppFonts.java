package cl.streambox.tv;

import android.content.Context;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

/** Roboto 3 incluida en la app; una sola instancia por peso (ver res/font/roboto*.xml). */
public final class AppFonts {
    private static Typeface regular;
    private static Typeface light;
    private static Typeface medium;
    private static Typeface semiBold;
    private static Typeface bold;

    /**
     * Ancho real de cada letra. Sin esto Android redondea cada avance a un píxel entero y un
     * texto largo queda hasta 6 px más corto o más largo que en los mockups.
     */
    static final int TEXT_FLAGS = Paint.SUBPIXEL_TEXT_FLAG | Paint.LINEAR_TEXT_FLAG;

    private static final String NO_KERNING = "'kern' 0";

    private AppFonts() {}

    /** Ancho del texto con decimales: {@code Paint.measureText} lo sube al píxel entero. */
    static float width(TextView view, Typeface typeface) {
        Paint paint = new Paint(view.getPaint());
        paint.setTypeface(typeface);
        return width(paint, view.getText().toString());
    }

    static float width(Paint paint, String text) {
        int length = text.length();
        return paint.getRunAdvance(text, 0, length, 0, length, false, length);
    }

    /**
     * Interletrado sin kerning: en los mockups cada letra espaciada avanza su propio ancho, y el
     * kerning juntaba pares como TO, TA o TV hasta 3 px.
     */
    static void track(Paint paint, float spacing) {
        paint.setLetterSpacing(spacing);
        paint.setFontFeatureSettings(spacing == 0f ? null : NO_KERNING);
    }

    /**
     * Aplica {@link #TEXT_FLAGS} a un texto o a todos los que hay dentro de la vista, y quita el
     * kerning a los que llevan interletrado. Llamar después de {@code setLetterSpacing}.
     */
    public static void exact(View view) {
        if (view instanceof TextView) {
            TextView text = (TextView) view;
            text.setPaintFlags(text.getPaintFlags() | TEXT_FLAGS);
            if (text.getLetterSpacing() != 0f && text.getFontFeatureSettings() == null) {
                text.setFontFeatureSettings(NO_KERNING);
            }
        } else if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int index = 0; index < group.getChildCount(); index++) exact(group.getChildAt(index));
        }
    }

    public static synchronized Typeface regular(Context context) {
        if (regular == null) {
            regular = context.getApplicationContext().getResources().getFont(R.font.roboto);
        }
        return regular;
    }

    public static synchronized Typeface light(Context context) {
        if (light == null) light = Typeface.create(regular(context), 300, false);
        return light;
    }

    public static synchronized Typeface medium(Context context) {
        if (medium == null) medium = Typeface.create(regular(context), 500, false);
        return medium;
    }

    public static synchronized Typeface semiBold(Context context) {
        if (semiBold == null) semiBold = Typeface.create(regular(context), 600, false);
        return semiBold;
    }

    public static synchronized Typeface bold(Context context) {
        if (bold == null) bold = Typeface.create(regular(context), 700, false);
        return bold;
    }
}
