package cl.streambox.tv;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public final class MainSelectorPulseTest {
    @Test
    public void replacesImpossibleLiveKbpsWithDaily() {
        PublishedDirectBackups.Quality base = new PublishedDirectBackups.Quality(
                1080, 1, 59.9f, true, true, false, false, false, false, "h264", false);
        PublishedDirectBackups.Quality daily = new PublishedDirectBackups.Quality(
                1080, 3296, 59.9f, true, false, false, false, false, true, "h264", true);

        PublishedDirectBackups.Quality merged = MainSelector.pulseMergeDaily(base, daily);

        assertEquals(3296, merged.kbps);
        assertEquals(1080, merged.height);
    }
}
