package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class PlaylistSaveRulesTest {
    private static final String URL = "https://ejemplo.com/lista.m3u";

    @Test
    public void bothOffWithoutProviderChannelsNeedsASource() {
        assertEquals(PlaylistSaveRules.Error.SOURCE_REQUIRED,
                PlaylistSaveRules.validate(false, URL, true, false, URL, true, false));
    }

    @Test
    public void bothOffIsAllowedWithProviderChannels() {
        assertEquals(PlaylistSaveRules.Error.NONE,
                PlaylistSaveRules.validate(false, URL, true, false, "", false, true));
    }

    @Test
    public void turningOnWithEmptyOrInvalidUrlIsRejected() {
        assertEquals(PlaylistSaveRules.Error.FIRST_URL_REQUIRED,
                PlaylistSaveRules.validate(true, "", false, true, URL, true, false));
        assertEquals(PlaylistSaveRules.Error.FIRST_URL_REQUIRED,
                PlaylistSaveRules.validate(true, "no-es-url", false, true, URL, true, false));
        assertEquals(PlaylistSaveRules.Error.FIRST_URL_REQUIRED,
                PlaylistSaveRules.validate(true, null, false, true, URL, true, false));
        assertEquals(PlaylistSaveRules.Error.SECOND_URL_REQUIRED,
                PlaylistSaveRules.validate(true, URL, true, true, "", false, false));
        assertEquals(PlaylistSaveRules.Error.SECOND_URL_REQUIRED,
                PlaylistSaveRules.validate(true, URL, true, true, "ftp://x/lista", false, false));
    }

    @Test
    public void turningOffTheOnlyActiveListNeedsASource() {
        // Lista principal apagada y secundaria apagada: no queda ninguna activa.
        assertEquals(PlaylistSaveRules.Error.SOURCE_REQUIRED,
                PlaylistSaveRules.validate(false, URL, true, false, URL, true, false));
        // Con la secundaria encendida y válida, apagar la principal sí se puede.
        assertEquals(PlaylistSaveRules.Error.NONE,
                PlaylistSaveRules.validate(false, URL, true, true, URL, true, false));
    }

    @Test
    public void offListKeepsItsUrlWithoutValidatingIt() {
        assertEquals(PlaylistSaveRules.Error.NONE,
                PlaylistSaveRules.validate(true, URL, true, false, "basura", false, false));
        assertTrue(PlaylistSaveRules.isEnabled(true, URL));
        assertFalse(PlaylistSaveRules.isEnabled(false, URL));
        assertFalse(PlaylistSaveRules.isEnabled(true, "  "));
        assertFalse(PlaylistSaveRules.isEnabled(true, null));
    }
}
