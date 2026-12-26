package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Entrelazados con horas disparejas en el Chromecast 4K. */
public final class FieldTimestampSmootherTest {
    /** Separaciones medidas en HBO 2 (cine 3:2 en 1080i): 5 cuadros cada 83,4 ms. */
    private static final long[] CHROMECAST = {16_683, 16_683, 16_683, 41_708, -8_342};
    private static final long START = 1_000_070_082_420L;

    private static long[] raw(int frames, long... steps) {
        long[] times = new long[frames];
        long time = START;
        for (int i = 0; i < frames; i++) {
            times[i] = time;
            time += steps[i % steps.length];
        }
        return times;
    }

    private static long[] smooth(FieldTimestampSmoother smoother, long[] raw) {
        long[] out = new long[raw.length];
        for (int i = 0; i < raw.length; i++) out[i] = smoother.next(raw[i]);
        return out;
    }

    private static void assertEven(long[] out, int from, long fieldUs) {
        for (int i = from; i < out.length; i++) {
            assertEquals("cuadro " + i, fieldUs, out[i] - out[i - 1], 700d);
        }
    }

    @Test
    public void telecineBecomesEvenAndKeepsAudioSync() {
        FieldTimestampSmoother smoother = new FieldTimestampSmoother();
        long[] raw = raw(36_000, CHROMECAST);
        long[] out = smooth(smoother, raw);
        assertTrue(smoother.active());
        assertEven(out, FieldTimestampSmoother.WINDOW + 5, FieldTimestampSmoother.FIELD_60_US);
        for (int i = FieldTimestampSmoother.WINDOW; i < raw.length; i++) {
            assertEquals("desfase " + i, raw[i], out[i], 45_000d);
        }
    }

    @Test
    public void fiftyFieldsKeepTheirOwnRhythm() {
        FieldTimestampSmoother smoother = new FieldTimestampSmoother();
        long[] out = smooth(smoother, raw(600, 0, 40_000));
        assertTrue(smoother.active());
        assertEven(out, FieldTimestampSmoother.WINDOW + 5, FieldTimestampSmoother.FIELD_50_US);
    }

    @Test
    public void evenOrFullFrameOutputIsUntouched() {
        for (long[] steps : new long[][] {{16_683}, {20_000}, {33_367}, {40_000}, {33_367, 50_050},
                {41_708}}) {
            FieldTimestampSmoother smoother = new FieldTimestampSmoother();
            long[] raw = raw(600, steps);
            org.junit.Assert.assertArrayEquals(raw, smooth(smoother, raw));
            assertFalse(smoother.active());
        }
    }

    @Test
    public void singleWrongTimeDoesNotBreakTheRhythm() {
        FieldTimestampSmoother smoother = new FieldTimestampSmoother();
        long[] raw = raw(600, CHROMECAST);
        raw[300] -= 404_000;
        raw[400] = 0;
        assertEven(smooth(smoother, raw), FieldTimestampSmoother.WINDOW + 5,
                FieldTimestampSmoother.FIELD_60_US);
    }

    @Test
    public void lostFramesCatchUpWithoutGoingBack() {
        FieldTimestampSmoother smoother = new FieldTimestampSmoother();
        long[] raw = raw(1_200, CHROMECAST);
        for (int i = 300; i < raw.length; i++) raw[i] += 100_000;
        long[] out = smooth(smoother, raw);
        for (int i = 1; i < out.length; i++) {
            if (i > FieldTimestampSmoother.WINDOW) assertTrue(out[i] > out[i - 1]);
        }
        assertEquals(raw[1_199], out[1_199], 45_000d);
    }

    @Test
    public void realJumpStartsOver() {
        FieldTimestampSmoother smoother = new FieldTimestampSmoother();
        smooth(smoother, raw(300, CHROMECAST));
        long later = START + 60_000_000L;
        smoother.next(later);
        smoother.next(later + 16_683);
        assertEquals(later + 33_366, smoother.next(later + 33_366));
        assertFalse(smoother.active());
    }
}
