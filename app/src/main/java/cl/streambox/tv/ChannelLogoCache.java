package cl.streambox.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.PaintFlagsDrawFilter;
import android.graphics.PorterDuff;
import android.graphics.RectF;
import android.util.LruCache;

import com.caverock.androidsvg.PreserveAspectRatio;
import com.caverock.androidsvg.SVG;
import com.caverock.androidsvg.SVGParseException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public final class ChannelLogoCache {
    private static final int MAX_LOGO_BYTES = 2 * 1024 * 1024;
    /** Tope de espera de una descarga/render compartido (issue #109); el total va en #112. */
    private static final long AWAIT_TIMEOUT_MS = 25_000L;
    // 0.6.45: con 96 archivos el caché no alcanzaba para los ~166 logos de las listas
    // (y cada logo se guarda dibujado en dos tamaños, guía y OSD): se borraban y se volvían
    // a descargar al recorrer la guía. 1.024 cubre Lista 1 + Lista 2 con margen; los logos
    // publicados pesan ~2 MB en total desde la optimización de Lista M3U (2026-10-31).
    private static final int MAX_DISK_FILES = 1024;
    private static final long MAX_DISK_BYTES = 48L * 1024L * 1024L;
    private static final long MAX_RENDER_DISK_BYTES = 64L * 1024L * 1024L;
    private static final int MAX_RENDERED_LOGO_BYTES = 4 * 1024 * 1024;
    private static final int DECODE_OVERSAMPLE = 4;
    private static final int MAX_RENDER_EDGE_PX = 4096;
    private static final int ALPHA_TRIM_THRESHOLD = 2;
    private static final int DEFAULT_SVG_SIZE_PX = 512;
    private static final String USER_AGENT = AppUserAgent.VALUE;

    private final LruCache<String, Bitmap> memoryCache;
    private final HttpResourceCache resourceCache;
    private final HttpResourceCache renderedCache;
    private final ConcurrentMap<String, FutureTask<Bitmap>> fetchInFlight =
            new ConcurrentHashMap<>();
    private final ConcurrentMap<String, FutureTask<RefreshResult>> refreshInFlight =
            new ConcurrentHashMap<>();

    public static final class CacheLoad {
        private final Bitmap bitmap;
        private final boolean fromCache;

        CacheLoad(Bitmap bitmap, boolean fromCache) {
            this.bitmap = bitmap;
            this.fromCache = fromCache;
        }

        public Bitmap getBitmap() {
            return bitmap;
        }

        public boolean isFromCache() {
            return fromCache;
        }
    }

    public static final class RefreshResult {
        private final Bitmap bitmap;
        private final boolean changed;

        RefreshResult(Bitmap bitmap, boolean changed) {
            this.bitmap = bitmap;
            this.changed = changed;
        }

        public Bitmap getBitmap() {
            return bitmap;
        }

        public boolean isChanged() {
            return changed;
        }
    }

    public ChannelLogoCache(Context context) {
        int availableKb = (int) Math.min(Integer.MAX_VALUE, Runtime.getRuntime().maxMemory() / 1024L);
        int memoryCacheKb = Math.max(4 * 1024, Math.min(16 * 1024, availableKb / 16));
        memoryCache = new LruCache<>(memoryCacheKb) {
            @Override
            protected int sizeOf(String key, Bitmap bitmap) {
                return Math.max(1, bitmap.getByteCount() / 1024);
            }
        };
        resourceCache = new HttpResourceCache(
                context,
                "channel_logos",
                MAX_DISK_FILES,
                MAX_DISK_BYTES
        );
        renderedCache = new HttpResourceCache(
                context,
                // Subir la versión cada vez que cambie cómo se decodifica o recorta un logo: si
                // no, una TV con la versión anterior sigue mostrando los dibujos guardados.
                "channel_logo_renders_v4",
                MAX_DISK_FILES,
                MAX_RENDER_DISK_BYTES,
                false
        );
    }

    /** Drops decoded logos held only for the current app session. */
    public synchronized void clearMemory() {
        memoryCache.evictAll();
    }

    /**
     * Ends the current logo-loading session. This is stronger than
     * {@link #clearMemory()}: explicit app exit must also cancel any
     * single-flight network/decode operation that could retain a task,
     * bitmap or response until the executor is collected.
     */
    public synchronized void clearSession() {
        for (FutureTask<Bitmap> task : fetchInFlight.values()) {
            task.cancel(true);
        }
        for (FutureTask<RefreshResult> task : refreshInFlight.values()) {
            task.cancel(true);
        }
        fetchInFlight.clear();
        refreshInFlight.clear();
        memoryCache.evictAll();
    }

    public Bitmap load(URI logoUri) throws IOException {
        return load(logoUri, 0, 0);
    }

    public Bitmap load(URI logoUri, int targetWidthPx, int targetHeightPx) throws IOException {
        return loadCacheFirst(logoUri, targetWidthPx, targetHeightPx).getBitmap();
    }

    public Bitmap load(
            URI logoUri,
            int targetWidthPx,
            int targetHeightPx,
            boolean revalidate
    ) throws IOException {
        CacheLoad initial = loadCacheFirst(logoUri, targetWidthPx, targetHeightPx);
        if (revalidate && initial.isFromCache()) {
            return refreshIfChanged(logoUri, targetWidthPx, targetHeightPx).getBitmap();
        }
        return initial.getBitmap();
    }

    /**
     * Returns a usable logo immediately from memory or disk. Only a missing
     * logo goes to the network in this method.
     */
    public CacheLoad loadCacheFirst(
            URI logoUri,
            int targetWidthPx,
            int targetHeightPx
    ) throws IOException {
        String url = logoUri.toString();
        String version = cachedRenderVersion(url);
        if (version != null) {
            String memoryKey = displayCacheKey(url, targetWidthPx, targetHeightPx, version);
            Bitmap cachedBitmap = readRenderedBitmap(memoryKey);
            if (cachedBitmap != null) {
                return new CacheLoad(cachedBitmap, true);
            }
        }

        Bitmap downloadedBitmap = fetchAndDecodeSingleFlight(
                url,
                targetWidthPx,
                targetHeightPx
        );
        return new CacheLoad(downloadedBitmap, false);
    }

    /**
     * Revalidates one logo using its own HTTP validators. The caller can show
     * the result of {@link #loadCacheFirst(URI, int, int)} before invoking this
     * method, so a slow or unavailable server never hides the cached logo.
     */
    public RefreshResult refreshIfChanged(
            URI logoUri,
            int targetWidthPx,
            int targetHeightPx
    ) throws IOException {
        String url = logoUri.toString();
        String refreshKey = "refresh:" + requestCacheKey(url, targetWidthPx, targetHeightPx);
        FutureTask<RefreshResult> task = new FutureTask<>(
                () -> refreshIfChangedOnce(url, targetWidthPx, targetHeightPx)
        );
        FutureTask<RefreshResult> active = refreshInFlight.putIfAbsent(refreshKey, task);
        if (active != null) return awaitRefresh(active, false);
        try {
            task.run();
            return awaitRefresh(task, true);
        } finally {
            removeRefreshInFlight(refreshKey, task);
        }
    }

    private RefreshResult refreshIfChangedOnce(
            String url,
            int targetWidthPx,
            int targetHeightPx
    ) throws IOException {
        HttpResourceCache.FetchResult fetched = resourceCache.fetch(
                url,
                MAX_LOGO_BYTES,
                USER_AGENT,
                "image/*,*/*;q=0.8",
                HttpResourceCache.LOGO_CALL_TIMEOUT_MS
        );
        if (!fetched.isChanged()) {
            String version = cachedRenderVersion(url);
            if (version == null) version = renderVersion(fetched.getResource().getEtag(), "");
            String memoryKey = displayCacheKey(url, targetWidthPx, targetHeightPx, version);
            Bitmap current = readRenderedBitmap(memoryKey);
            if (current == null) {
                current = decodeLogo(
                        fetched.getResource().getBytes(),
                        url,
                        targetWidthPx,
                        targetHeightPx
                );
                if (current != null) {
                    memoryCache.put(memoryKey, current);
                    writeRenderedBitmap(memoryKey, current);
                }
            }
            if (current == null) {
                throw new IOException("El logo no tiene un formato de imagen compatible.");
            }
            return new RefreshResult(current, false);
        }

        byte[] bytes = fetched.getResource().getBytes();
        Bitmap refreshedBitmap = decodeLogo(bytes, url, targetWidthPx, targetHeightPx);
        if (refreshedBitmap == null) {
            throw new IOException("El logo no tiene un formato de imagen compatible.");
        }

        resourceCache.commit(url, fetched, bytes);
        String version = cachedRenderVersion(url);
        if (version == null) version = renderVersion(fetched.getResource().getEtag(), "");
        String memoryKey = displayCacheKey(url, targetWidthPx, targetHeightPx, version);
        memoryCache.put(memoryKey, refreshedBitmap);
        writeRenderedBitmap(memoryKey, refreshedBitmap);
        return new RefreshResult(refreshedBitmap, fetched.isChanged());
    }

    /** Returns only local data and never performs a network request. */
    public Bitmap loadCached(URI logoUri, int targetWidthPx, int targetHeightPx) {
        String url = logoUri.toString();
        String version = cachedRenderVersion(url);
        if (version == null) return null;
        String memoryKey = displayCacheKey(url, targetWidthPx, targetHeightPx, version);
        Bitmap renderedBitmap = readRenderedBitmap(memoryKey);
        if (renderedBitmap != null) return renderedBitmap;

        try {
            HttpResourceCache.CachedResource cached = resourceCache.readCached(
                    url,
                    MAX_LOGO_BYTES
            );
            if (cached == null) return null;
            Bitmap diskBitmap = decodeLogo(
                    cached.getBytes(),
                    url,
                    targetWidthPx,
                    targetHeightPx
            );
            if (diskBitmap != null) {
                memoryCache.put(memoryKey, diskBitmap);
                writeRenderedBitmap(memoryKey, diskBitmap);
                return diskBitmap;
            }
        } catch (IOException ignored) {
            // The raw entry is removed below and treated as a miss.
        }
        resourceCache.remove(url);
        return null;
    }

    private Bitmap fetchAndDecodeSingleFlight(
            String url,
            int targetWidthPx,
            int targetHeightPx
    ) throws IOException {
        String fetchKey = requestCacheKey(url, targetWidthPx, targetHeightPx);
        FutureTask<Bitmap> task = new FutureTask<>(
                () -> fetchAndDecode(url, targetWidthPx, targetHeightPx)
        );
        FutureTask<Bitmap> active = fetchInFlight.putIfAbsent(fetchKey, task);
        if (active != null) return awaitBitmap(active, false);
        try {
            task.run();
            return awaitBitmap(task, true);
        } finally {
            removeFetchInFlight(fetchKey, task);
        }
    }

    private static Bitmap awaitBitmap(FutureTask<Bitmap> task, boolean owner) throws IOException {
        try {
            return task.get(AWAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IOException("La carga del logo fue interrumpida.", error);
        } catch (TimeoutException error) {
            if (owner) task.cancel(true);
            throw new IOException("La carga del logo tardó demasiado.", error);
        } catch (CancellationException error) {
            throw new IOException("La carga del logo fue cancelada.", error);
        } catch (ExecutionException error) {
            Throwable cause = error.getCause();
            if (cause instanceof IOException) throw (IOException) cause;
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            if (cause instanceof Error) throw (Error) cause;
            throw new IOException("No se pudo cargar el logo.", cause);
        }
    }

    private static RefreshResult awaitRefresh(FutureTask<RefreshResult> task, boolean owner)
            throws IOException {
        try {
            return task.get(AWAIT_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
            throw new IOException("La actualización del logo fue interrumpida.", error);
        } catch (TimeoutException error) {
            if (owner) task.cancel(true);
            throw new IOException("La actualización del logo tardó demasiado.", error);
        } catch (CancellationException error) {
            throw new IOException("La actualización del logo fue cancelada.", error);
        } catch (ExecutionException error) {
            Throwable cause = error.getCause();
            if (cause instanceof IOException) throw (IOException) cause;
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            if (cause instanceof Error) throw (Error) cause;
            throw new IOException("No se pudo actualizar el logo.", cause);
        }
    }

    private void removeFetchInFlight(String key, FutureTask<Bitmap> task) {
        if (fetchInFlight.get(key) == task) fetchInFlight.remove(key);
    }

    private void removeRefreshInFlight(String key, FutureTask<RefreshResult> task) {
        if (refreshInFlight.get(key) == task) refreshInFlight.remove(key);
    }

    private Bitmap fetchAndDecode(
            String url,
            int targetWidthPx,
            int targetHeightPx
    ) throws IOException {
        HttpResourceCache.FetchResult fetched = resourceCache.fetch(
                url,
                MAX_LOGO_BYTES,
                USER_AGENT,
                "image/*,*/*;q=0.8",
                HttpResourceCache.LOGO_CALL_TIMEOUT_MS
        );
        byte[] bytes = fetched.getResource().getBytes();
        Bitmap downloadedBitmap = decodeLogo(bytes, url, targetWidthPx, targetHeightPx);
        if (downloadedBitmap == null) {
            throw new IOException("El logo no tiene un formato de imagen compatible.");
        }

        resourceCache.commit(url, fetched, bytes);
        String version = cachedRenderVersion(url);
        if (version == null) version = renderVersion(fetched.getResource().getEtag(), "");
        String memoryKey = displayCacheKey(url, targetWidthPx, targetHeightPx, version);
        memoryCache.put(memoryKey, downloadedBitmap);
        writeRenderedBitmap(memoryKey, downloadedBitmap);
        return downloadedBitmap;
    }

    private Bitmap readRenderedBitmap(String memoryKey) {
        Bitmap memoryBitmap = memoryCache.get(memoryKey);
        if (memoryBitmap != null && !memoryBitmap.isRecycled()) {
            return memoryBitmap;
        }
        try {
            HttpResourceCache.CachedResource rendered = renderedCache.readCached(
                    memoryKey,
                    MAX_RENDERED_LOGO_BYTES
            );
            if (rendered == null) return null;
            Bitmap bitmap = BitmapFactory.decodeByteArray(
                    rendered.getBytes(),
                    0,
                    rendered.getBytes().length
            );
            if (bitmap != null) {
                memoryCache.put(memoryKey, bitmap);
                return bitmap;
            }
        } catch (IOException ignored) {
            // A corrupt rendered entry is regenerated from the raw logo.
        }
        renderedCache.remove(memoryKey);
        return null;
    }

    private void writeRenderedBitmap(String memoryKey, Bitmap bitmap) {
        if (bitmap == null || bitmap.isRecycled()) return;
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) return;
            byte[] bytes = output.toByteArray();
            if (bytes.length == 0 || bytes.length > MAX_RENDERED_LOGO_BYTES) return;
            renderedCache.rewriteCached(memoryKey, bytes);
        } catch (IOException ignored) {
            // The raw persistent cache remains available as a fallback.
        }
    }

    private static Bitmap decodeLogo(byte[] bytes, String url, int targetWidthPx, int targetHeightPx)
            throws IOException {
        // Los de familia miden fijo en píxeles del archivo: el destino nunca los achica.
        boolean atFileSize = LogoFit.rasterizesAtFileSize(url);
        if (atFileSize && targetWidthPx > 0 && targetHeightPx > 0) {
            targetWidthPx = Math.max(targetWidthPx, LogoFit.FILE_SIZE_TARGET[0]);
            targetHeightPx = Math.max(targetHeightPx, LogoFit.FILE_SIZE_TARGET[1]);
        }
        if (looksLikeSvg(bytes, url)) {
            // El SVG se rasteriza a ese tamaño y sigue el mismo camino que un PNG
            // (fitRasterToTarget en decodeBitmap).
            return decodeSvg(bytes, targetWidthPx, targetHeightPx, atFileSize);
        }
        return decodeBitmap(bytes, targetWidthPx, targetHeightPx);
    }

    private static Bitmap decodeBitmap(byte[] bytes, int targetWidthPx, int targetHeightPx) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            return null;
        }

        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inPreferredConfig = Bitmap.Config.ARGB_8888;
        options.inDither = true;
        options.inPreferQualityOverSpeed = true;
        options.inScaled = false;
        options.inSampleSize = calculateSampleSize(
                bounds.outWidth,
                bounds.outHeight,
                targetWidthPx,
                targetHeightPx
        );
        Bitmap decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
        return decoded == null ? null : fitRasterToTarget(decoded, targetWidthPx, targetHeightPx);
    }

    private static Bitmap decodeSvg(byte[] bytes, int targetWidthPx, int targetHeightPx)
            throws IOException {
        return decodeSvg(bytes, targetWidthPx, targetHeightPx, false);
    }

    private static Bitmap decodeSvg(byte[] bytes, int targetWidthPx, int targetHeightPx,
            boolean atFileSize) throws IOException {
        try (ByteArrayInputStream input = new ByteArrayInputStream(bytes)) {
            SVG svg = SVG.getFromInputStream(input);
            if (atFileSize) {
                int renderWidth = documentSize(svg, true);
                int renderHeight = documentSize(svg, false);
                Bitmap rendered = Bitmap.createBitmap(
                        renderWidth,
                        renderHeight,
                        Bitmap.Config.ARGB_8888
                );
                Canvas canvas = new Canvas(rendered);
                canvas.drawColor(0, PorterDuff.Mode.CLEAR);
                canvas.setDrawFilter(new PaintFlagsDrawFilter(
                        0,
                        Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG
                ));
                svg.renderToCanvas(canvas, new RectF(0f, 0f, renderWidth, renderHeight));
                return fitRasterToTarget(rendered, targetWidthPx, targetHeightPx);
            }
            int outputWidth = targetWidthPx > 0 ? targetWidthPx : documentSize(svg, true);
            int outputHeight = targetHeightPx > 0 ? targetHeightPx : documentSize(svg, false);
            configureSvgForViewport(svg, outputWidth, outputHeight);

            int renderWidth = targetWidthPx > 0
                    ? oversampledSize(targetWidthPx)
                    : outputWidth;
            int renderHeight = targetHeightPx > 0
                    ? oversampledSize(targetHeightPx)
                    : outputHeight;
            Bitmap rendered = Bitmap.createBitmap(
                    renderWidth,
                    renderHeight,
                    Bitmap.Config.ARGB_8888
            );
            Canvas canvas = new Canvas(rendered);
            canvas.drawColor(0, PorterDuff.Mode.CLEAR);
            canvas.setDrawFilter(new PaintFlagsDrawFilter(
                    0,
                    Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG
            ));
            svg.renderToCanvas(canvas, new RectF(0f, 0f, renderWidth, renderHeight));
            return targetWidthPx > 0
                    ? downsample(rendered, targetWidthPx, targetHeightPx)
                    : rendered;
        } catch (Exception error) {
            throw new IOException("No se pudo renderizar el logo SVG.", error);
        }
    }

    private static void configureSvgForViewport(SVG svg, int targetWidthPx, int targetHeightPx)
            throws SVGParseException {
        RectF viewBox = svg.getDocumentViewBox();
        if (!isValidRect(viewBox)) {
            float documentWidth = svg.getDocumentWidth();
            float documentHeight = svg.getDocumentHeight();
            float aspectRatio = svg.getDocumentAspectRatio();
            if (!isFinitePositive(aspectRatio)) {
                aspectRatio = targetWidthPx > 0 && targetHeightPx > 0
                        ? targetWidthPx / (float) targetHeightPx
                        : 1f;
            }
            if (!isFinitePositive(documentWidth)) {
                documentWidth = isFinitePositive(documentHeight)
                        ? documentHeight * aspectRatio
                        : DEFAULT_SVG_SIZE_PX * aspectRatio;
            }
            if (!isFinitePositive(documentHeight)) {
                documentHeight = documentWidth / aspectRatio;
            }
            svg.setDocumentViewBox(0f, 0f, documentWidth, documentHeight);
        }

        // AndroidSVG only scales a document reliably when its viewBox is present
        // and its root width/height are allowed to follow the render viewport.
        // This also fixes Illustrator/Inkscape SVGs that carry huge pixel sizes.
        svg.setDocumentWidth("100%");
        svg.setDocumentHeight("100%");
        svg.setDocumentPreserveAspectRatio(PreserveAspectRatio.LETTERBOX);
    }

    private static int documentSize(SVG svg, boolean width) {
        float value = width ? svg.getDocumentWidth() : svg.getDocumentHeight();
        if (value <= 0f || Float.isNaN(value) || Float.isInfinite(value)) {
            return DEFAULT_SVG_SIZE_PX;
        }
        return Math.max(1, Math.round(value));
    }

    private static Bitmap fitRasterToTarget(Bitmap source, int targetWidthPx, int targetHeightPx) {
        if (targetWidthPx <= 0 || targetHeightPx <= 0) {
            return source;
        }

        Bitmap content = trimTransparentEdges(source);
        float scale = Math.min(
                1f,
                Math.min(
                        targetWidthPx / (float) content.getWidth(),
                        targetHeightPx / (float) content.getHeight()
                )
        );
        int width = Math.max(1, Math.round(content.getWidth() * scale));
        int height = Math.max(1, Math.round(content.getHeight() * scale));
        Bitmap scaled = downsample(content, width, height);

        Bitmap output = Bitmap.createBitmap(
                targetWidthPx,
                targetHeightPx,
                Bitmap.Config.ARGB_8888
        );
        Canvas canvas = new Canvas(output);
        Paint paint = bitmapPaint();
        int left = (targetWidthPx - scaled.getWidth()) / 2;
        int top = (targetHeightPx - scaled.getHeight()) / 2;
        canvas.drawBitmap(scaled, left, top, paint);

        if (scaled != content && !scaled.isRecycled()) {
            scaled.recycle();
        }
        if (content != source && !content.isRecycled()) {
            content.recycle();
        }
        if (!source.isRecycled()) {
            source.recycle();
        }
        return output;
    }

    private static Bitmap trimTransparentEdges(Bitmap source) {
        int sourceWidth = source.getWidth();
        int sourceHeight = source.getHeight();
        int left = sourceWidth;
        int top = sourceHeight;
        int right = -1;
        int bottom = -1;
        int[] row = new int[sourceWidth];

        for (int y = 0; y < sourceHeight; y++) {
            source.getPixels(row, 0, sourceWidth, 0, y, sourceWidth, 1);
            for (int x = 0; x < sourceWidth; x++) {
                if (((row[x] >>> 24) & 0xff) <= ALPHA_TRIM_THRESHOLD) {
                    continue;
                }
                if (x < left) left = x;
                if (x > right) right = x;
                if (y < top) top = y;
                if (y > bottom) bottom = y;
            }
        }

        if (right < left || bottom < top
                || (left == 0 && top == 0 && right == sourceWidth - 1 && bottom == sourceHeight - 1)) {
            return source;
        }
        return Bitmap.createBitmap(
                source,
                left,
                top,
                right - left + 1,
                bottom - top + 1
        );
    }

    private static Bitmap downsample(Bitmap source, int targetWidthPx, int targetHeightPx) {
        return LogoScaler.toSize(source, targetWidthPx, targetHeightPx);
    }

    private static Paint bitmapPaint() {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        paint.setFilterBitmap(true);
        paint.setDither(true);
        return paint;
    }

    private static int oversampledSize(int size) {
        long value = (long) size * DECODE_OVERSAMPLE;
        return (int) Math.max(1, Math.min(MAX_RENDER_EDGE_PX, value));
    }

    private static boolean isValidRect(RectF value) {
        return value != null
                && isFinitePositive(value.width())
                && isFinitePositive(value.height())
                && Float.isFinite(value.left)
                && Float.isFinite(value.top);
    }

    private static boolean isFinitePositive(float value) {
        return value > 0f && Float.isFinite(value);
    }

    private static int calculateSampleSize(
            int sourceWidth,
            int sourceHeight,
            int targetWidthPx,
            int targetHeightPx
    ) {
        if (targetWidthPx <= 0 || targetHeightPx <= 0) {
            return 1;
        }

        int desiredWidth = Math.max(1, targetWidthPx * DECODE_OVERSAMPLE);
        int desiredHeight = Math.max(1, targetHeightPx * DECODE_OVERSAMPLE);
        int sampleSize = 1;
        while (sourceWidth / (sampleSize * 2) >= desiredWidth
                && sourceHeight / (sampleSize * 2) >= desiredHeight) {
            sampleSize *= 2;
        }
        return sampleSize;
    }

    private static boolean looksLikeSvg(byte[] bytes, String url) {
        String lowerUrl = url.toLowerCase(Locale.ROOT);
        if (lowerUrl.endsWith(".svg") || lowerUrl.contains(".svg?")) {
            return true;
        }
        int length = Math.min(bytes.length, 4096);
        String prefix = new String(bytes, 0, length, StandardCharsets.UTF_8)
                .replace("\uFEFF", "")
                .trim()
                .toLowerCase(Locale.ROOT);
        return prefix.contains("<svg");
    }

    private String cachedRenderVersion(String url) {
        HttpResourceCache.EntryInfo info = resourceCache.entryInfo(url, MAX_LOGO_BYTES);
        return info == null ? null : renderVersion(info.etag, info.sha256);
    }

    /**
     * Versión del archivo crudo que identifica sus renders. Un cambio de ETag o de bytes
     * cambia la clave del render (memoria y disco), así que ningún tamaño puede seguir
     * mostrando el dibujo viejo cuando el archivo se actualizó.
     */
    static String renderVersion(String etag, String sha256) {
        if (!AppStrings.isBlank(etag)) return "e:" + etag;
        if (!AppStrings.isBlank(sha256)) {
            return "h:" + sha256.substring(0, Math.min(12, sha256.length()));
        }
        return "";
    }

    static String displayCacheKey(
            String url,
            int targetWidthPx,
            int targetHeightPx,
            String version
    ) {
        return requestCacheKey(url, targetWidthPx, targetHeightPx) + "@" + version;
    }

    private static String requestCacheKey(String url, int targetWidthPx, int targetHeightPx) {
        return url + "#" + targetWidthPx + "x" + targetHeightPx;
    }
}
