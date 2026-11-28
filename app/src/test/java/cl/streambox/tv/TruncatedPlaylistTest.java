package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.junit.Test;

/**
 * Los nodos de Vavoo entregan sus listas HLS cortadas unos bytes antes del largo anunciado
 * (0.6.77, medido en el emulador). Solo en listas se acepta lo recibido hasta la última línea
 * completa; cualquier otra respuesta cortada sigue siendo un error.
 */
public final class TruncatedPlaylistTest {
    private static InputStream cutAfter(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        return new InputStream() {
            private final ByteArrayInputStream delegate = new ByteArrayInputStream(bytes);

            @Override public int read() throws IOException {
                int value = delegate.read();
                if (value < 0) throw new java.net.ProtocolException("unexpected end of stream");
                return value;
            }

            @Override public int read(byte[] buffer, int offset, int length) throws IOException {
                int count = delegate.read(buffer, offset, length);
                if (count < 0) throw new java.net.ProtocolException("unexpected end of stream");
                return count;
            }
        };
    }

    @Test
    public void playlistKeepsCompleteLinesWhenCut() throws IOException {
        String received = "#EXTM3U\n#EXTINF:10.0,\nseg_1.ts\n#EXTINF:10.0,\nseg_";
        byte[] body = TokenHttpClient.readLimited(cutAfter(received), 1024, null, true);
        assertEquals("#EXTM3U\n#EXTINF:10.0,\nseg_1.ts\n#EXTINF:10.0,\n",
                new String(body, StandardCharsets.UTF_8));
    }

    @Test
    public void otherResponsesStillFailWhenCut() {
        assertThrows(java.net.ProtocolException.class,
                () -> TokenHttpClient.readLimited(cutAfter("{\"url\":\"http://x"), 1024, null, false));
    }

    @Test
    public void recognisesHlsContentTypes() {
        assertTrue(TokenHttpClient.isHlsPlaylist("application/vnd.apple.mpegurl"));
        assertTrue(TokenHttpClient.isHlsPlaylist("audio/x-mpegURL; charset=utf-8"));
        assertEquals(false, TokenHttpClient.isHlsPlaylist("application/json"));
    }
}
