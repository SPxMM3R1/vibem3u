package cl.streambox.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.util.AttributeSet;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * Dibujo del control remoto de Opciones › Interfaz, tal cual
 * {@code docs/diseno/rediseno-24/codigo/interfaz_control4.py} desde «# control»:
 * cuerpo, botones, iconos, aro, rótulos con su línea y punto, foco y modo
 * aprender, para Hisense y Chromecast. 1 px del script = 0,5 dp: la vista
 * ocupa 960 × 540 dp y todo se dibuja en coordenadas de aquel lienzo de
 * 1920 × 1080, multiplicadas por la escala que toque. Los rótulos salen de
 * {@link RemoteShortcuts} vía {@link RemoteControlLabels}; esta vista no
 * dibuja fondo, pestañas ni la columna izquierda. Las teclas las maneja
 * {@link RemoteShortcutsEditor}.
 *
 * <p>El resplandor del foco se hornea en una imagen del tamaño del control
 * (base + copia difuminada de lo encendido, {@link SoftGlow}, + lo encendido) que se rehace solo
 * cuando cambia el estado o el tamaño; en {@code onDraw} solo se dibuja esa
 * imagen y los rótulos.
 */
public final class RemoteControlView extends View {

    public enum Model {
        HISENSE,
        CHROMECAST
    }

    private static final int CYAN = 0xFF00B8D9;
    private static final int YELLOW = 0xFFFFD54A;
    private static final int WHITE = 0xFFFFFFFF;
    private static final float ON = .72f;
    private static final float OFF = .24f;
    private static final float LW = 1.5f;

    // Lienzo del script (px): centro y ancho común del control, recorte del control.
    private static final float VW = 184f;
    private static final float RING_Y = 400f;
    private static final float CXC = 1390f;
    private static final float CX0 = CXC - VW / 2f;
    private static final float PW = 260f;
    private static final float PH = 900f;
    private static final float PX = CXC - PW / 2f;
    private static final float PY = RING_Y - 240f;
    private static final float GAP = 56f;
    private static final int LINE = 0x46FFFFFF;

