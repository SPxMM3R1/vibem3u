package cl.streambox.tv;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Entrelazados con horas disparejas en el Chromecast 4K. */
public final class FieldTimestampSmootherTest {
    private static final long START = 1_000_022_742_975L;
    private static final double FIELD = 1_001_000d / 60d;
    private static final int CYCLE = 105;
    private static final long CYCLE_US = 1_751_750L;
    /** Lo que va adelantada la primera hora del ciclo medido. */
    private static final long AHEAD_US = 70_300L;
    /**
     * Horas medidas en HBO 2 (26-12-2026): los primeros 36 cuadros del ciclo y los últimos 22. Los
     * de en medio llegan con su hora verdadera, atrasados, y el reproductor los botaba.
     */
    private static final long[] MEASURED = {
            0, 42_195, 58_861, 75_527, 92_193, 133_901, 175_609, 192_275, 208_941, 225_607, 267_315,
            309_023, 325_689, 342_355, 359_021, 400_729, 442_437, 459_103, 475_769, 492_435, 534_143,
            575_851, 592_517, 609_183, 625_849, 667_557, 709_265, 725_931, 742_597, 759_263, 800_971,
            842_679, 859_345, 876_011, 892_677, 934_385, 1_314_386, 1_331_052, 1_347_719, 1_364_385,
            1_397_718, 1_397_802, 1_414_468, 1_431_135, 1_447_801, 1_481_134, 1_481_219, 1_497_885,
            1_514_552, 1_531_218, 1_570_145, 1_564_636, 1_581_302, 1_620_230, 1_659_484, 1_676_150,
            1_692_816, 1_709_482};

    private static long[] hbo2(int first, int frames) {
        long[] times = new long[frames];
        for (int i = 0; i < frames; i++) {
            int n = first + i;
            int k = n % CYCLE;
            long inCycle = k < 36 ? MEASURED[k]
                    : k >= 83 ? MEASURED[k - 47] : Math.round(k * FIELD) - AHEAD_US;
            times[i] = START + n / CYCLE * CYCLE_US + inCycle;
        }
        return times;
    }

    private static double trueTime(int n) {
        return START + n * FIELD - AHEAD_US;
    }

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

    private static void assertEven(long[] out, int from, double fieldUs) {
        for (int i = from; i < out.length; i++) {
            assertEquals("cuadro " + i, fieldUs, out[i] - out[i - 1], 1_600d);
        }
    }

    @Test
    public void measuredCycleBecomesEvenOnTheTrueTime() {
        // Se puede entrar al canal en cualquier punto del ciclo.
        for (int first = 0; first < CYCLE; first++) {
            FieldTimestampSmoother smoother = new FieldTimestampSmoother();
            long[] out = smooth(smoother, hbo2(first, 3_600));
            assertTrue(smoother.active());
            int settled = 3 * CYCLE;
            assertEven(out, settled, FIELD);
            for (int i = 1; i < out.length; i++) {
                if (i > CYCLE) assertTrue(out[i] > out[i - 1]);
                if (i > settled) {
                    assertEquals("desfase " + i, trueTime(first + i), out[i], 20_000d);
                }
            }
        }
    }

    @Test
    public void staysOnOnceDetected() {
        FieldTimestampSmoother smoother = new FieldTimestampSmoother();
        boolean on = false;
        for (long time : hbo2(0, 36_000)) {
            smoother.next(time);
            assertTrue(!on || smoother.active());
            on |= smoother.active();
        }
        assertTrue(on);
    }

    @Test
    public void fiftyFieldsKeepTheirOwnRhythm() {
        FieldTimestampSmoother smoother = new FieldTimestampSmoother();
        long[] out = smooth(smoother, raw(900, 20_000, 20_000, 45_000, 20_000, 45_000, -30_000));
        assertTrue(smoother.active());
        assertEven(out, 200, FieldTimestampSmoother.FIELD_50_US);
    }

    @Test
    public void evenOrFullFrameOutputIsUntouched() {
        for (long[] steps : new long[][] {{16_683}, {16_667, 16_683, 16_700}, {20_000}, {33_367},
                {40_000}, {33_367, 50_050}, {41_708}}) {
            FieldTimestampSmoother smoother = new FieldTimestampSmoother();
            long[] raw = raw(600, steps);
            assertArrayEquals(raw, smooth(smoother, raw));
            assertFalse(smoother.active());
        }
    }

    @Test
    public void singleWrongTimeDoesNotBreakTheRhythm() {
        FieldTimestampSmoother smoother = new FieldTimestampSmoother();
        long[] raw = hbo2(0, 1_200);
        raw[500] -= 700_000;
        raw[800] = 0;
        assertEven(smooth(smoother, raw), 3 * CYCLE, FIELD);
        assertTrue(smoother.active());
    }

    @Test
    public void lostFramesCatchUpWithoutGoingBack() {
        FieldTimestampSmoother smoother = new FieldTimestampSmoother();
        long[] raw = hbo2(0, 2_400);
        for (int i = 600; i < raw.length; i++) raw[i] += 100_000;
        long[] out = smooth(smoother, raw);
        for (int i = CYCLE; i < out.length; i++) assertTrue(out[i] > out[i - 1]);
        assertEquals(trueTime(2_399) + 100_000, out[2_399], 20_000d);
    }

    @Test
    public void flushKeepsTheDecisionAndJumpStartsOver() {
        FieldTimestampSmoother smoother = new FieldTimestampSmoother();
        smooth(smoother, hbo2(0, 300));
        smoother.flush();
        assertTrue(smoother.active());
        long later = START + 60_000_000L;
        assertEquals(later, smoother.next(later));
        long[] full = raw(60, 33_367);
        for (long time : full) smoother.next(time);
        assertFalse(smoother.active());
        assertEquals(START + 60 * 33_367L, smoother.next(START + 60 * 33_367L));
    }

    @Test
    public void fullFramesAfterwardsTurnItOff() {
        FieldTimestampSmoother smoother = new FieldTimestampSmoother();
        smooth(smoother, hbo2(0, 300));
        long[] full = raw(300, 33_367);
        for (long time : full) smoother.next(time + 6_000_000L);
        assertFalse(smoother.active());
    }
}
