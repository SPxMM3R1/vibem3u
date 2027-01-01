package cl.streambox.tv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Un regreso al primer plano reintenta la consulta de APK con tope de 60 s. */
public final class UpdateRecheckPolicyTest {
    private static final long MIN = 60_000L;

    @Test
    public void firstCheckAndFailedCheckAlwaysRetry() {
        assertTrue(UpdateRecheckPolicy.shouldRecheck(-1L, false, 10_000L, MIN));
        assertTrue(UpdateRecheckPolicy.shouldRecheck(10_000L, true, 10_100L, MIN));
    }

    @Test
    public void successfulChecksRespectCooldown() {
        assertFalse(UpdateRecheckPolicy.shouldRecheck(10_000L, false, 69_999L, MIN));
        assertTrue(UpdateRecheckPolicy.shouldRecheck(10_000L, false, 70_000L, MIN));
        assertTrue(UpdateRecheckPolicy.shouldRecheck(10_000L, false, 200_000L, MIN));
    }
}
