package cl.streambox.tv;

import static org.junit.Assert.assertEquals;

import androidx.media3.common.util.UnstableApi;

import org.junit.Test;

@UnstableApi
public class MemoryTelemetryTest {
    @Test
    public void formatIncludesBufferValuesWhenSnapshotExists() {
        PlaybackBufferManager.Snapshot snapshot =
                new PlaybackBufferManager.Snapshot(1_500L, 2_048L, 4_096L, 8_192L, 16_384L);

        String line = MemoryTelemetry.format(
                "open", 2, 3, 4, 500L, false, 100L, 200L, snapshot);

        assertEquals("source=open playbackActive=2 playbackQueued=3 liveThreads=4"
                + " availMem=500 lowMemory=false heapUsed=100 heapMax=200"
                + " bufferedMs=1500 allocatedBytes=2048 targetBytes=4096", line);
    }

    @Test
    public void formatOmitsBufferValuesWithoutSnapshot() {
        String line = MemoryTelemetry.format(
                "periodic", 0, 0, 1, -1L, true, 10L, 20L, null);

        assertEquals("source=periodic playbackActive=0 playbackQueued=0 liveThreads=1"
                + " availMem=-1 lowMemory=true heapUsed=10 heapMax=20", line);
    }
}