    // Triángulos de las flechas del texto, como en AudioSyncAdjustView: en el
    // script salen de DejaVu Sans a 0,85 del tamaño; acá se dibujan con las
    // medidas de DejaVu a 17 px (avance, lado y descenso bajo la línea base).
    private static final float ARROW_ADVANCE_17 = 13.08f;
    private static final float ARROW_SIDE_17 = 12.98f;
    private static final float ARROW_DESCENT_17 = 2.1f;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | AppFonts.TEXT_FLAGS);
    private final Paint measurePaint = new Paint(Paint.ANTI_ALIAS_FLAG | AppFonts.TEXT_FLAGS);
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
    private final PorterDuffXfermode replace = new PorterDuffXfermode(PorterDuff.Mode.SRC);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final Paint.FontMetrics fontMetrics = new Paint.FontMetrics();
    private final Typeface regular;
    private final Typeface medium;
    private final Typeface bold;

    private Model model = Model.HISENSE;
    private String modelName;
    private RemoteShortcuts shortcuts = RemoteShortcuts.defaults();
    private RemoteShortcuts.Button focused;
    private boolean learning;
    /** El botón apretado no sirve para el atajo elegido. */
    private boolean rejected;

    private Bitmap remoteBitmap;
    private boolean remoteDirty = true;
    private Model bitmapModel;
    private RemoteShortcuts.Button bitmapFocused;
    private boolean bitmapLearning;
    private float bitmapScale = Float.NaN;
    private int bitmapWidth;
    private int bitmapHeight;

    // Medidas del control en curso (unidades del script) y escala del dibujo.
    private boolean hisense = true;
    private float q;
    private float ox;
    private float oy;
    private float ringR;
    private float okR;
    private float chevDist;
    private float bottom;
    private float drawScale = 1f;
    private float drawOffX;
    private float drawOffY;
    /** Dentro de la imagen del control cada forma reemplaza a la de abajo, como en el script. */
    private boolean replacing;

    public RemoteControlView(Context context) {
        this(context, null);
    }

    public RemoteControlView(Context context, AttributeSet attrs) {
        super(context, attrs);
        regular = AppFonts.regular(context);
        medium = AppFonts.medium(context);
        bold = AppFonts.bold(context);
        setWillNotDraw(false);
    }

    /** Control a dibujar y el nombre que va debajo; {@code name} nulo usa el del modelo. */
    public void setModel(Model model, String name) {
        this.model = model == null ? Model.HISENSE : model;
        modelName = name;
        remoteDirty = true;
        invalidate();
    }

    public void setModel(Model model) {
        setModel(model, null);
    }

    /** Atajos que rotulan los botones; {@code null} vuelve a los de siempre. */
    public void setShortcuts(RemoteShortcuts shortcuts) {
        this.shortcuts = shortcuts == null ? RemoteShortcuts.defaults() : shortcuts;
        invalidate();
    }

    /** Atajo con el foco, o {@code null} si ninguno. */
    public void setFocusedButton(RemoteShortcuts.Button button) {
        focused = button;
        remoteDirty = true;
        invalidate();
    }

    /** Modo aprender: todos los botones asignables en cian suave. */
    public void setLearning(boolean learning) {
        this.learning = learning;
        remoteDirty = true;
        invalidate();
    }

    /** Aprendiendo: el último botón apretado no sirve para el atajo elegido. */
    void setRejected(boolean rejected) {
        this.rejected = rejected;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        remoteDirty = true;
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        if (remoteBitmap != null) {
            remoteBitmap.recycle();
            remoteBitmap = null;
        }
        remoteDirty = true;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (width == 0 || height == 0) return;
        float scale = Math.min(width / 1920f, height / 1080f);
        if (scale <= 0) scale = getResources().getDisplayMetrics().density / 2f;
        float offX = (width - 1920f * scale) / 2f;
        float offY = (height - 1080f * scale) / 2f;
        ensureRemoteBitmap(scale);
        if (remoteBitmap != null) {
            rect.set(offX + PX * scale, offY + PY * scale,
                    offX + (PX + PW) * scale, offY + (PY + PH) * scale);
            canvas.drawBitmap(remoteBitmap, null, rect, bitmapPaint);
        }
        setupModel(model);
        drawScale = scale;
        drawOffX = offX;
        drawOffY = offY;
        replacing = false;
        drawLabels(canvas);
        drawCaption(canvas);
    }

    // ---------------- coordenadas ----------------

    private void setupModel(Model which) {
        hisense = which != Model.CHROMECAST;
        if (hisense) {
            q = VW / 470f;
            ox = 277f;
            oy = 533f;
            ringR = 167f;
            okR = 77f;
            chevDist = 126f;
            bottom = 1920f;
        } else {
            q = VW / 38f;
            ox = 19f;
            oy = 19.5f;
            ringR = 14.2f;
            okR = 6.3f;
            chevDist = 10.4f;
            bottom = 122f;
        }
    }

    /** x en unidades del control → px del lienzo en curso. */
    private float sx(float x) {
        return drawOffX + (CXC + (x - ox) * q) * drawScale;
    }

    private float sy(float y) {
        return drawOffY + (RING_Y + (y - oy) * q) * drawScale;
    }

    /** Coordenada ya en px de pantalla del script (1920 × 1080). */
    private float sxx(float screenX) {
        return drawOffX + screenX * drawScale;
    }

    private float syy(float screenY) {
        return drawOffY + screenY * drawScale;
    }

    private float len(float mockupPx) {
        return mockupPx * drawScale;
    }

    private float ctrlLen(float units) {
        return units * q * drawScale;
    }

    private static int wh(float alpha) {
        return argb(alpha, 255, 255, 255);
    }

    private static int argb(float alpha, int r, int g, int b) {
        return android.graphics.Color.argb(Math.round(alpha * 255f), r, g, b);
    }

    private static int cyanAlpha(float alpha) {
        return argb(alpha, 0x00, 0xB8, 0xD9);
    }

    private void fillStyle(int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setXfermode(replacing ? replace : null);
        paint.setShadowLayer(0, 0, 0, 0);
    }

    private void strokeStyle(int color, float widthMockup) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(len(widthMockup));
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setColor(color);
        paint.setXfermode(replacing ? replace : null);
        paint.setShadowLayer(0, 0, 0, 0);
    }

    // ---------------- formas del control ----------------

    private void circ(Canvas canvas, float x, float y, float r, int outline, int fill,
            float widthMockup) {
        float cx = sx(x);
        float cy = sy(y);
        float radius = ctrlLen(r);
        if (fill != 0) {
            fillStyle(fill);
            canvas.drawCircle(cx, cy, radius, paint);
        }
        if (outline != 0) {
            strokeStyle(outline, widthMockup);
            canvas.drawCircle(cx, cy, radius - len(widthMockup) / 2f, paint);
        }
    }

    private void box(Canvas canvas, float x0, float y0, float x1, float y1, float r,
            int outline, int fill, float widthMockup) {
        rect.set(sx(x0), sy(y0), sx(x1), sy(y1));
        float radius = ctrlLen(r);
        if (fill != 0) {
            fillStyle(fill);
            canvas.drawRoundRect(rect, radius, radius, paint);
        }
        if (outline != 0) {
            strokeInside(canvas, radius, outline, widthMockup);
        }
    }

    /** Contorno de {@link #rect} por dentro de su borde, como los dibuja el script. */
    private void strokeInside(Canvas canvas, float radius, int color, float widthMockup) {
        float half = len(widthMockup) / 2f;
        rect.inset(half, half);
        strokeStyle(color, widthMockup);
        canvas.drawRoundRect(rect, radius - half, radius - half, paint);
    }

    private void word(Canvas canvas, float x, float y, String text, float sizeMockup,
            int color, Typeface typeface) {
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(len(sizeMockup));
        paint.setTypeface(typeface);
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setColor(color);
        paint.setXfermode(replacing ? replace : null);
        paint.setShadowLayer(0, 0, 0, 0);
        paint.getFontMetrics(fontMetrics);
        float baseline = sy(y) - (fontMetrics.ascent + fontMetrics.descent) / 2f;
        canvas.drawText(text, sx(x), baseline, paint);
        paint.setTextAlign(Paint.Align.LEFT);
    }

    private void line(Canvas canvas, float x, float y, float k, int color, float widthMockup,
            float... ab) {
        path.reset();
        for (int i = 0; i + 1 < ab.length; i += 2) {
            float px = sx(x + ab[i] * k);
            float py = sy(y + ab[i + 1] * k);
            if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
        }
        strokeStyle(color, widthMockup);
        canvas.drawPath(path, paint);
    }

    private void filledPoly(Canvas canvas, float x, float y, float k, int color, float... ab) {
        path.reset();
        for (int i = 0; i + 1 < ab.length; i += 2) {
            float px = sx(x + ab[i] * k);
            float py = sy(y + ab[i + 1] * k);
            if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
        }
        path.close();
        fillStyle(color);
        canvas.drawPath(path, paint);
    }

    private void arc(Canvas canvas, float x, float y, float k, float r, float start, float end,
            float cxK, float cyK, float widthMockup, int color) {
        float cx = sx(x + cxK * k);
        float cy = sy(y + cyK * k);
        float radius = ctrlLen(r * k) - len(widthMockup) / 2f;
        rect.set(cx - radius, cy - radius, cx + radius, cy + radius);
        strokeStyle(color, widthMockup);
        canvas.drawArc(rect, start, end - start, false, paint);
    }

    private void filledCircle(Canvas canvas, float cx, float cy, float radiusPx, int color) {
        fillStyle(color);
        canvas.drawCircle(cx, cy, radiusPx, paint);
    }

    private void icon(Canvas canvas, String kind, float x, float y, float k, int color) {
        switch (kind) {
            case "power":
                arc(canvas, x, y, k, .9f, -55f, 235f, 0f, 0f, 1.4f, color);
                line(canvas, x, y, k, color, 1.4f, 0f, -1f, 0f, -.1f);
                break;
            case "input":
                line(canvas, x, y, k, color, 1.4f,
                        -.5f, -.45f, -.5f, -.9f, .95f, -.9f, .95f, .9f, -.5f, .9f, -.5f, .45f);
                line(canvas, x, y, k, color, 1.4f, -1.05f, 0f, .4f, 0f);
                line(canvas, x, y, k, color, 1.4f, 0f, -.4f, .4f, 0f, 0f, .4f);
                break;
            case "mic":
                box(canvas, x - .32f * k, y - 1f * k, x + .32f * k, y + .3f * k,
                        .32f * k, 0, color, LW);
                arc(canvas, x, y, k, .65f, 0f, 180f, 0f, -.05f, 1.4f, color);
                line(canvas, x, y, k, color, 1.4f, 0f, .6f, 0f, 1f);
                break;
            case "user":
                filledCircle(canvas, sx(x), sy(y - .45f * k), ctrlLen(.45f * k), color);
                box(canvas, x - .9f * k, y + .15f * k, x + .9f * k, y + .9f * k,
                        .36f * k, 0, color, LW);
                break;
            case "gear":
                circ(canvas, x, y, .62f * k, color, 0, 2f);
                for (int i = 0; i < 8; i++) {
                    double t = Math.PI / 4d * i;
                    line(canvas, x, y, k, color, 1.8f,
                            (float) (.62d * Math.cos(t)), (float) (.62d * Math.sin(t)),
                            (float) Math.cos(t), (float) Math.sin(t));
                }
                break;
            case "back":
                line(canvas, x, y, k, color, 1.4f, 1f, 0f, -.9f, 0f);
                line(canvas, x, y, k, color, 1.4f, -.15f, -.75f, -.9f, 0f, -.15f, .75f);
                break;
            case "tv":
                line(canvas, x, y, k, color, 1.4f,
                        -1f, -.35f, 1f, -.35f, 1f, .85f, -1f, .85f, -1f, -.35f);
                line(canvas, x, y, k, color, 1.4f, -.5f, -.95f, 0f, -.4f, .5f, -.95f);
                break;
            case "home":
                filledPoly(canvas, x, y, k, color,
                        0f, -1f, .95f, -.1f, .95f, .9f, .3f, .9f, .3f, .25f,
                        -.3f, .25f, -.3f, .9f, -.95f, .9f, -.95f, -.1f);
                break;
            case "mute":
                filledPoly(canvas, x, y, k, color,
                        -1.05f, -.35f, -.6f, -.35f, 0f, -.85f, 0f, .85f,
                        -.6f, .35f, -1.05f, .35f);
                line(canvas, x, y, k, color, 1.4f, .35f, -.35f, 1.05f, .35f);
                line(canvas, x, y, k, color, 1.4f, 1.05f, -.35f, .35f, .35f);
                break;
            case "menu":
                for (float j : new float[] {-.7f, 0f, .7f}) {
                    line(canvas, x, y, k, color, 1.4f, -1f, j, 1f, j);
                }
                break;
            case "play":
                filledPoly(canvas, x, y, k, color, -1.1f, -.8f, .1f, 0f, -1.1f, .8f);
                line(canvas, x, y, k, color, 1.4f, .45f, -.8f, .45f, .8f);
                line(canvas, x, y, k, color, 1.4f, .95f, -.8f, .95f, .8f);
                break;
            case "grid":
                for (float a : new float[] {-.8f, 0f, .8f}) {
                    for (float b : new float[] {-.8f, 0f, .8f}) {
                        filledCircle(canvas, sx(x + a * k), sy(y + b * k), len(1.1f), color);
                    }
                }
                break;
            case "folder":
                line(canvas, x, y, k, color, 1.4f,
                        -1.1f, .8f, -1.1f, -.8f, -.3f, -.8f, -.05f, -.5f,
                        1.1f, -.5f, 1.1f, .8f, -1.1f, .8f);
                filledPoly(canvas, x, y, k, color, -.25f, -.2f, .4f, .15f, -.25f, .5f);
                break;
            case "assistant":
                float[][] dots = {
                        {-.35f, -.2f, .55f}, {.6f, -.05f, .3f},
                        {.45f, .7f, .36f}, {.95f, -.55f, .16f}};
                for (float[] dot : dots) {
                    filledCircle(canvas, sx(x + dot[0] * k), sy(y + dot[1] * k),
                            ctrlLen(dot[2] * k), color);
                }
                break;
            case "up":
                line(canvas, x, y, k, color, 1.4f, -1f, .5f, 0f, -.5f, 1f, .5f);
                break;
            case "down":
                line(canvas, x, y, k, color, 1.4f, -1f, -.5f, 0f, .5f, 1f, -.5f);
                break;
            default:
                break;
        }
    }

    private void btn(Canvas canvas, String kind, float x, float y, float r, float k, boolean on) {
        float al = on ? ON : OFF;
        circ(canvas, x, y, r, wh(al), wh(on ? .05f : .025f), LW);
        icon(canvas, kind, x, y, k, wh(al + .08f));
    }

    private void chev(Canvas canvas, int dx, int dy, int color, float widthMockup) {
        float k = ringR * .075f;
        float cx = ox + dx * chevDist;
        float cy = oy + dy * chevDist;
        path.reset();
        if (dx != 0) {
            path.moveTo(sx(cx - dx * k), sy(cy - 2f * k));
            path.lineTo(sx(cx + dx * k), sy(cy));
            path.lineTo(sx(cx - dx * k), sy(cy + 2f * k));
        } else {
            path.moveTo(sx(cx - 2f * k), sy(cy - dy * k));
            path.lineTo(sx(cx), sy(cy + dy * k));
            path.lineTo(sx(cx + 2f * k), sy(cy - dy * k));
        }
        strokeStyle(color, widthMockup);
        canvas.drawPath(path, paint);
    }

    private void drawBase(Canvas canvas) {
        if (hisense) {
            drawHisenseBase(canvas);
        } else {
            box(canvas, 36.5f, 18f, 39.3f, 42f, 1.4f, wh(OFF), wh(.04f), LW);
            rect.set(sx(0f), sy(0f), sx(38f), sy(122f));
            float radius = ctrlLen(19f);
            fillStyle(argb(1f, 3, 6, 10));
            canvas.drawRoundRect(rect, radius, radius, paint);
            fillStyle(wh(.045f));
            canvas.drawRoundRect(rect, radius, radius, paint);
            strokeInside(canvas, radius, wh(.42f), LW);
            btn(canvas, "back", 10.6f, 45f, 5.1f, 2.1f, true);
            btn(canvas, "assistant", 27.4f, 45f, 5.1f, 2.2f, false);
            btn(canvas, "home", 10.6f, 58.5f, 5.1f, 2.1f, false);
            btn(canvas, "mute", 27.4f, 58.5f, 5.1f, 2.2f, false);
            String[] names = {"YouTube", "NETFLIX"};
            float[] xs = {10.6f, 27.4f};
            for (int i = 0; i < names.length; i++) {
                box(canvas, xs[i] - 7f, 67.6f, xs[i] + 7f, 76.4f, 4.4f,
                        wh(OFF), wh(.025f), LW);
                word(canvas, xs[i], 72f, names[i], 11f, wh(OFF + .10f), medium);
            }
            btn(canvas, "power", 10.6f, 85f, 3.3f, 1.5f, false);
            btn(canvas, "input", 27.4f, 85f, 3.3f, 1.4f, false);
        }
        // Aro: claro como en el control real, OK oscuro al centro.
        circ(canvas, ox, oy, ringR, wh(ON), wh(.10f), LW);
        circ(canvas, ox, oy, okR, wh(ON), argb(1f, 6, 10, 15), LW);
        if (hisense) {
            word(canvas, ox, oy, "OK", 15f, wh(.85f), medium);
        }
        for (int[] v : new int[][] {{0, -1}, {0, 1}, {-1, 0}, {1, 0}}) {
            chev(canvas, v[0], v[1], wh(.8f), 1.6f);
        }
    }

    private void drawHisenseBase(Canvas canvas) {
        float[][] quads = {
                {50f, 95f, 50f, 54f, 88f, 48f},
                {88f, 48f, 277f, 18f, 466f, 48f},
                {466f, 48f, 504f, 54f, 504f, 95f},
                {504f, 95f, 506f, 1000f, 512f, 1750f},
                {512f, 1750f, 512f, 1840f, 510f, 1870f},
                {510f, 1870f, 277f, 1962f, 44f, 1870f},
                {44f, 1870f, 42f, 1840f, 42f, 1750f},
                {42f, 1750f, 48f, 1000f, 50f, 95f}};
        path.reset();
        path.moveTo(sx(quads[0][0]), sy(quads[0][1]));
        for (float[] segment : quads) {
            path.quadTo(sx(segment[2]), sy(segment[3]), sx(segment[4]), sy(segment[5]));
        }
        path.close();
        fillStyle(wh(.045f));
        canvas.drawPath(path, paint);
        strokeStyle(wh(.42f), LW);
        canvas.drawPath(path, paint);
        path.reset();
        for (int i = 0; i <= 40; i++) {
            float t = i / 40f;
            float px = sx(42f + 470f * t);
            float curve = 1f - (2f * t - 1f) * (2f * t - 1f);
            float py = sy(1752f + 58f * curve);
            if (i == 0) path.moveTo(px, py); else path.lineTo(px, py);
        }
        strokeStyle(wh(.30f), 1.4f);
        canvas.drawPath(path, paint);
        filledCircle(canvas, sx(277f), sy(99f), ctrlLen(7f), wh(.35f));

        float xl = 144f;
        float xr = 410f;
        btn(canvas, "power", xl, 170f, 45f, 20f, false);
        btn(canvas, "input", xr, 170f, 45f, 20f, false);
        btn(canvas, "mic", 277f, 237f, 56f, 26f, false);
        btn(canvas, "user", xl, 310f, 45f, 21f, false);
        btn(canvas, "gear", xr, 310f, 45f, 21f, false);
        btn(canvas, "back", xl, 760f, 45f, 20f, true);
        btn(canvas, "tv", xr, 760f, 45f, 21f, false);
        btn(canvas, "home", 277f, 831f, 46f, 20f, false);
        float[][] volCh = {{92f, 188f}, {366f, 462f}};
        String[] volChText = {"VOL", "CH"};
        for (int i = 0; i < volCh.length; i++) {
            boolean on = i == 1;
            float al = on ? ON : OFF;
            float xm = (volCh[i][0] + volCh[i][1]) / 2f;
            box(canvas, volCh[i][0], 850f, volCh[i][1], 1115f, 48f,
                    wh(al), wh(on ? .05f : .025f), LW);
            word(canvas, xm, 982f, volChText[i], 13f, wh(al + .08f), medium);
            icon(canvas, "up", xm, 882f, 14f, wh(al));
            icon(canvas, "down", xm, 1084f, 14f, wh(al));
        }
        btn(canvas, "mute", 277f, 1020f, 47f, 21f, false);
        float[][] playRow = {{86f, 1119f, 192f, 1197f}, {222f, 1119f, 332f, 1197f},
                {362f, 1119f, 468f, 1197f}};
        String[] playRowKinds = {"menu", "play", "123"};
        for (int i = 0; i < playRow.length; i++) {
            boolean on = i == 1;
            float al = on ? ON : OFF;
            float[] b = playRow[i];
            box(canvas, b[0], b[1], b[2], b[3], 14f, wh(al), wh(on ? .05f : .025f), LW);
            float xm = (b[0] + b[2]) / 2f;
            float ym = (b[1] + b[3]) / 2f;
            if ("123".equals(playRowKinds[i])) {
                word(canvas, xm, ym, "123", 11f, wh(al + .08f), medium);
            } else {
                icon(canvas, playRowKinds[i], xm, ym, 18f, wh(al + .08f));
            }
        }
        String[][] apps = {{"NETFLIX", "prime video"}, {"YouTube", "Disney+"},
                {"grid", "folder"}};
        for (int i = 0; i < apps.length; i++) {
            float y0 = 1218f + 99f * i;
            float[][] cols = {{80f, 263f}, {291f, 474f}};
            for (int j = 0; j < cols.length; j++) {
                box(canvas, cols[j][0], y0, cols[j][1], y0 + 80f, 20f,
                        wh(OFF), wh(.025f), LW);
                String t = apps[i][j];
                float xm = (cols[j][0] + cols[j][1]) / 2f;
                if ("grid".equals(t) || "folder".equals(t)) {
                    icon(canvas, t, xm, y0 + 40f, 20f, wh(OFF + .08f));
                } else {
                    word(canvas, xm, y0 + 40f, t, 11f, wh(OFF + .10f), medium);
                }
            }
        }
        word(canvas, 277f, 1672f, "Hisense", 15f, wh(.45f), bold);
    }

    private void wedge(Canvas canvas, float start, float sweep) {
        float cx = sx(ox);
        float cy = sy(oy);
        float outer = ctrlLen(ringR);
        float inner = ctrlLen(okR) + len(LW);
        double startRad = Math.toRadians(start);
        double endRad = Math.toRadians(start + sweep);
        path.reset();
        rect.set(cx - outer, cy - outer, cx + outer, cy + outer);
        path.moveTo(cx + outer * (float) Math.cos(startRad),
                cy + outer * (float) Math.sin(startRad));
        path.arcTo(rect, start, sweep, false);
        path.lineTo(cx + inner * (float) Math.cos(endRad),
                cy + inner * (float) Math.sin(endRad));
        rect.set(cx - inner, cy - inner, cx + inner, cy + inner);
        path.arcTo(rect, start + sweep, -sweep, false);
        path.close();
        fillStyle(cyanAlpha(110f / 255f));
        canvas.drawPath(path, paint);
        float middle = outer - len(2.6f) / 2f;
        rect.set(cx - middle, cy - middle, cx + middle, cy + middle);
        strokeStyle(CYAN, 2.6f);
        canvas.drawArc(rect, start, sweep, false, paint);
    }

    private void drawLit(Canvas canvas) {
        if (learning) {
            int soft = cyanAlpha(215f / 255f);
            circ(canvas, ox, oy, ringR, soft, cyanAlpha(28f / 255f), LW);
            circ(canvas, ox, oy, okR, soft, argb(1f, 6, 10, 15), LW);
            for (int[] v : new int[][] {{0, -1}, {0, 1}, {-1, 0}, {1, 0}}) {
                chev(canvas, v[0], v[1], soft, 1.6f);
            }
            if (hisense) {
                word(canvas, ox, oy, "OK", 15f, soft, medium);
                box(canvas, 366f, 850f, 462f, 1115f, 48f, soft,
                        cyanAlpha(28f / 255f), LW);
                box(canvas, 222f, 1119f, 332f, 1197f, 14f, soft,
                        cyanAlpha(28f / 255f), LW);
            }
            return;
        }
        switch (RemoteControlLabels.litFor(focused)) {
            case LEFT_WEDGE:
                wedge(canvas, 135f, 90f);
                chev(canvas, -1, 0, WHITE, 2f);
                break;
            case RIGHT_WEDGE:
                wedge(canvas, -45f, 90f);
                chev(canvas, 1, 0, WHITE, 2f);
                break;
            case UP_DOWN_WEDGES:
                wedge(canvas, 225f, 90f);
                wedge(canvas, 45f, 90f);
                chev(canvas, 0, -1, WHITE, 2f);
                chev(canvas, 0, 1, WHITE, 2f);
                break;
            case OK_CIRCLE:
                circ(canvas, ox, oy, okR, CYAN, cyanAlpha(120f / 255f), 2.4f);
                if (hisense) word(canvas, ox, oy, "OK", 15f, WHITE, medium);
                break;
            case CHANNEL_BOX:
                if (hisense) {
                    box(canvas, 366f, 850f, 462f, 1115f, 48f, CYAN,
                            cyanAlpha(110f / 255f), 2.6f);
                    word(canvas, 414f, 982f, "CH", 13f, WHITE, medium);
                    icon(canvas, "up", 414f, 882f, 14f, WHITE);
                    icon(canvas, "down", 414f, 1084f, 14f, WHITE);
                }
                break;
            case PLAY_BOX:
                if (hisense) {
                    box(canvas, 222f, 1119f, 332f, 1197f, 14f, CYAN,
                            cyanAlpha(110f / 255f), 2.6f);
                    icon(canvas, "play", 277f, 1158f, 18f, WHITE);
                }
                break;
            default:
                break;
        }
    }

    private boolean hasLit() {
        if (learning) return true;
        RemoteControlLabels.Lit lit = RemoteControlLabels.litFor(focused);
        if (lit == RemoteControlLabels.Lit.NONE) return false;
        if (!hisense && (lit == RemoteControlLabels.Lit.CHANNEL_BOX
                || lit == RemoteControlLabels.Lit.PLAY_BOX)) return false;
        return true;
    }

    /** Imagen cacheada del control: base, resplandor difuminado y lo encendido. */
    private void ensureRemoteBitmap(float scale) {
        int bw = Math.max(1, Math.round(PW * scale));
        int bh = Math.max(1, Math.round(PH * scale));
        if (remoteBitmap != null && !remoteDirty && bitmapScale == scale
                && bitmapWidth == bw && bitmapHeight == bh && bitmapModel == model
                && bitmapFocused == focused && bitmapLearning == learning) {
            return;
        }
        setupModel(model);
        drawScale = scale;
        drawOffX = -PX * scale;
        drawOffY = -PY * scale;
        replacing = true;
        Bitmap base = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
        drawBase(new Canvas(base));
        Bitmap composite = base;
        if (hasLit()) {
            Bitmap lit = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            drawLit(new Canvas(lit));
            Bitmap glow = SoftGlow.of(lit, 9f * scale);
            composite = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(composite);
            canvas.drawBitmap(base, 0f, 0f, bitmapPaint);
            canvas.drawBitmap(glow, 0f, 0f, bitmapPaint);
            canvas.drawBitmap(lit, 0f, 0f, bitmapPaint);
            lit.recycle();
            glow.recycle();
            base.recycle();
        }
        replacing = false;
        if (remoteBitmap != null) remoteBitmap.recycle();
        remoteBitmap = composite;
        bitmapModel = model;
        bitmapFocused = focused;
        bitmapLearning = learning;
        bitmapScale = scale;
        bitmapWidth = bw;
        bitmapHeight = bh;
        remoteDirty = false;
    }

    // ---------------- rótulos ----------------

    private int actionRes(RemoteShortcuts.Action action, boolean lower) {
        RemoteShortcuts.Action value = action == null ? RemoteShortcuts.Action.NONE : action;
        switch (value) {
            case INFO:
                return lower ? R.string.remote_control_action_info_lower
                        : R.string.remote_control_action_info;
            case DETAIL:
                return lower ? R.string.remote_control_action_detail_lower
                        : R.string.remote_control_action_detail;
            case SETTINGS:
                return lower ? R.string.remote_control_action_settings_lower
                        : R.string.remote_control_action_settings;
            case GUIDE:
                return lower ? R.string.remote_control_action_guide_lower
                        : R.string.remote_control_action_guide;
            case SOURCES:
                return lower ? R.string.remote_control_action_sources_lower
                        : R.string.remote_control_action_sources;
            case ZAP:
                return lower ? R.string.remote_control_action_zap_lower
                        : R.string.remote_control_action_zap;
            default:
                return lower ? R.string.remote_control_action_none_lower
                        : R.string.remote_control_action_none;
        }
    }

    private void drawLabels(Canvas canvas) {
        List<RemoteControlLabels.Label> labels = RemoteControlLabels.labels(
                shortcuts, focused, learning, hisense);
        for (RemoteControlLabels.Label label : labels) {
            drawCallout(canvas, label);
        }
    }

    private void drawCallout(Canvas canvas, RemoteControlLabels.Label label) {
        float pointX;
        float pointY;
        float ly;
        int side;
        String title;
        List<String> subs = new ArrayList<>();
        switch (label.callout) {
            case UP_DOWN:
                pointX = sx(ox - ringR * .5f);
                pointY = sy(oy - ringR * .866f);
                side = -1;
                ly = syy(RING_Y - 72f);
                title = "▲ ▼  " + getContext().getString(actionRes(label.action, false));
                break;
            case LEFT:
                pointX = sx(ox - ringR);
                pointY = sy(oy);
                side = -1;
                ly = pointY + len(8f);
                title = "◀  " + getContext().getString(actionRes(label.action, false));
                break;
            case BACK:
                if (hisense) {
                    pointX = sx(144f - 45f);
                    pointY = sy(760f);
                } else {
                    pointX = sx(10.6f - 5.1f);
                    pointY = sy(45f);
                }
                side = -1;
                ly = pointY + len(8f);
                title = getContext().getString(R.string.remote_control_back);
                subs.add(getContext().getString(R.string.remote_control_back_hint));
                break;
            case RIGHT:
                pointX = sx(ox + ringR);
                pointY = sy(oy);
                side = 1;
                ly = pointY + len(8f);
                title = "▶  " + getContext().getString(actionRes(label.action, false));
                break;
            case OK:
                pointX = sx(ox + okR * .707f);
                pointY = sy(oy + okR * .707f);
                side = 1;
                ly = syy(RING_Y + 82f);
                title = getContext().getString(R.string.settings_shortcut_ok) + "  "
                        + getContext().getString(actionRes(label.action, false));
                subs.add(getContext().getString(R.string.remote_control_ok_twice,
                        getContext().getString(actionRes(label.doubleAction, true))));
                subs.add(getContext().getString(R.string.remote_control_ok_hold,
                        getContext().getString(actionRes(label.holdAction, true))));
                break;
            case CHANNEL:
                pointX = sx(462f);
                pointY = sy(982f);
                side = 1;
                ly = pointY + len(8f);
                title = getContext().getString(R.string.remote_control_channel_title);
                subs.add(getContext().getString(actionRes(label.action, false)));
                break;
            case PLAY_PAUSE:
            default:
                pointX = sx(277f);
                pointY = sy(1207f);
                side = 1;
                ly = pointY + len(8f);
                title = getContext().getString(R.string.remote_control_play_pause_title);
                subs.add(getContext().getString(actionRes(label.action, false)));
                break;
        }
        int normalSubs = subs.size();
        if (label.pressButton) {
            subs.add(getContext().getString(rejected
                    ? R.string.remote_control_wrong_button : R.string.remote_control_press_button));
        }

        boolean lineOn = label.titleFocused || label.focusedSub >= 0;
        float ex = side < 0 ? sxx(CX0 - GAP + 24f) : sxx(CX0 + VW + GAP - 24f);
        float lx = side < 0 ? sxx(CX0 - GAP) : sxx(CX0 + VW + GAP);
        float yy = ly - len(8f);
        path.reset();
        path.moveTo(pointX, pointY);
        path.lineTo(ex, yy);
        path.lineTo(lx, yy);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(len(2f));
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.BUTT);
        paint.setColor(lineOn ? argb(235f / 255f, 0x00, 0xB8, 0xD9) : LINE);
        paint.setXfermode(null);
        paint.setShadowLayer(0, 0, 0, 0);
        canvas.drawPath(path, paint);
        filledCircle(canvas, pointX, pointY, len(3f),
                lineOn ? CYAN : argb(1f, 170, 172, 175));

        Typeface titleTypeface = label.titleFocused ? medium : regular;
        int titleColor = label.titleFocused ? YELLOW : WHITE;
        float titleAlpha = label.titleFocused ? 1f : label.muted ? .45f : .86f;
        float titleX = side > 0 ? lx + len(14f)
                : lx - len(14f) - mixedWidth(title, 24f, titleTypeface);
        drawMixed(canvas, titleX, ly, title, 24f, titleTypeface, titleColor, titleAlpha);

        for (int i = 0; i < subs.size(); i++) {
            boolean pressSub = label.pressButton && i == subs.size() - 1 && i >= normalSubs;
            boolean subYellow;
            float subAlpha;
            if (pressSub) {
                subYellow = true;
                subAlpha = .9f;
            } else if (label.focusedSub == i) {
                subYellow = true;
                subAlpha = learning ? .9f : 1f;
            } else if (learning && label.titleFocused) {
                subYellow = true;
                subAlpha = .9f;
            } else {
                subYellow = false;
                subAlpha = .45f;
            }
            float subX = side > 0 ? lx + len(14f)
                    : lx - len(14f) - mixedWidth(subs.get(i), 18f, regular);
            drawMixed(canvas, subX, ly + len(30f + 26f * i), subs.get(i), 18f, regular,
                    subYellow ? YELLOW : WHITE, subAlpha);
        }
    }

    private void drawCaption(Canvas canvas) {
        String caption = learning
                ? getContext().getString(R.string.remote_control_back_to_cancel)
                : modelName != null ? modelName
                        : getContext().getString(model == Model.CHROMECAST
                                ? R.string.remote_control_chromecast_name
                                : R.string.remote_control_hisense_name);
        float width = mixedWidth(caption, 18f, regular);
        drawMixed(canvas, sxx(CXC) - width / 2f, sy(bottom) + len(44f), caption, 18f,
                regular, learning ? YELLOW : WHITE, learning ? .9f : .5f);
    }

    // ---------------- texto con flechas ----------------

    private static boolean isArrow(char c) {
        return c == '▲' || c == '▼' || c == '◀' || c == '▶';
    }

    private static float arrowAdvance(float sizeMockup) {
        int dejavu = Math.max(1, (int) (sizeMockup * .85f));
        return ARROW_ADVANCE_17 * dejavu / 17f;
    }

    private float mixedWidth(String text, float sizeMockup, Typeface typeface) {
        measurePaint.setTypeface(typeface);
        measurePaint.setTextSize(len(sizeMockup));
        float width = 0f;
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            if (isArrow(text.charAt(i))) {
                if (start < i) {
                    width += AppFonts.width(measurePaint, text.substring(start, i));
                }
                width += len(arrowAdvance(sizeMockup));
                start = i + 1;
            }
        }
        if (start < text.length()) {
            width += AppFonts.width(measurePaint, text.substring(start));
        }
        return width;
    }

    private float drawMixed(Canvas canvas, float x, float baseline, String text,
            float sizeMockup, Typeface typeface, int color, float alpha) {
        paint.setStyle(Paint.Style.FILL);
        paint.setTextSize(len(sizeMockup));
        paint.setTypeface(typeface);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setColor(android.graphics.Color.argb(Math.round(alpha * 255f),
                android.graphics.Color.red(color), android.graphics.Color.green(color),
                android.graphics.Color.blue(color)));
        paint.setXfermode(null);
        paint.setShadowLayer(len(10f), 0f, len(1f), Math.round(alpha * 0x73) << 24);
        float cx = x;
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            if (isArrow(text.charAt(i))) {
                if (start < i) {
                    String run = text.substring(start, i);
                    canvas.drawText(run, Math.round(cx), Math.round(baseline), paint);
                    cx += AppFonts.width(paint, run);
                }
                cx = drawArrow(canvas, cx, baseline, text.charAt(i), sizeMockup);
                start = i + 1;
            }
        }
        if (start < text.length()) {
            String run = text.substring(start);
            canvas.drawText(run, Math.round(cx), Math.round(baseline), paint);
            cx += AppFonts.width(paint, run);
        }
        paint.setShadowLayer(0, 0, 0, 0);
        return cx;
    }

    private float drawArrow(Canvas canvas, float x, float baseline, char arrow, float sizeMockup) {
        float ratio = Math.max(1, (int) (sizeMockup * .85f)) / 17f;
        float advance = len(ARROW_ADVANCE_17 * ratio);
        float half = len(ARROW_SIDE_17 * ratio) / 2f;
        float centerX = Math.round(x) + advance / 2f;
        float centerY = Math.round(baseline) + len(ARROW_DESCENT_17 * ratio) - half;
        path.reset();
        path.moveTo(-half, -half);
        path.lineTo(half, 0f);
        path.lineTo(-half, half);
        path.close();
        float degrees = arrow == '▼' ? 90f : arrow == '◀' ? 180f : arrow == '▲' ? 270f : 0f;
        canvas.save();
        canvas.translate(centerX, centerY);
        canvas.rotate(degrees);
        canvas.drawPath(path, paint);
        canvas.restore();
        return x + advance;
    }
}
