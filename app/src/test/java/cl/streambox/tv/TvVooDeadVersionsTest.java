package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class TvVooDeadVersionsTest {
    private static final long NOW = 1_000_000L;

    @Before
    public void setUp() {
        TvVooDeadVersions.resetForTests();
    }

    @After
    public void tearDown() {
        TvVooDeadVersions.resetForTests();
    }

    @Test
    public void expiredEntriesAreForgottenWhenTheMapPassesTheLimit() {
        for (int index = 0; index < TvVooDeadVersions.MAX_ENTRIES; index++) {
            TvVooDeadVersions.markDead("canal", "old-" + index, NOW);
        }
        assertEquals(TvVooDeadVersions.MAX_ENTRIES, TvVooDeadVersions.sizeForTests());

        long afterExpiry = NOW + TvVooDeadVersions.DEAD_FOR_MILLIS + 1L;
        TvVooDeadVersions.markDead("canal", "fresh", afterExpiry);

        assertEquals(1, TvVooDeadVersions.sizeForTests());
        assertFalse(TvVooDeadVersions.isDead("canal", "old-0", afterExpiry));
        assertTrue(TvVooDeadVersions.isDead("canal", "fresh", afterExpiry));
    }

    @Test
    public void mapStaysBoundedWhenNothingHasExpired() {
        for (int index = 0; index < TvVooDeadVersions.MAX_ENTRIES; index++) {
            TvVooDeadVersions.markDead("canal", "old-" + index, NOW);
        }
        for (int index = 0; index < 20; index++) {
            TvVooDeadVersions.markDead("canal", "new-" + index, NOW + 1_000L);
        }

        assertEquals(TvVooDeadVersions.MAX_ENTRIES, TvVooDeadVersions.sizeForTests());
        // The soonest to expire (the old batch) is dropped first; the newest stays dead.
        assertTrue(TvVooDeadVersions.isDead("canal", "new-19", NOW + 1_001L));
    }

    @Test
    public void isDeadAndOrderKeepTheirMeaning() {
        TvVooDeadVersions.markDead("canal", "b", NOW);
        List<String> aliases = Arrays.asList("a", "b", "c");

        assertEquals(Arrays.asList("a", "c", "b"),
                TvVooDeadVersions.order("canal", aliases, 8, NOW + 1L));

        long afterExpiry = NOW + TvVooDeadVersions.DEAD_FOR_MILLIS + 1L;
        assertFalse(TvVooDeadVersions.isDead("canal", "b", afterExpiry));
        assertEquals(
                Arrays.asList("a", "b", "c"),
                TvVooDeadVersions.order("canal", aliases, 8, afterExpiry)
        );
    }
}
