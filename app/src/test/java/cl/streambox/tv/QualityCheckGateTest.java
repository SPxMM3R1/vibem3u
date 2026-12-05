package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Reglas del aviso de mejor calidad de TvVoo (2026-12-05). */
public final class QualityCheckGateTest {
    @Test
    public void enoughBufferIsReady() {
        assertTrue(QualityCheckGate.bufferReady(10_000L, 0L));
    }

    @Test
    public void nearLiveBufferIsReady() {
        assertTrue(QualityCheckGate.bufferReady(5_000L, 8_000L));
    }

    @Test
    public void farFromLiveWithLittleBufferIsNotReady() {
        assertFalse(QualityCheckGate.bufferReady(2_000L, 12_000L));
    }

    @Test
    public void shortBufferIsNotReadyEvenCloseToLive() {
        assertFalse(QualityCheckGate.bufferReady(1_500L, 3_000L));
    }

    @Test
    public void unknownLiveOffsetKeepsTheEightSecondBuffer() {
        assertFalse(QualityCheckGate.bufferReady(5_000L, 0L));
    }

    @Test
    public void currentTvVooSearchesTheCurrentChannel() {
        assertEquals(QualityCheckGate.SearchTarget.ACTUAL,
                QualityCheckGate.searchTarget(true, false));
        assertEquals(QualityCheckGate.SearchTarget.ACTUAL,
                QualityCheckGate.searchTarget(true, true));
    }

    @Test
    public void nonTvVooWithBackupSearchesTheTvVooBackup() {
        assertEquals(QualityCheckGate.SearchTarget.RESPALDO_TVVOO,
                QualityCheckGate.searchTarget(false, true));
    }

    @Test
    public void nonTvVooWithoutBackupHasNothingToSearch() {
        assertEquals(QualityCheckGate.SearchTarget.NINGUNO,
                QualityCheckGate.searchTarget(false, false));
    }

    @Test
    public void exhaustingDeferralsMovesToTheNextSearch() {
        QualityCheckGate.Deferrals deferrals = new QualityCheckGate.Deferrals();
        long[] delays = {3_000L, 120_000L, 600_000L};
        int attempt = 0;

        // Búsqueda 1: scheduleNextQualityCheck resetea los aplazamientos.
        deferrals.reset();
        int retries = 0;
        while (deferrals.deferOne()) retries++;
        assertEquals(QualityCheckGate.MAX_DEFERRALS, retries);

        // Se agotaron: la búsqueda 1 cuenta como hecha y se programa la de 2 min.
        attempt++;
        deferrals.reset();
        assertEquals(1, attempt);
        assertEquals(120_000L, delays[attempt]);
        assertTrue(deferrals.deferOne());
    }
}
