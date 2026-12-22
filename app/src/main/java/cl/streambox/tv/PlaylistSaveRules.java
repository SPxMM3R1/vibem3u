package cl.streambox.tv;

/**
 * Reglas puras para guardar las listas de Opciones › Canales (rediseño: sin botón
 * «Guardar», cada lista se guarda al encenderla o apagarla).
 *
 * <p>Una lista cuenta como activa solo con el interruptor encendido y una dirección
 * escrita; apagada conserva su dirección sin validarla. Sin ninguna lista activa se
 * puede guardar solo si hay canales de proveedores publicados; una lista encendida
 * exige una dirección válida (vacía o inválida no se guarda).
 */
final class PlaylistSaveRules {

    enum Error {
        NONE,
        /** Las dos listas apagadas (o sin dirección) y sin canales de proveedores. */
        SOURCE_REQUIRED,
        /** La lista principal está encendida sin una dirección válida. */
        FIRST_URL_REQUIRED,
        /** La lista secundaria está encendida sin una dirección válida. */
        SECOND_URL_REQUIRED
    }

    private PlaylistSaveRules() {
    }

    static boolean isEnabled(boolean on, String url) {
        return on && !isBlank(url);
    }

    static Error validate(boolean firstOn, String firstUrl, boolean firstUrlValid,
            boolean secondOn, String secondUrl, boolean secondUrlValid,
            boolean hasPublishedProviderChannels) {
        boolean firstEnabled = isEnabled(firstOn, firstUrl);
        boolean secondEnabled = isEnabled(secondOn, secondUrl);
        if (!firstEnabled && !secondEnabled && !hasPublishedProviderChannels) {
            return Error.SOURCE_REQUIRED;
        }
        if (firstOn && !firstUrlValid) {
            return Error.FIRST_URL_REQUIRED;
        }
        if (secondOn && !secondUrlValid) {
            return Error.SECOND_URL_REQUIRED;
        }
        return Error.NONE;
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
