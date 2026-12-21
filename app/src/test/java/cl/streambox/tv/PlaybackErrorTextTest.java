package cl.streambox.tv;

import androidx.media3.common.PlaybackException;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

public final class PlaybackErrorTextTest {
    @Test
    public void connectionFailedWithoutNetworkSaysNoInternet() {
        assertText("Sin conexión a internet.", PlaybackErrorText.forPlayback(
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, false));
    }

    @Test
    public void connectionFailedWithNetworkSaysSignalDoesNotRespond() {
        assertText("La señal no responde.", PlaybackErrorText.forPlayback(
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, true));
    }

    @Test
    public void timeoutWithoutNetworkSaysNoInternet() {
        assertText("Sin conexión a internet.", PlaybackErrorText.forPlayback(
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT, false));
    }

    @Test
    public void timeoutWithNetworkSaysSignalDoesNotRespond() {
        assertText("La señal no responde.", PlaybackErrorText.forPlayback(
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT, true));
    }

    @Test
    public void otherIoErrorSaysSignalCouldNotBeRead() {
        assertText("No se pudo leer la señal.", PlaybackErrorText.forPlayback(
                PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, true));
    }

    @Test
    public void parsingErrorSaysInvalidSignalFormat() {
        assertText("Formato de la señal no válido.", PlaybackErrorText.forPlayback(
                PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED, true));
    }

    @Test
    public void decoderErrorSaysDecoderError() {
        assertText("Error del decodificador.", PlaybackErrorText.forPlayback(
                PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, true));
    }

    @Test
    public void unknownErrorSaysPlaybackError() {
        assertText("Error de reproducción.", PlaybackErrorText.forPlayback(
                PlaybackException.ERROR_CODE_UNSPECIFIED, true));
    }

    private static void assertText(String expected, String actual) {
        assertEquals(expected, actual);
        assertFalse(actual.contains("Source error"));
    }
}
