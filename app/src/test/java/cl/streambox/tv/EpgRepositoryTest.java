package cl.streambox.tv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** La revalidación forzada al volver el foco salta la ventana de 5 min, no el ETag. */
public final class EpgRepositoryTest {
    @Test
    public void forcedRevalidationBypassesFreshWindow() {
        assertTrue(EpgRepository.canUseFreshCache(false, true));
        assertFalse(EpgRepository.canUseFreshCache(false, false));
        assertFalse(EpgRepository.canUseFreshCache(true, true));
        assertFalse(EpgRepository.canUseFreshCache(true, false));
    }
}
