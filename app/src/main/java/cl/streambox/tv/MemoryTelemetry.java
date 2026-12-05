package cl.streambox.tv;

import android.app.ActivityManager;
import android.content.Context;
import android.util.Log;

import androidx.media3.common.util.UnstableApi;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * Registro de memoria y de carga de los ejecutores para diagnosticar sesiones largas en la TV.
 * Nunca escribe URLs, tokens ni nombres de canal. Se llama desde un hilo de fondo: leer
 * {@link ActivityManager} o {@link Runtime} en el hilo principal sería trabajo extra por evento.
 * El {@link PlaybackBufferManager.Snapshot} llega ya calculado desde el hilo principal, porque
 * tocar el {@link androidx.media3.exoplayer.ExoPlayer} desde otro hilo lanza excepción.
 */
@UnstableApi
final class MemoryTelemetry {
    static final String TAG = "VibeM3U-Memory";

    private MemoryTelemetry() {}

    static void log(
            Context context,
            String source,
            ExecutorService playbackExecutor,
            PlaybackBufferManager.Snapshot snapshot
    ) {
        int activeThreads = -1;
        int queuedTasks = -1;
        if (playbackExecutor instanceof ThreadPoolExecutor) {
            ThreadPoolExecutor pool = (ThreadPoolExecutor) playbackExecutor;
            activeThreads = pool.getActiveCount();
            queuedTasks = pool.getQueue().size();
        }

        long availMem = -1L;
        boolean lowMemory = false;
        ActivityManager activityManager = context == null ? null
                : (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (activityManager != null) {
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
            activityManager.getMemoryInfo(info);
            availMem = info.availMem;
            lowMemory = info.lowMemory;
        }

        Runtime runtime = Runtime.getRuntime();
        Log.i(TAG, format(source, activeThreads, queuedTasks, Thread.activeCount(), availMem,
                lowMemory, runtime.totalMemory() - runtime.freeMemory(), runtime.maxMemory(),
                snapshot));
    }

    static String format(
            String source,
            int activeThreads,
            int queuedTasks,
            int liveThreads,
            long availMem,
            boolean lowMemory,
            long heapUsed,
            long heapMax,
            PlaybackBufferManager.Snapshot snapshot
    ) {
        StringBuilder line = new StringBuilder(160);
        line.append("source=").append(source)
                .append(" playbackActive=").append(activeThreads)
                .append(" playbackQueued=").append(queuedTasks)
                .append(" liveThreads=").append(liveThreads)
                .append(" availMem=").append(availMem)
                .append(" lowMemory=").append(lowMemory)
                .append(" heapUsed=").append(heapUsed)
                .append(" heapMax=").append(heapMax);
        if (snapshot != null) {
            line.append(" bufferedMs=").append(snapshot.bufferedDurationMs)
                    .append(" allocatedBytes=").append(snapshot.allocatedBytes)
                    .append(" targetBytes=").append(snapshot.targetBytes);
        }
        return line.toString();
    }
}
