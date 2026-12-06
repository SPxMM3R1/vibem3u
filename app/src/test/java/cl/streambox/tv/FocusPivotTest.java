package cl.streambox.tv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class FocusPivotTest {
    private static final float SCALE = 1.07f;

    @Test public void growsRightWhenItFitsInTheColumn() {
        assertFalse(FocusPivot.pivotRight(10, 100, 390, SCALE));
        assertFalse(FocusPivot.pivotRight(0, 238, 300, SCALE));
    }

    @Test public void growsLeftWhenOnlyTheLeftSideFits() {
        assertTrue(FocusPivot.pivotRight(310, 80, 390, SCALE));
        assertTrue(FocusPivot.pivotRight(300, 100, 390, SCALE));
    }

    @Test public void growsRightWhenNeitherSideFits() {
        assertFalse(FocusPivot.pivotRight(0, 400, 390, SCALE));
    }

    @Test public void usesTheSameChoiceAtRest() {
        assertFalse(FocusPivot.pivotRight(0, 238, 300, 1f));
        assertFalse(FocusPivot.pivotRight(310, 80, 390, 1f));
    }
}
