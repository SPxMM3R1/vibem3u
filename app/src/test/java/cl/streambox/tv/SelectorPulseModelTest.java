package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class SelectorPulseModelTest {
    @Test
    public void tvvooBarHeightByResolution() {
        // 1080p o más, 18,5 dp.
        assertEquals(18.5f, SelectorPulseModel.tvvooBarHeightDp(2160, true, false), 0.001f);
        assertEquals(18.5f, SelectorPulseModel.tvvooBarHeightDp(1080, true, false), 0.001f);
        // 720p, 13 dp.
        assertEquals(13f, SelectorPulseModel.tvvooBarHeightDp(720, true, false), 0.001f);
        assertEquals(13f, SelectorPulseModel.tvvooBarHeightDp(1079, true, false), 0.001f);
        // 576p/480p, 9 dp.
        assertEquals(9f, SelectorPulseModel.tvvooBarHeightDp(576, true, false), 0.001f);
        assertEquals(9f, SelectorPulseModel.tvvooBarHeightDp(480, true, false), 0.001f);
        assertEquals(9f, SelectorPulseModel.tvvooBarHeightDp(719, true, false), 0.001f);
        // Menos, 6 dp.
        assertEquals(6f, SelectorPulseModel.tvvooBarHeightDp(479, true, false), 0.001f);
        assertEquals(6f, SelectorPulseModel.tvvooBarHeightDp(360, true, false), 0.001f);
        // Disponible sin dato, 5 dp.
        assertEquals(5f, SelectorPulseModel.tvvooBarHeightDp(0, true, false), 0.001f);
    }

    @Test
    public void tvvooBarHeightUnavailableAndPending() {
        // No disponible, como «sin señal».
        assertEquals(3f, SelectorPulseModel.tvvooBarHeightDp(1080, false, false), 0.001f);
        assertEquals(3f, SelectorPulseModel.tvvooBarHeightDp(0, false, false), 0.001f);
        // Mientras responde («Probando…»), 5 dp.
        assertEquals(5f, SelectorPulseModel.tvvooBarHeightDp(0, false, true), 0.001f);
        assertEquals(5f, SelectorPulseModel.tvvooBarHeightDp(1080, false, true), 0.001f);
    }

    @Test
    public void pulseCountryMark() {
        assertEquals("UK", SelectorPulseModel.pulseCountryMark("uk"));
        assertEquals("DE", SelectorPulseModel.pulseCountryMark("de"));
        assertEquals("", SelectorPulseModel.pulseCountryMark(""));
        assertEquals("", SelectorPulseModel.pulseCountryMark(null));
    }

    @Test
    public void pulseMarkOnlyInUseAndFocused() {
        // Con foco en la 4: su marca va; la de la en uso (la 1) también.
        assertTrue(SelectorPulseModel.pulseMarkVisible(4, 1, 4));
        assertTrue(SelectorPulseModel.pulseMarkVisible(1, 1, 4));
        // El resto, sin marca.
        assertFalse(SelectorPulseModel.pulseMarkVisible(0, 1, 4));
        assertFalse(SelectorPulseModel.pulseMarkVisible(2, 1, 4));
        assertFalse(SelectorPulseModel.pulseMarkVisible(3, 1, 4));
        // Sin foco en la columna, solo la de la en uso.
        assertTrue(SelectorPulseModel.pulseMarkVisible(1, 1, -1));
        assertFalse(SelectorPulseModel.pulseMarkVisible(0, 1, -1));
        // La enfocada es la misma que está en uso.
        assertTrue(SelectorPulseModel.pulseMarkVisible(1, 1, 1));
    }

    @Test
    public void pulseMarkOfFocusWinsWhenAdjacent() {
        // En uso en la 2 y foco en la 3 (o en la 1): las marcas se pisarían; va solo la del foco.
        assertTrue(SelectorPulseModel.pulseMarkVisible(3, 2, 3));
        assertFalse(SelectorPulseModel.pulseMarkVisible(2, 2, 3));
        assertTrue(SelectorPulseModel.pulseMarkVisible(1, 2, 1));
        assertFalse(SelectorPulseModel.pulseMarkVisible(2, 2, 1));
        // A dos de distancia ya no se pisan.
        assertTrue(SelectorPulseModel.pulseMarkVisible(2, 2, 4));
        assertTrue(SelectorPulseModel.pulseMarkVisible(4, 2, 4));
    }

    @Test
    public void pulseNumberMarks() {
        assertEquals("P", SelectorPulseModel.pulseNumber(0));
        assertEquals("07", SelectorPulseModel.pulseNumber(7));
    }
}
