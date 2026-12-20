package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import androidx.media3.common.MimeTypes;

import org.junit.Test;

/** Línea técnica única del OSD y del selector: orden, entrelazado, sin idioma, faltantes fuera. */
public final class TechLineTest {
    @Test
    public void fullLineInOrder() {
        assertEquals("1920 × 1080 · 59.9 FPS · H.264 · 4.4 Mbps · AC-3 · 384 kbps",
                MainPlayback.techLine(1920, 1080, 59.94f, false,
                        MimeTypes.VIDEO_H264, MimeTypes.AUDIO_AC3, 4_400_000L, 384_000L));
    }

    @Test
    public void interlacedShowsFieldsPerSecond() {
        assertEquals("1920 × 1080 · 59.9 FPS · H.264 · 4.4 Mbps · AC-3 · 384 kbps",
                MainPlayback.techLine(1920, 1080, 29.97f, true,
                        MimeTypes.VIDEO_H264, MimeTypes.AUDIO_AC3, 4_400_000L, 384_000L));
    }

    @Test
    public void noLanguageChannelsOrSampleRate() {
        String line = MainPlayback.techLine(1920, 1080, 25f, false,
                MimeTypes.VIDEO_H264, MimeTypes.AUDIO_AAC, 2_000_000L, 128_000L);
        assertEquals("1920 × 1080 · 25 FPS · H.264 · 2.0 Mbps · AAC · 128 kbps", line);
        assertFalse(line.contains("kHz"));
        assertFalse(line.contains("Estéreo"));
        assertFalse(line.contains("Español"));
        assertFalse(line.contains("●"));
        assertFalse(line.contains("—"));
    }

    @Test
    public void missingDataIsOmitted() {
        assertEquals("1280 × 720 · H.264",
                MainPlayback.techLine(1280, 720, 0f, false,
                        MimeTypes.VIDEO_H264, null, 0L, 0L));
        assertEquals("1920 × 1080 · 30 FPS · H.265 · AAC",
                MainPlayback.techLine(1920, 1080, 30f, false,
                        MimeTypes.VIDEO_H265, MimeTypes.AUDIO_AAC, 0L, 0L));
        assertEquals("", MainPlayback.techLine(0, 0, 0f, false, null, null, 0L, 0L));
    }
}
