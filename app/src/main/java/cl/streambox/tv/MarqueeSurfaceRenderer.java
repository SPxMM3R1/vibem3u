package cl.streambox.tv;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Shader;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextDirectionHeuristics;
import android.text.TextPaint;
import android.view.Choreographer;
import android.view.Surface;

/** Owns only a title-sized Surface; never reads or mutates an Android View on its worker. */
final class MarqueeSurfaceRenderer implements Choreographer.FrameCallback, AutoCloseable {
    private static final int MAX_CACHED_WIDTH_PX = 4096;
    private static final int MAX_CACHED_HEIGHT_PX = 256;

    interface Listener {
        void onFirstFrame(MarqueeSurfaceRenderer source);
        void onFailure(MarqueeSurfaceRenderer source);
    }

    static final class Spec {
        final String text;
        final TextPaint paint;
        final int width;
        final int height;
        final int titleWidth;
        final int baseline;
        final boolean includeFontPadding;
        final int cycleWidth;
        final float speedPxPerSecond;

        Spec(String text, TextPaint paint, int width, int height, int titleWidth, int baseline,
                boolean includeFontPadding, int gapPx, float speedPxPerSecond) {
            this.text = text;
            this.paint = paint;
            this.width = width;
            this.height = height;
            this.titleWidth = titleWidth;
            this.baseline = baseline;
            this.includeFontPadding = includeFontPadding;
            this.cycleWidth = titleWidth + gapPx;
            this.speedPxPerSecond = speedPxPerSecond;
        }
    }

    /** Margen para que la pantalla ya haya quitado el texto fijo. */
    private static final long HIDE_STATIC_MS = 100L;

    private final Object surfaceLock = new Object();
    private final Surface surface; // Borrowed from SurfaceView: do not release it ourselves.
    private final Spec spec;
    private final Listener listener;
    // Prioridad de pantalla: con el decodificador ocupado, un hilo normal pierde cuadros y el
    // título avanza a saltos.
    private final HandlerThread thread = new HandlerThread("VibeM3U-Marquee",
            Process.THREAD_PRIORITY_DISPLAY);
    private final Handler handler;
    /** Máscara de los bordes: el texto aparece y desaparece difuminado, sin corte en seco. */
    private final Paint fadePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private volatile boolean closed;

    // All the following state belongs exclusively to the drawing thread.
    private Choreographer choreographer;
    private StaticLayout layout;
    private Bitmap cachedTitle;
    /** Título más su separación, repetido en horizontal: una sola pasada por cuadro. */
    private final Paint titlePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private float textTop;
    private long startFrameTimeNs = -1L;
    private boolean firstFrameSubmitted;
    private boolean moving;

    MarqueeSurfaceRenderer(Surface surface, Spec spec, Listener listener) {
        this.surface = surface;
        this.spec = spec;
        this.listener = listener;
        thread.start();
        handler = new Handler(thread.getLooper());
        handler.post(this::prepare);
    }

    /**
     * El texto fijo ya se ocultó: recién ahora se mueve. Hasta entonces los dos calzan en el
     * mismo lugar; si no, con la app ocupada (arranque) el título se ve doble y corrido.
     */
    void startMoving() {
        handler.postDelayed(() -> moving = true, HIDE_STATIC_MS);
    }

