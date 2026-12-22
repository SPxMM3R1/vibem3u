package cl.streambox.tv;

import android.content.Context;
import android.graphics.Typeface;

/** Roboto 3 incluida en la app; una sola instancia por peso (ver res/font/roboto*.xml). */
public final class AppFonts {
    private static Typeface regular;
    private static Typeface light;
    private static Typeface medium;
    private static Typeface semibold;
    private static Typeface bold;

    private AppFonts() {}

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

    public static synchronized Typeface semibold(Context context) {
        if (semibold == null) {
            semibold = context.getApplicationContext().getResources().getFont(R.font.roboto_semibold);
        }
        return semibold;
    }

    public static synchronized Typeface bold(Context context) {
        if (bold == null) bold = Typeface.create(regular(context), 700, false);
        return bold;
    }
}
