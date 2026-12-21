package cl.streambox.tv;

import androidx.media3.common.PlaybackException;

/**
 * Textos en español para los errores de reproducción de Media3. Nunca se
 * muestra el mensaje fijo en inglés de {@link PlaybackException} (p. ej.
 * «Source error»); solo se traduce según {@code errorCode}.
 */
final class PlaybackErrorText {
    private PlaybackErrorText() {
    }

    static String forPlayback(int errorCode, boolean networkAvailable) {
        if (errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                || errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT) {
            return networkAvailable ? "La señal no responde." : "Sin conexión a internet.";
        }
        if (errorCode >= 2000 && errorCode <= 2999) {
            return "No se pudo leer la señal.";
        }
        if (errorCode >= 3000 && errorCode <= 3999) {
            return "Formato de la señal no válido.";
        }
        if (errorCode >= 4000 && errorCode <= 5999) {
            return "Error del decodificador.";
        }
        if (errorCode >= 6000 && errorCode <= 6999) {
            return "Señal protegida no compatible.";
        }
        return "Error de reproducción.";
    }
}
