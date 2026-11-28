package cl.streambox.tv;

import static org.junit.Assert.assertEquals;

import androidx.media3.common.Format;
import androidx.media3.common.MimeTypes;

import org.junit.Test;

/** Fila AUDIO del OSD (0.6.78, mockup «B»): formato, canales, kHz, bitrate e idioma. */
public final class OsdAudioLineTest {
    @Test
    public void surroundTrackShowsEveryField() {
        assertEquals("AC-3 · 5.1 · 48 kHz · 384 kbps · Español",
                MainPlayback.audioLine(MimeTypes.AUDIO_AC3, 6, 48_000, 384_000L, "Español"));
    }

    @Test
    public void missingDataIsLeftOut() {
        Format audio = new Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_AAC)
                .setChannelCount(2)
                .setSampleRate(44_100)
                .build();
        assertEquals("AAC · Estéreo · 44.1 kHz", MainPlayback.audioLine(audio, 0L));
        assertEquals("—", MainPlayback.audioLine(null, 0L));
    }

    @Test
    public void channelLayouts() {
        assertEquals("Mono", MainPlayback.channelLayout(1));
        assertEquals("7.1", MainPlayback.channelLayout(8));
        assertEquals("4 canales", MainPlayback.channelLayout(4));
        assertEquals("", MainPlayback.channelLayout(Format.NO_VALUE));
    }
}
