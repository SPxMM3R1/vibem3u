package cl.streambox.tv;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import androidx.media3.common.C;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.HttpDataSource;
import androidx.media3.exoplayer.DefaultLoadControl;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.analytics.AnalyticsListener;
import androidx.media3.exoplayer.source.LoadEventInfo;
import androidx.media3.exoplayer.source.MediaLoadData;
import androidx.media3.exoplayer.upstream.DefaultAllocator;
import java.io.IOException;
import java.util.ArrayDeque;

/** Bounded sample memory and a small, URL-free diagnostic history. Never flushes live samples. */
@UnstableApi
final class PlaybackBufferManager implements AutoCloseable {
    private static final String TAG = "VibeM3U-Buffer";
    private static final int MIN_BUFFER_MS = 50_000;
    private static final int MAX_BUFFER_MS = 50_000;
    private static final int BUFFER_FOR_PLAYBACK_MS = 1_000;
    private static final int BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS = 3_000;
    private static final long MEMORY_LOG_INTERVAL_MS = 60_000L;
    private final DefaultAllocator allocator = new DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayDeque<String> history = new ArrayDeque<>();
    private final int targetBytes;
    private ExoPlayer player;
    private PlaybackStartupMetrics metrics;
    private Runnable memoryLogger;
    private final Runnable sampler = new Runnable() {
        @Override public void run() {
            if (player == null) return;
            record("sample", 0, 0, false);
            handler.postDelayed(this, 5_000L);
        }
    };
    private final Runnable memorySampler = new Runnable() {
        @Override public void run() {
            if (player == null) return;
            // El callback solo envía el registro a un hilo de fondo. Nunca lee memoria aquí.
            if (player.getPlaybackState() != Player.STATE_IDLE && memoryLogger != null) {
                memoryLogger.run();
            }
            handler.postDelayed(this, MEMORY_LOG_INTERVAL_MS);
        }
    };
    private final Player.Listener listener = new Player.Listener() {
        @Override public void onPlaybackStateChanged(int state) {
            record("state", 0, 0, state == Player.STATE_BUFFERING);
        }
        @Override public void onPlayerError(PlaybackException error) {
            record("error", error.errorCode, httpStatus(error), true);
        }
    };
    private final AnalyticsListener loadListener = new AnalyticsListener() {
        @Override public void onLoadError(EventTime time, LoadEventInfo info,
                MediaLoadData data, IOException error, boolean wasCanceled) {
            // A late failure from a previous media period is unrelated to the current buffer.
            if (player == null || !time.timeline.equals(player.getCurrentTimeline())) return;
            record(wasCanceled ? "load_cancelled" : "load_error", 0, httpStatus(error), false);
            if (!history.isEmpty()) Log.i(TAG, history.getLast());
        }
    };

    private static int httpStatus(Throwable cause) {
        for (int depth = 0; cause != null && depth < 12; depth++, cause = cause.getCause()) {
            if (cause instanceof HttpDataSource.InvalidResponseCodeException) {
                return ((HttpDataSource.InvalidResponseCodeException) cause).responseCode;
            }
        }
        return 0;
    }

    PlaybackBufferManager(long maxHeapBytes, boolean lowRamDevice) {
        targetBytes = PlaybackBufferBudget.targetBytes(maxHeapBytes, lowRamDevice);
    }

    DefaultLoadControl loadControl() {
        // Startup 1s / resume 3s. The 50s loading window and byte target are unchanged;
        // neither caps total decoder memory.
        return new DefaultLoadControl.Builder().setAllocator(allocator)
                .setBufferDurationsMs(
                        MIN_BUFFER_MS,
                        MAX_BUFFER_MS,
                        BUFFER_FOR_PLAYBACK_MS,
                        BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS
                )
                .setTargetBufferBytes(targetBytes)
                .setPrioritizeTimeOverSizeThresholds(false)
                .setBackBuffer(0, false).build();
    }

    void attach(ExoPlayer player, PlaybackStartupMetrics metrics) {
        attach(player, metrics, null);
    }

    void attach(ExoPlayer player, PlaybackStartupMetrics metrics, Runnable memoryLogger) {
        this.player = player;
        this.metrics = metrics;
        this.memoryLogger = memoryLogger;
        player.addListener(listener);
        player.addAnalyticsListener(loadListener);
        handler.post(sampler);
        if (memoryLogger != null) handler.postDelayed(memorySampler, MEMORY_LOG_INTERVAL_MS);
    }

    void onMemoryPressure(int level) {
        // trim() drops only unused allocations above the allocator's current target.
        // Do not reset/stop/seek or force GC while a channel is playing.
        allocator.trim();
        record("memory_" + level, 0, 0, true);
    }

    Snapshot snapshot() {
        Runtime runtime = Runtime.getRuntime();
        long heapUsed = runtime.totalMemory() - runtime.freeMemory();
        return new Snapshot(
                player == null ? 0L : player.getTotalBufferedDuration(),
                allocator.getTotalBytesAllocated(),
                targetBytes,
                heapUsed,
                runtime.maxMemory()
        );
    }

    static final class Snapshot {
        static final Snapshot EMPTY = new Snapshot(0L, 0L, 0L, 0L, 0L);

        final long bufferedDurationMs;
        final long allocatedBytes;
        final long targetBytes;
        final long heapUsedBytes;
        final long heapMaxBytes;

        Snapshot(
                long bufferedDurationMs,
                long allocatedBytes,
                long targetBytes,
                long heapUsedBytes,
                long heapMaxBytes
        ) {
            this.bufferedDurationMs = bufferedDurationMs;
            this.allocatedBytes = allocatedBytes;
            this.targetBytes = targetBytes;
            this.heapUsedBytes = heapUsedBytes;
            this.heapMaxBytes = heapMaxBytes;
        }

        int heapPercent() {
            return PlaybackResourceWarningPolicy.percentage(heapUsedBytes, heapMaxBytes);
        }

        int allocatorPercent() {
            return PlaybackResourceWarningPolicy.percentage(allocatedBytes, targetBytes);
        }
    }

    private void record(String event, int error, int http, boolean dump) {
        if (player == null) return;
        Runtime runtime = Runtime.getRuntime();
        String sample = "tMs=" + android.os.SystemClock.elapsedRealtime()
                + " attempt=" + (metrics == null ? -1L : metrics.currentId())
                + " event=" + event + " state=" + player.getPlaybackState()
                + " loading=" + player.isLoading() + " bufferedMs=" + player.getTotalBufferedDuration()
                + " allocatedBytes=" + allocator.getTotalBytesAllocated()
                + " targetBytes=" + targetBytes
                + " heapUsed=" + (runtime.totalMemory() - runtime.freeMemory())
                + " heapMax=" + runtime.maxMemory() + " error=" + error + " http=" + http;
        if (history.size() == 24) history.removeFirst();
        history.addLast(sample);
        if (dump) for (String entry : history) Log.i(TAG, entry);
    }

    @Override public void close() {
        handler.removeCallbacksAndMessages(null);
        if (player != null) {
            player.removeListener(listener);
            player.removeAnalyticsListener(loadListener);
        }
        player = null;
        metrics = null;
        memoryLogger = null;
        history.clear();
        // The player's load control resets its allocator when released.
    }
}
