package cl.streambox.tv;

import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class VersionFormatTest {
    // Única excepción: la 0.7.9 es la versión puente hacia el formato de dos dígitos.
    private static final String BRIDGE_VERSION = "0.7.9";

    @Test
    public void versionNameUsesTwoDigitThirdNumber() {
        String versionName = BuildConfig.VERSION_NAME;
        if (versionName.endsWith("-experimental")) {
            versionName = versionName.substring(0, versionName.length() - "-experimental".length());
        }
        assertTrue("VERSION_NAME=" + BuildConfig.VERSION_NAME
                        + " no cumple el formato de dos dígitos en el tercer número",
                BRIDGE_VERSION.equals(versionName) || versionName.matches("^\\d+\\.\\d+\\.\\d{2}$"));
    }
}
