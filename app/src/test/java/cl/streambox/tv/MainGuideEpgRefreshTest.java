package cl.streambox.tv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Refresco de la EPG al abrir la Guía (MainGuide): si la TV quedó encendida todo el día, la guía
 * en memoria se revalida sola; un chequeo sin cambios o un fallo no la repiten en bucle.
 */
public final class MainGuideEpgRefreshTest {
    private static final long MINUTE = 60_000L;

    @Test
    public void refreshesStaleGuideDataAndWaitsBeforeRetrying() {
        long now = 1_000_000_000L;

        // Recién aplicada: fresca.
        assertFalse(MainGuide.shouldRefreshGuideEpg(now, now - MINUTE, 0L, 0L));
        // Cinco minutos ya cuentan como vieja.
        assertTrue(MainGuide.shouldRefreshGuideEpg(now, now - 5 * MINUTE, 0L, 0L));
        // Un chequeo correcto sin cambios también la deja fresca.
        assertFalse(MainGuide.shouldRefreshGuideEpg(now, now - 90 * MINUTE, now - MINUTE, 0L));
        // Tras un intento reciente (falló o no cambió), espera GUIDE_EPG_RETRY_MS.
        assertFalse(MainGuide.shouldRefreshGuideEpg(now, now - 90 * MINUTE, 0L, now - MINUTE));
        assertTrue(MainGuide.shouldRefreshGuideEpg(now, now - 90 * MINUTE, 0L, now - 5 * MINUTE));
        // Sin EPG aplicada: pide si nunca se intentó; espera si el intento es reciente.
        assertTrue(MainGuide.shouldRefreshGuideEpg(now, 0L, 0L, 0L));
        assertFalse(MainGuide.shouldRefreshGuideEpg(now, 0L, 0L, now - MINUTE));
        // Un reloj atrasado respecto de la última aplicación no dispara nada.
        assertFalse(MainGuide.shouldRefreshGuideEpg(now, now + MINUTE, 0L, 0L));
    }
}
