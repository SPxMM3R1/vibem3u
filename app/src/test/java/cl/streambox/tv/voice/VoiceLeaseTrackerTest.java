package cl.streambox.tv.voice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.Test;

public final class VoiceLeaseTrackerTest {
    @Test
    public void explicitLeasesKeepTheModelAliveUntilTheLastOneCloses() {
        VoiceLeaseTracker tracker = new VoiceLeaseTracker();
        long first = tracker.acquire();
        long second = tracker.acquire();

        assertNotEquals(0L, first);
        assertNotEquals(first, second);
        assertEquals(2, tracker.activeCount());

        assertTrue(tracker.release(first));
        assertTrue(tracker.hasActive());
        assertEquals(1, tracker.activeCount());
        assertFalse(tracker.owns(first));

        assertTrue(tracker.release(second));
        assertFalse(tracker.hasActive());
        assertEquals(0, tracker.activeCount());
    }

    @Test
    public void aLateLegacyReleaseOnlyConsumesTheOldestLegacyLease() {
        VoiceLeaseTracker tracker = new VoiceLeaseTracker();
        long oldSession = tracker.acquireLegacy();
        long newSession = tracker.acquireLegacy();
        long explicit = tracker.acquire();

        assertEquals(oldSession, tracker.releaseOldestLegacy());
        assertTrue(tracker.hasActive());
        assertEquals(2, tracker.activeCount());
        assertTrue(tracker.owns(newSession));
        assertTrue(tracker.owns(explicit));

        assertEquals(newSession, tracker.releaseOldestLegacy());
        assertEquals(0L, tracker.releaseOldestLegacy());
        assertTrue(tracker.owns(explicit));
    }

    @Test
    public void legacyReleaseDoesNotConsumeExplicitLeases() {
        VoiceLeaseTracker tracker = new VoiceLeaseTracker();
        long explicit = tracker.acquire();

        assertEquals(0L, tracker.releaseOldestLegacy());

        assertTrue(tracker.hasActive());
        assertTrue(tracker.owns(explicit));
    }

    @Test
    public void releasingUnknownOrRepeatedTokensIsHarmless() {
        VoiceLeaseTracker tracker = new VoiceLeaseTracker();
        long first = tracker.acquire();
        long second = tracker.acquire();

        assertFalse(tracker.release(999_999L));
        assertTrue(tracker.release(first));
        assertFalse(tracker.release(first));
        assertEquals(1, tracker.activeCount());
        assertTrue(tracker.owns(second));
    }

    @Test
    public void releaseAllClearsLegacyAndExplicitLeases() {
        VoiceLeaseTracker tracker = new VoiceLeaseTracker();
        tracker.acquireLegacy();
        tracker.acquire();
        tracker.acquireLegacy();

        assertEquals(3, tracker.releaseAll());
        assertEquals(0, tracker.activeCount());
        assertEquals(0, tracker.legacyCount());
        assertEquals(0L, tracker.releaseOldestLegacy());
    }

    @Test
    public void concurrentAcquireAndReleaseEndsWithoutActiveLeases() throws Exception {
        VoiceLeaseTracker tracker = new VoiceLeaseTracker();
        List<Thread> threads = new ArrayList<>();
        CountDownLatch start = new CountDownLatch(1);
        for (int index = 0; index < 8; index++) {
            Thread thread = new Thread(() -> {
                try {
                    start.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                }
                for (int round = 0; round < 200; round++) {
                    tracker.acquireLegacy();
                    long explicit = tracker.acquire();
                    tracker.release(explicit);
                    tracker.releaseOldestLegacy();
                }
            }, "lease-test-" + index);
            threads.add(thread);
            thread.start();
        }
        start.countDown();
        for (Thread thread : threads) thread.join(10_000L);

        assertEquals(0, tracker.activeCount());
        assertFalse(tracker.hasActive());
    }
}
