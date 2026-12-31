package cl.streambox.tv;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public final class LabsLockStateTest {
    @Test
    public void adultAlreadyUnlockedFromAnEarlierProcessDoesNotOpenLabs() {
        LabsLockState state = new LabsLockState();

        assertFalse(state.isUnlocked(true, 0L));
    }

    @Test
    public void unlockingAdultsInThisSessionOpensLabs() {
        LabsLockState state = new LabsLockState();

        assertTrue(state.isUnlocked(true, 1L));
        assertTrue(state.isUnlocked(true, 1L));
    }

    @Test
    public void lockingLabsClosesItEvenWhileAdultsStayOpen() {
        LabsLockState state = new LabsLockState();
        assertTrue(state.isUnlocked(true, 1L));

        state.lock();

        assertFalse(state.isUnlocked(true, 1L));
        assertFalse(state.isUnlocked(true, 1L));
    }

    @Test
    public void lockingAdultsClosesLabsAndUnlockingThemReopensIt() {
        LabsLockState state = new LabsLockState();
        assertTrue(state.isUnlocked(true, 1L));

        assertFalse(state.isUnlocked(false, 2L));
        assertTrue(state.isUnlocked(true, 3L));
    }

    @Test
    public void pinForLabsDoesNotDependOnAdultState() {
        LabsLockState state = new LabsLockState();

        state.unlock();

        assertTrue(state.isUnlocked(false, 0L));
    }

    @Test
    public void aNewProcessStartsWithLabsLocked() {
        LabsLockState first = new LabsLockState();
        assertTrue(first.isUnlocked(true, 1L));

        LabsLockState restarted = new LabsLockState();

        assertFalse(restarted.isUnlocked(true, 0L));
    }
}
