package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

/** Sistema › Cambio automático a 50 Hz. */
public final class FrameRateMatcherTest {
    private static final int UHD60 = 1;
    private static final int UHD50 = 2;
    private static final int UHD5994 = 3;
    private static final int FHD50 = 4;
    private static final List<FrameRateMatcher.Mode> CHROMECAST = Arrays.asList(
            new FrameRateMatcher.Mode(UHD60, 3840, 2160, 60f),
            new FrameRateMatcher.Mode(FHD50, 1920, 1080, 50f),
            new FrameRateMatcher.Mode(UHD50, 3840, 2160, 50f),
            new FrameRateMatcher.Mode(UHD5994, 3840, 2160, 59.94f));

    @Test
    public void interlacedFramesAndFieldsShareFamily() {
        assertEquals(50, FrameRateMatcher.familyOf(25f));
        assertEquals(50, FrameRateMatcher.familyOf(50f));
        assertEquals(60, FrameRateMatcher.familyOf(29.97f));
        assertEquals(60, FrameRateMatcher.familyOf(59.94f));
        assertEquals(60, FrameRateMatcher.familyOf(23.976f));
    }

    @Test
    public void unusualRatesDecideNothing() {
        for (float fps : new float[] {0f, 15f, 27f, 45f, 55f, 120f, Float.NaN}) {
            assertEquals(0, FrameRateMatcher.familyOf(fps));
        }
    }

    @Test
    public void declaredRateDecidesAtOnce() {
        assertEquals(50, new FrameRateMatcher().update(1, 25f, 0f));
    }

    @Test
    public void undeclaredRateNeedsStableReadings() {
        FrameRateMatcher matcher = new FrameRateMatcher();
        assertEquals(0, matcher.update(1, 0f, 50f));
        assertEquals(0, matcher.update(1, 0f, 50f));
        assertEquals(0, matcher.update(1, 0f, 47f));
        assertEquals(0, matcher.update(1, 0f, 50f));
        assertEquals(0, matcher.update(1, 0f, 50f));
        assertEquals(50, matcher.update(1, 0f, 50f));
    }

    @Test
    public void droppedFramesDoNotSwitchBack() {
        FrameRateMatcher matcher = new FrameRateMatcher();
        matcher.update(1, 25f, 0f);
        for (int i = 0; i < 20; i++) {
            assertEquals(50, matcher.update(1, 25f, i % 2 == 0 ? 24f : 25f));
        }
    }

    @Test
    public void twentyFiveMeasuredAsTwentyFourStaysAtFifty() {
        FrameRateMatcher matcher = new FrameRateMatcher();
        matcher.update(1, 25f, 0f);
        for (int i = 0; i < 20; i++) assertEquals(50, matcher.update(1, 25f, 24f));
    }

    @Test
    public void renumberedModesKeepTheSameMode() {
        List<FrameRateMatcher.Mode> renumbered = Arrays.asList(
                new FrameRateMatcher.Mode(61, 3840, 2160, 60f),
                new FrameRateMatcher.Mode(62, 3840, 2160, 50f),
                new FrameRateMatcher.Mode(63, 3840, 2160, 59.94f));
        FrameRateMatcher.Mode base = FrameRateMatcher.find(CHROMECAST, UHD5994);
        assertEquals(63, FrameRateMatcher.sameMode(base, renumbered));
        assertEquals(62, FrameRateMatcher.chooseMode(50, renumbered, 63));
        assertEquals(0, FrameRateMatcher.sameMode(null, renumbered));
    }

    @Test
    public void wrongDeclarationIsCorrectedOnlyOnce() {
        FrameRateMatcher matcher = new FrameRateMatcher();
        assertEquals(60, matcher.update(1, 30f, 0f));
        int last = 0;
        for (int i = 0; i < FrameRateMatcher.READINGS_TO_CORRECT; i++) {
            last = matcher.update(1, 30f, 50f);
        }
        assertEquals(50, last);
        for (int i = 0; i < 20; i++) assertEquals(50, matcher.update(1, 30f, 60f));
    }

    @Test
    public void newChannelStartsUndecided() {
        FrameRateMatcher matcher = new FrameRateMatcher();
        matcher.update(1, 25f, 0f);
        assertEquals(0, matcher.update(2, 0f, 0f));
        assertEquals(60, matcher.update(2, 30f, 0f));
    }

    @Test
    public void fiftyKeepsResolutionAndSixtyReturnsToSystemMode() {
        assertEquals(UHD50, FrameRateMatcher.chooseMode(50, CHROMECAST, UHD60));
        assertEquals(0, FrameRateMatcher.chooseMode(60, CHROMECAST, UHD60));
        assertEquals(0, FrameRateMatcher.chooseMode(60, CHROMECAST, UHD5994));
    }

    @Test
    public void systemAtFiftyAsksForSixty() {
        assertEquals(0, FrameRateMatcher.chooseMode(50, CHROMECAST, UHD50));
        assertEquals(UHD60, FrameRateMatcher.chooseMode(60, CHROMECAST, UHD50));
    }

    @Test
    public void deviceWithoutFiftyStaysAsIs() {
        List<FrameRateMatcher.Mode> only60 = Collections.singletonList(
                new FrameRateMatcher.Mode(1, 3840, 2160, 60f));
        assertEquals(0, FrameRateMatcher.chooseMode(50, only60, 1));
        assertFalse(FrameRateMatcher.offers50(only60, 1));
        assertFalse(FrameRateMatcher.offers50(only60, 9));
        assertTrue(FrameRateMatcher.offers50(CHROMECAST, UHD60));
        assertTrue(FrameRateMatcher.offers50(CHROMECAST, UHD50));
    }

    @Test
    public void hundredHertzPanelAlreadyFits() {
        assertTrue(FrameRateMatcher.fits(100f, 50));
        assertTrue(FrameRateMatcher.fits(119.88f, 60));
        assertFalse(FrameRateMatcher.fits(144f, 60));
        assertFalse(FrameRateMatcher.fits(60f, 50));
    }
}
