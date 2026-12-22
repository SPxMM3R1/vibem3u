package cl.streambox.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.TextUtils;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Hora, fecha y clima arriba a la derecha de la Guía, con el estilo del reloj del OSD. Medidas del
 * mockup aprobado ({@code docs/diseno/rediseno-24/codigo/guia_clima.py}, 1 px = 0,5 dp), en dp desde
 * el margen derecho. Sin clima quedan la hora y la fecha en el mismo lugar.
 */
final class GuideClock {
    private static final Locale CHILE = Locale.forLanguageTag("es-CL");
    private static final int WHITE = 0xFFFFFFFF;
    private static final int YELLOW = 0xFFFFD54A;
    private static final int CLOUD = 0xF0FFFFFF;
    private static final float ICON = 28f;
    private static final float STROKE = 2f;
    /** Punto de la sombra cada 2 dp, como {@link OvalShadeView}. */
    private static final float SHADE_CELL = 2f;

    private final Context context;
    private final float density;
    private final TextPaint paint =
            new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG | Paint.LINEAR_TEXT_FLAG);
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadePaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
    private final RectF shadeArea = new RectF();
    private final SimpleDateFormat hour = new SimpleDateFormat("HH:mm", Locale.getDefault());
    private final SimpleDateFormat date = new SimpleDateFormat("EEEE d 'de' MMMM", CHILE);
    private Bitmap shade;

    GuideClock(Context context) {
        this.context = context;
        density = context.getResources().getDisplayMetrics().density;
        paint.setShadowLayer(dp(5), 0f, dp(0.5f), 0x73000000);
    }

    private float dp(float value) {
        return value * density;
    }

    /** Mancha oscura tras el bloque: va sobre el fondo y bajo todo lo demás. */
    void drawShade(Canvas canvas, float right) {
        // Óvalo de 170 × 95 dp centrado a 95 dp del margen; el área cubre además tres desvíos.
        float blur = 52.25f;
        float spread = 3f * blur;
        shadeArea.set(right - dp(95 + 170 + spread), 0f, right + dp(32), dp(85 + 95 + spread));
        if (shade == null) {
            float centerX = shadeArea.width() - dp(32 + 95);
            RectF oval = new RectF(centerX - dp(170), dp(85 - 95), centerX + dp(170), dp(85 + 95));
            shade = OvalShadeView.render(shadeArea.width(), shadeArea.height(), oval, dp(blur),
                    0xA6000000, dp(SHADE_CELL));
        }
        canvas.drawBitmap(shade, null, shadeArea, shadePaint);
    }

    void draw(Canvas canvas, float right, long nowMillis, GuideWeather weather) {
        Date now = new Date(nowMillis);
        text(canvas, hour.format(now), right, 64f, 38f, AppFonts.light(context), -0.01f, 0xFFFFFFFF);
        // 0,2 em en el mockup, que redondea cada letra al píxel: así el ancho queda igual.
        text(canvas, date.format(now).toUpperCase(CHILE), right, 88f, 7.5f,
                AppFonts.medium(context), 0.194f, 0x9EFFFFFF);
        if (weather == null) return;
        float degrees = text(canvas, context.getString(R.string.weather_degrees, weather.temperature),
                right, 131f, 22f, AppFonts.light(context), 0f, WHITE);
        drawIcon(canvas, degrees - dp(36), dp(108), weather);
        text(canvas, context.getString(R.string.weather_place, context.getString(weather.label()),
                weather.city), right, 150f, 9f, AppFonts.regular(context), 0f, 0x9EFFFFFF);
        text(canvas, context.getString(R.string.weather_range, weather.max, weather.min), right, 165f,
                7f, AppFonts.medium(context), 0.184f, 0x73FFFFFF);
    }

    /** Texto que termina en {@code right}; devuelve dónde empieza. */
    private float text(Canvas canvas, String value, float right, float baseline, float size,
                       android.graphics.Typeface typeface, float spacing, int color) {
        paint.setTypeface(typeface);
        paint.setTextSize(dp(size));
        AppFonts.track(paint, spacing);
        paint.setColor(color);
        String shown = TextUtils.ellipsize(value, paint, dp(300), TextUtils.TruncateAt.END).toString();
        // El interletrado va entre letras: el de después de la última no cuenta.
        float left = right - AppFonts.width(paint, shown) + spacing * paint.getTextSize();
        canvas.drawText(shown, left, dp(baseline), paint);
        return left;
    }

    private void drawIcon(Canvas canvas, float left, float top, GuideWeather weather) {
        float size = dp(ICON);
        GuideWeather.Sky sky = weather.sky;
        if (sky == GuideWeather.Sky.CLEAR) {
            fill(canvas, star(left + size * 0.5f, top + size * 0.56f, size * 0.23f, weather.day), YELLOW);
            return;
        }
        // Lo que cae va bajo la nube, que sube para dejarle espacio.
        boolean falling = sky != GuideWeather.Sky.PARTLY && sky != GuideWeather.Sky.CLOUDY;
        float cloudTop = falling ? top - size * 0.16f : top;
        Path cloud = cloud(left, cloudTop, size);
        Path grown = outline(cloud, 2f * dp(STROKE));
        grown.op(cloud, Path.Op.DIFFERENCE);
        if (sky == GuideWeather.Sky.PARTLY) {
            Path star = star(left + size * 0.64f, top + size * 0.32f, size * 0.19f, weather.day);
            star.op(cloud, Path.Op.DIFFERENCE);
            fill(canvas, star, YELLOW);
        }
        fill(canvas, grown, CLOUD);
        if (falling) fill(canvas, falling(sky, left, cloudTop + size * 0.98f, size),
                sky == GuideWeather.Sky.STORM ? YELLOW : CLOUD);
    }

    private void fill(Canvas canvas, Path path, int color) {
        iconPaint.setStyle(Paint.Style.FILL);
        iconPaint.setColor(color);
        canvas.drawPath(path, iconPaint);
    }

    /** Contorno relleno de un trazo, para poder recortarlo con otra forma. */
    private Path outline(Path source, float width) {
        iconPaint.setStyle(Paint.Style.STROKE);
        iconPaint.setStrokeWidth(width);
        iconPaint.setStrokeJoin(Paint.Join.ROUND);
        iconPaint.setStrokeCap(Paint.Cap.BUTT);
        Path result = new Path();
        iconPaint.getFillPath(source, result);
        return result;
    }

    /** Sol con ocho rayos de día; luna de noche. */
    private Path star(float x, float y, float radius, boolean day) {
        if (!day) {
            Path moon = new Path();
            moon.addCircle(x, y, radius * 1.4f, Path.Direction.CW);
            Path bite = new Path();
            bite.addCircle(x + radius * 0.75f, y - radius * 0.45f, radius * 1.15f, Path.Direction.CW);
            moon.op(bite, Path.Op.DIFFERENCE);
            return moon;
        }
        Path lines = new Path();
        lines.addCircle(x, y, radius - dp(STROKE) / 2f, Path.Direction.CW);
        for (int ray = 0; ray < 8; ray++) {
            double angle = Math.PI / 4d * ray;
            float cos = (float) Math.cos(angle);
            float sin = (float) Math.sin(angle);
            lines.moveTo(x + cos * radius * 1.5f, y + sin * radius * 1.5f);
            lines.lineTo(x + cos * radius * 1.95f, y + sin * radius * 1.95f);
        }
        return outline(lines, dp(STROKE));
    }

    private static Path cloud(float x, float y, float size) {
        Path cloud = new Path();
        cloud.addRect(x + size * 0.28f, y + size * 0.6f, x + size * 0.74f, y + size * 0.86f,
                Path.Direction.CW);
        float[][] puffs = {{0.28f, 0.66f, 0.20f}, {0.50f, 0.55f, 0.27f}, {0.74f, 0.68f, 0.18f}};
        for (float[] puff : puffs) {
            Path circle = new Path();
            circle.addCircle(x + size * puff[0], y + size * puff[1], size * puff[2], Path.Direction.CW);
            cloud.op(circle, Path.Op.UNION);
        }
        return cloud;
    }

    /** Lluvia, nieve, niebla o rayo bajo la nube; {@code y} es donde empieza. */
    private Path falling(GuideWeather.Sky sky, float x, float y, float size) {
        Path marks = new Path();
        if (sky == GuideWeather.Sky.SNOW) {
            for (int dot = 0; dot < 3; dot++) {
                marks.addCircle(x + size * (0.27f + 0.24f * dot), y + size * (dot == 1 ? 0.14f : 0.06f),
                        dp(1.25f), Path.Direction.CW);
            }
            return marks;
        }
        if (sky == GuideWeather.Sky.STORM) {
            marks.moveTo(x + size * 0.56f, y - size * 0.04f);
            marks.lineTo(x + size * 0.42f, y + size * 0.09f);
            marks.lineTo(x + size * 0.56f, y + size * 0.09f);
            marks.lineTo(x + size * 0.44f, y + size * 0.23f);
            return outline(marks, dp(1.75f));
        }
        if (sky == GuideWeather.Sky.FOG) {
            for (int line = 0; line < 2; line++) {
                float lineY = y + size * (0.05f + 0.13f * line);
                marks.moveTo(x + size * (line == 0 ? 0.12f : 0.24f), lineY);
                marks.lineTo(x + size * (line == 0 ? 0.88f : 0.76f), lineY);
            }
            return outline(marks, dp(1.75f));
        }
        float length = sky == GuideWeather.Sky.DRIZZLE ? 0.09f : 0.19f;
        for (int drop = 0; drop < 3; drop++) {
            float dropX = x + size * (0.31f + 0.22f * drop);
            marks.moveTo(dropX, y);
            marks.lineTo(dropX - size * length * 0.45f, y + size * length);
        }
        return outline(marks, dp(1.75f));
    }
}
