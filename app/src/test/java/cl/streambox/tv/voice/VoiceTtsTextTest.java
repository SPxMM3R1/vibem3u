package cl.streambox.tv.voice;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public final class VoiceTtsTextTest {
    @Test
    public void emptyOrBlankTextProducesNoChunks() {
        assertTrue(VoiceTtsText.split(null, 180).isEmpty());
        assertTrue(VoiceTtsText.split("", 180).isEmpty());
        assertTrue(VoiceTtsText.split("  \n\t ", 180).isEmpty());
        assertTrue(VoiceTtsText.split("hola", 0).isEmpty());
        assertTrue(VoiceTtsText.split("hola", -5).isEmpty());
    }

    @Test
    public void shortTextKeepsItsContentAndNormalizesWhitespace() {
        assertEquals(Collections.singletonList("Hola mundo cruel"),
                VoiceTtsText.split("  Hola \n\n mundo\tcruel  ", 180));
        assertEquals(Collections.singletonList("canción rápida"),
                VoiceTtsText.split("canción rápida", 180));
    }

    @Test
    public void splitsLongTextByWords() {
        String text = "uno dos tres cuatro cinco seis siete ocho";
        assertEquals(Arrays.asList("uno dos", "tres", "cuatro", "cinco seis", "siete ocho"),
                VoiceTtsText.split(text, 10));
    }

    @Test
    public void chunksNeverExceedLimitAndReassembleTheText() {
        StringBuilder longText = new StringBuilder();
        for (int i = 0; i < 80; i++) {
            if (i > 0) longText.append(' ');
            longText.append("palabra").append(i);
        }
        List<String> chunks = VoiceTtsText.split(longText.toString(), 180);
        assertTrue(chunks.size() > 1);
        for (String chunk : chunks) {
            assertFalse(chunk.isEmpty());
            assertTrue("trozo demasiado largo: " + chunk.length(), chunk.length() <= 180);
            assertEquals(chunk.trim(), chunk);
        }
        assertEquals(longText.toString(), String.join(" ", chunks));
    }

    @Test
    public void hardSplitsAWordLongerThanTheLimit() {
        String longWord = "abcdefghijklmnopqrstuvwxyz";
        List<String> chunks = VoiceTtsText.split("hola " + longWord + " mundo", 10);
        assertEquals(Arrays.asList("hola", "abcdefghij", "klmnopqrst", "uvwxyz", "mundo"),
                chunks);
        for (String chunk : chunks) assertTrue(chunk.length() <= 10);
    }

    @Test
    public void exactLimitFitsInOneChunk() {
        String text = repeat('a', 180);
        assertEquals(Collections.singletonList(text), VoiceTtsText.split(text, 180));
        String over = repeat('a', 181);
        assertEquals(Arrays.asList(repeat('a', 180), "a"), VoiceTtsText.split(over, 180));
    }

    private static String repeat(char value, int count) {
        StringBuilder builder = new StringBuilder(count);
        for (int i = 0; i < count; i++) builder.append(value);
        return builder.toString();
    }
}
