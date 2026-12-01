package cl.streambox.tv;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public final class RecentPlaylistsTest {
    @Test
    public void servesARecentPlaylistOnlyOnce() {
        AtomicLong clock = new AtomicLong(1_000L);
        RecentPlaylists<String> recent = new RecentPlaylists<>(clock::get);
        recent.put("a", "#EXTM3U");
        clock.addAndGet(RecentPlaylists.MAX_AGE_MILLIS);
        assertEquals("#EXTM3U", recent.take("a"));
        assertNull(recent.take("a"));
    }

    @Test
    public void expiredPlaylistIsNotReused() {
        AtomicLong clock = new AtomicLong(1_000L);
        RecentPlaylists<String> recent = new RecentPlaylists<>(clock::get);
        recent.put("a", "#EXTM3U");
        clock.addAndGet(RecentPlaylists.MAX_AGE_MILLIS + 1);
        assertNull(recent.take("a"));
        assertEquals(0, recent.size());
    }

    @Test
    public void otherKeysAndNullsAreIgnored() {
        RecentPlaylists<String> recent = new RecentPlaylists<>(() -> 5L);
        recent.put("a", "#EXTM3U");
        recent.put(null, "x");
        recent.put("b", null);
        assertNull(recent.take("b"));
        assertNull(recent.take(null));
        assertEquals(1, recent.size());
    }

    @Test
    public void keepsOnlyTheNewestEntries() {
        RecentPlaylists<Integer> recent = new RecentPlaylists<>(() -> 5L);
        for (int index = 0; index < RecentPlaylists.MAX_ENTRIES + 4; index++) {
            recent.put("k" + index, index);
        }
        assertEquals(RecentPlaylists.MAX_ENTRIES, recent.size());
        assertNull(recent.take("k0"));
        assertEquals(Integer.valueOf(RecentPlaylists.MAX_ENTRIES + 3),
                recent.take("k" + (RecentPlaylists.MAX_ENTRIES + 3)));
    }
}
