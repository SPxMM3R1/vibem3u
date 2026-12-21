package cl.streambox.tv;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class OpenDeadlinePolicyTest {
    private static final long LIMIT_MS = 90_000L;

    @Test
    public void expiresAtNinetySecondsWithoutFirstFrame() {
        assertTrue(OpenDeadlinePolicy.isExpired(1_000L, 91_000L, false, false, LIMIT_MS));
        assertTrue(OpenDeadlinePolicy.isExpired(1_000L, 200_000L, false, false, LIMIT_MS));
    }

    @Test
    public void doesNotExpireAtEightyNineSeconds() {
        assertFalse(OpenDeadlinePolicy.isExpired(1_000L, 90_000L, false, false, LIMIT_MS));
        assertFalse(OpenDeadlinePolicy.isExpired(1_000L, 90_999L, false, false, LIMIT_MS));
    }

    @Test
    public void doesNotExpireOncePlaybackStarted() {
        assertFalse(OpenDeadlinePolicy.isExpired(1_000L, 91_000L, true, false, LIMIT_MS));
    }

    @Test
    public void doesNotExpireWhileWaitingForNetwork() {
        assertFalse(OpenDeadlinePolicy.isExpired(1_000L, 91_000L, false, true, LIMIT_MS));
    }

    @Test
    public void doesNotExpireWhenOpenWasNeverStamped() {
        assertFalse(OpenDeadlinePolicy.isExpired(-1L, 91_000L, false, false, LIMIT_MS));
    }
}