    private void prepare() {
        if (closed) return;
        try {
            layout = StaticLayout.Builder.obtain(spec.text, 0, spec.text.length(), spec.paint,
                            spec.titleWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
                    .setIncludePad(spec.includeFontPadding)
                    .setMaxLines(1)
                    .build();
            textTop = spec.baseline - layout.getLineBaseline(0);
            float fade = Math.min(spec.width * 0.12f, spec.height * 0.6f) / Math.max(1f, spec.width);
            fadePaint.setShader(new android.graphics.LinearGradient(0f, 0f, spec.width, 0f,
                    new int[] {0x00000000, 0xFF000000, 0xFF000000, 0x00000000},
                    new float[] {0f, fade, 1f - fade, 1f}, android.graphics.Shader.TileMode.CLAMP));
            fadePaint.setXfermode(new android.graphics.PorterDuffXfermode(PorterDuff.Mode.DST_IN));
            // Most titles fit this small cache. Unusually long titles use the prepared layout
            // directly on this worker instead of allocating an oversized GPU texture.
            if (spec.cycleWidth <= MAX_CACHED_WIDTH_PX && spec.height <= MAX_CACHED_HEIGHT_PX) {
                cachedTitle = Bitmap.createBitmap(spec.cycleWidth, spec.height, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(cachedTitle);
                canvas.translate(0f, textTop);
                layout.draw(canvas);
                titlePaint.setShader(new BitmapShader(cachedTitle, Shader.TileMode.REPEAT,
                        Shader.TileMode.CLAMP));
            }
            if (closed) return;
            // This is the drawing thread's Choreographer, not the Activity's. At most one frame
            // is pending, synchronized to display VSYNC; there is no timer/sleep/busy loop.
            choreographer = Choreographer.getInstance();
            choreographer.postFrameCallback(this);
        } catch (RuntimeException failure) {
            fail();
        }
    }

    @Override public void doFrame(long frameTimeNanos) {
        if (closed) return;
        boolean submitted = false;
        try {
            synchronized (surfaceLock) {
                if (closed || !surface.isValid()) return;
                if (moving && startFrameTimeNs < 0L) startFrameTimeNs = frameTimeNanos;
                float offset = startFrameTimeNs < 0L ? 0f
                        : MarqueeMotion.offset(frameTimeNanos - startFrameTimeNs,
                                spec.cycleWidth, spec.speedPxPerSecond);
                Canvas canvas = surface.lockHardwareCanvas(); // Available on the API 29 floor.
                try {
                    // Hardware buffers are not preserved between frames. Clear the complete
                    // small surface, not the Activity/video, including after a surface resize.
                    canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR);
                    canvas.clipRect(0, 0, spec.width, spec.height);
                    // Sin capa intermedia: esta Surface solo contiene el título, así que la
                    // máscara DST_IN de los bordes se aplica directo sobre ella.
                    drawTitle(canvas, offset);
                    canvas.drawRect(0f, 0f, spec.width, spec.height, fadePaint);
                } finally {
                    surface.unlockCanvasAndPost(canvas);
                }
                submitted = true;
            }
        } catch (RuntimeException failure) {
            fail();
            return;
        }
        if (closed) return;
        if (submitted && !firstFrameSubmitted) {
            firstFrameSubmitted = true;
            listener.onFirstFrame(this); // One notification, not one per frame.
        }
        choreographer.postFrameCallback(this);
    }

    private void drawTitle(Canvas canvas, float offset) {
        if (cachedTitle != null) {
            int saveCount = canvas.save();
            canvas.translate(-offset, 0f);
            canvas.drawRect(offset, 0f, offset + spec.width, spec.height, titlePaint);
            canvas.restoreToCount(saveCount);
        } else {
            drawCopy(canvas, -offset);
            drawCopy(canvas, spec.cycleWidth - offset);
        }
    }

    /** Títulos demasiado largos para el caché: se dibuja el layout preparado. */
    private void drawCopy(Canvas canvas, float left) {
        int saveCount = canvas.save();
        canvas.translate(left, textTop);
        layout.draw(canvas);
        canvas.restoreToCount(saveCount);
    }

    private void fail() {
        if (closed) return;
        listener.onFailure(this);
        close();
    }

    @Override public void close() {
        synchronized (surfaceLock) {
            if (closed) return;
            // Excludes any in-flight lock/draw/post before surfaceDestroyed returns. There is
            // no waiting for a worker callback that could itself need the main thread.
            closed = true;
        }
        handler.post(() -> {
            if (choreographer != null) choreographer.removeFrameCallback(this);
            titlePaint.setShader(null);
            cachedTitle = null;
            layout = null;
            // Let render buffers release their bitmap references naturally, not recycle()
            // while a submitted hardware frame may still be using the texture.
        });
        thread.quitSafely();
    }
}
