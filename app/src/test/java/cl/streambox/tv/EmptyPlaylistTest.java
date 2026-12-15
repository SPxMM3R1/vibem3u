package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import org.junit.Test;

/**
 * Una lista publicada vacía a propósito (solo el encabezado {@code #EXTM3U}) se acepta con
 * 0 canales y reemplaza la caché; sin canales por cualquier otra causa se sigue rechazando.
 */
public final class EmptyPlaylistTest {
    private static final URI BASE = URI.create("https://example.org/lists/lista.m3u");

    private static Playlist parse(String content) throws IOException {
        return PlaylistRepository.parseAndValidate(
                content.getBytes(StandardCharsets.UTF_8), BASE);
    }

    @Test
    public void headerOnlyPlaylistIsAcceptedAsEmpty() throws IOException {
        Playlist playlist = parse("#EXTM3U x-tvg-url=\"https://example.org/epg.xml\"\n");
        assertEquals(0, playlist.getChannels().size());
    }

    @Test
    public void headerOnlyPlaylistWithBomAndLeadingSpacesIsAcceptedAsEmpty() throws IOException {
        Playlist playlist = parse("\uFEFF  #EXTM3U\n");
        assertEquals(0, playlist.getChannels().size());
    }

    @Test
    public void htmlIsStillRejected() {
        assertThrows(IOException.class, () -> parse("<html><body>sin canales</body></html>\n"));
    }

    @Test
    public void extinfWithoutUrlIsStillRejected() {
        assertThrows(IOException.class, () -> parse("#EXTM3U\n#EXTINF:-1,Canal\n"));
    }
}
