package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/** La app solo pierde el foco cuando no queda ninguna Activity propia iniciada. */
public final class AppForegroundTrackerTest {
    @Test
    public void closingSettingsKeepsMainActivityForeground() {
        AppForegroundTracker tracker = new AppForegroundTracker();
        List<String> events = new ArrayList<>();
        tracker.addListener(new AppForegroundTracker.Listener() {
            @Override public void onAppBackgrounded() { events.add("background"); }
            @Override public void onAppForegrounded(long awayMs) { events.add("foreground:" + awayMs); }
        });
        Object main = new Object();
        Object settings = new Object();

        tracker.activityStarted(main, 1_000L);
        tracker.activityStarted(settings, 1_100L);
        tracker.activityStopped(main, 1_200L);
        assertFalse(events.contains("background"));
        assertTrue(tracker.isForeground());

        tracker.activityStarted(main, 1_400L);
        tracker.activityStopped(settings, 1_500L);
        assertFalse(events.contains("background"));
        tracker.activityStopped(main, 1_600L);
        assertEquals("background", events.get(events.size() - 1));
        assertFalse(tracker.isForeground());
    }

    @Test
    public void backgroundAndReturnMeasuresAwayTimeOnce() {
        AppForegroundTracker tracker = new AppForegroundTracker();
        List<Long> away = new ArrayList<>();
        List<Integer> backgrounds = new ArrayList<>();
        tracker.addListener(new AppForegroundTracker.Listener() {
            @Override public void onAppBackgrounded() { backgrounds.add(1); }
            @Override public void onAppForegrounded(long awayMs) { away.add(awayMs); }
        });
        Object main = new Object();

        tracker.activityStarted(main, 1_000L);
        tracker.activityStopped(main, 10_000L);
        tracker.activityStopped(main, 10_100L); // callback repetido
        tracker.activityStarted(main, 13_500L);
        tracker.activityStarted(main, 13_600L); // callback repetido

        assertEquals(1, backgrounds.size());
        assertEquals(1, away.size());
        assertEquals(Long.valueOf(3_500L), away.get(0));
        assertEquals(3_500L, tracker.lastAwayMs());
        assertTrue(tracker.isForeground());
    }

    @Test
    public void twoActivitiesKeepAppForegroundUntilLastStops() {
        AppForegroundTracker tracker = new AppForegroundTracker();
        List<String> events = new ArrayList<>();
        tracker.addListener(new AppForegroundTracker.Listener() {
            @Override public void onAppBackgrounded() { events.add("background"); }
            @Override public void onAppForegrounded(long awayMs) { events.add("foreground:" + awayMs); }
        });
        Object main = new Object();
        Object settings = new Object();

        tracker.activityStarted(main, 100L);
        tracker.activityStarted(settings, 110L);
        tracker.activityStopped(main, 120L);
        assertFalse(events.contains("background"));
        tracker.activityStopped(settings, 200L);
        assertEquals("background", events.get(events.size() - 1));
        tracker.activityStarted(main, 1_400L);
        assertEquals("foreground:1200", events.get(events.size() - 1));
    }

    @Test
    public void firstStartIsNotABackgroundReturn() {
        AppForegroundTracker tracker = new AppForegroundTracker();
        List<Long> away = new ArrayList<>();
        tracker.addListener(new AppForegroundTracker.Listener() {
            @Override public void onAppBackgrounded() { }
            @Override public void onAppForegrounded(long awayMs) { away.add(awayMs); }
        });
        tracker.activityStarted(new Object(), 500L);
        assertTrue(away.isEmpty());
    }
}
