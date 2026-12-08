package cl.streambox.tv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class ResolutionWatchdogTest {
    @Test
    public void doesNotExpireBeforeTheHardTimeout() {
        assertFalse(ResolutionWatchdog.isHung(1_000L, 25_999L, 25_000L));
        assertTrue(ResolutionWatchdog.isHung(1_000L, 26_000L, 25_000L));
    }

    @Test
    public void ignoresUnsetOrBackwardsClocks() {
        assertFalse(ResolutionWatchdog.isHung(-1L, 60_000L, 25_000L));
        assertFalse(ResolutionWatchdog.isHung(60_000L, 59_999L, 25_000L));
        assertFalse(ResolutionWatchdog.isHung(1_000L, 60_000L, 0L));
    }

    @Test
    public void evictsOnlyAfterEnoughBackgroundTime() {
        assertFalse(ResolutionWatchdog.shouldEvictAfterBackground(1_000L, 30_999L, 30_000L));
        assertTrue(ResolutionWatchdog.shouldEvictAfterBackground(1_000L, 31_000L, 30_000L));
    }

    @Test
    public void evictDecisionIgnoresUnsetOrBackwardsClocks() {
        assertFalse(ResolutionWatchdog.shouldEvictAfterBackground(-1L, 60_000L, 30_000L));
        assertFalse(ResolutionWatchdog.shouldEvictAfterBackground(60_000L, 59_999L, 30_000L));
        assertFalse(ResolutionWatchdog.shouldEvictAfterBackground(1_000L, 60_000L, 0L));
    }
}
