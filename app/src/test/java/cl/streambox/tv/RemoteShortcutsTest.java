package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.view.KeyEvent;

import org.junit.Test;

public final class RemoteShortcutsTest {

    @Test
    public void defaultMatchesToday() {
        RemoteShortcuts shortcuts = new RemoteShortcuts();

        assertDefault(shortcuts);
    }

    @Test
    public void assignSwapsWithTheButtonThatHadTheAction() {
        RemoteShortcuts shortcuts = new RemoteShortcuts();

        assertTrue(shortcuts.assign(RemoteShortcuts.Action.SOURCES, RemoteShortcuts.Button.LEFT));

        assertEquals(RemoteShortcuts.Action.SOURCES, shortcuts.actionFor(RemoteShortcuts.Button.LEFT));
        assertEquals(RemoteShortcuts.Action.GUIDE, shortcuts.actionFor(RemoteShortcuts.Button.RIGHT));
        assertEquals(RemoteShortcuts.Action.INFO, shortcuts.actionFor(RemoteShortcuts.Button.OK));
        assertEquals(RemoteShortcuts.Action.DETAIL,
                shortcuts.actionFor(RemoteShortcuts.Button.OK_DOUBLE));
        assertEquals(RemoteShortcuts.Action.SETTINGS,
                shortcuts.actionFor(RemoteShortcuts.Button.OK_HOLD));
        assertEquals(RemoteShortcuts.Action.NONE,
                shortcuts.actionFor(RemoteShortcuts.Button.PLAY_PAUSE));
        assertEquals(RemoteShortcuts.Action.ZAP,
                shortcuts.actionFor(RemoteShortcuts.Button.UP_DOWN));
        assertEquals(RemoteShortcuts.Action.ZAP,
                shortcuts.actionFor(RemoteShortcuts.Button.CHANNEL));
    }

    @Test
    public void assignNoneSwapsSoNoActionIsLost() {
        RemoteShortcuts shortcuts = new RemoteShortcuts();

        assertTrue(shortcuts.assign(RemoteShortcuts.Action.NONE, RemoteShortcuts.Button.LEFT));

        assertEquals(RemoteShortcuts.Action.NONE, shortcuts.actionFor(RemoteShortcuts.Button.LEFT));
        assertEquals(RemoteShortcuts.Action.GUIDE,
                shortcuts.actionFor(RemoteShortcuts.Button.PLAY_PAUSE));
    }

    @Test
    public void assignSameActionIsStillValid() {
        RemoteShortcuts shortcuts = new RemoteShortcuts();

        assertTrue(shortcuts.assign(RemoteShortcuts.Action.GUIDE, RemoteShortcuts.Button.LEFT));

        assertDefault(shortcuts);
    }

    @Test
    public void zapOnlyGoesOnPairsAndPairsOnlyAcceptZapOrNone() {
        RemoteShortcuts shortcuts = new RemoteShortcuts();

        assertFalse(shortcuts.assign(RemoteShortcuts.Action.ZAP, RemoteShortcuts.Button.OK));
        assertFalse(shortcuts.assign(RemoteShortcuts.Action.INFO, RemoteShortcuts.Button.UP_DOWN));
        assertFalse(shortcuts.assign(RemoteShortcuts.Action.GUIDE, RemoteShortcuts.Button.CHANNEL));
        assertFalse(shortcuts.assign(null, RemoteShortcuts.Button.LEFT));
        assertFalse(shortcuts.assign(RemoteShortcuts.Action.GUIDE, null));

        assertDefault(shortcuts);
    }

    @Test
    public void onePairKeepsZap() {
        RemoteShortcuts shortcuts = new RemoteShortcuts();

        assertTrue(shortcuts.assign(RemoteShortcuts.Action.NONE, RemoteShortcuts.Button.UP_DOWN));
        assertEquals(RemoteShortcuts.Action.NONE,
                shortcuts.actionFor(RemoteShortcuts.Button.UP_DOWN));
        assertEquals(RemoteShortcuts.Action.ZAP,
                shortcuts.actionFor(RemoteShortcuts.Button.CHANNEL));

        assertFalse(shortcuts.assign(RemoteShortcuts.Action.NONE, RemoteShortcuts.Button.CHANNEL));
        assertEquals(RemoteShortcuts.Action.ZAP,
                shortcuts.actionFor(RemoteShortcuts.Button.CHANNEL));
        assertEquals(RemoteShortcuts.Action.NONE,
                shortcuts.actionFor(RemoteShortcuts.Button.UP_DOWN));

        assertTrue(shortcuts.assign(RemoteShortcuts.Action.ZAP, RemoteShortcuts.Button.UP_DOWN));
        assertEquals(RemoteShortcuts.Action.ZAP,
                shortcuts.actionFor(RemoteShortcuts.Button.UP_DOWN));
        assertEquals(RemoteShortcuts.Action.ZAP,
                shortcuts.actionFor(RemoteShortcuts.Button.CHANNEL));
    }

    @Test
    public void buttonForKeyRecognizesAssignableKeys() {
        assertEquals(RemoteShortcuts.Button.OK,
                RemoteShortcuts.buttonForKey(KeyEvent.KEYCODE_DPAD_CENTER));
        assertEquals(RemoteShortcuts.Button.OK,
                RemoteShortcuts.buttonForKey(KeyEvent.KEYCODE_ENTER));
        assertEquals(RemoteShortcuts.Button.LEFT,
                RemoteShortcuts.buttonForKey(KeyEvent.KEYCODE_DPAD_LEFT));
        assertEquals(RemoteShortcuts.Button.RIGHT,
                RemoteShortcuts.buttonForKey(KeyEvent.KEYCODE_DPAD_RIGHT));
        assertEquals(RemoteShortcuts.Button.UP_DOWN,
                RemoteShortcuts.buttonForKey(KeyEvent.KEYCODE_DPAD_UP));
        assertEquals(RemoteShortcuts.Button.UP_DOWN,
                RemoteShortcuts.buttonForKey(KeyEvent.KEYCODE_DPAD_DOWN));
        assertEquals(RemoteShortcuts.Button.CHANNEL,
                RemoteShortcuts.buttonForKey(KeyEvent.KEYCODE_CHANNEL_UP));
        assertEquals(RemoteShortcuts.Button.CHANNEL,
                RemoteShortcuts.buttonForKey(KeyEvent.KEYCODE_CHANNEL_DOWN));
        assertEquals(RemoteShortcuts.Button.PLAY_PAUSE,
                RemoteShortcuts.buttonForKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE));
    }

    @Test
    public void buttonForKeyRejectsEverythingElse() {
        assertNull(RemoteShortcuts.buttonForKey(KeyEvent.KEYCODE_TV_INPUT));
        assertNull(RemoteShortcuts.buttonForKey(KeyEvent.KEYCODE_BACK));
        assertNull(RemoteShortcuts.buttonForKey(KeyEvent.KEYCODE_HOME));
        assertNull(RemoteShortcuts.buttonForKey(KeyEvent.KEYCODE_VOLUME_UP));
        assertNull(RemoteShortcuts.buttonForKey(KeyEvent.KEYCODE_VOLUME_DOWN));
        assertNull(RemoteShortcuts.buttonForKey(KeyEvent.KEYCODE_GUIDE));
        assertNull(RemoteShortcuts.buttonForKey(KeyEvent.KEYCODE_INFO));
        assertNull(RemoteShortcuts.buttonForKey(KeyEvent.KEYCODE_MENU));
        assertNull(RemoteShortcuts.buttonForKey(KeyEvent.KEYCODE_SETTINGS));
        assertNull(RemoteShortcuts.buttonForKey(KeyEvent.KEYCODE_MEDIA_PLAY));
        assertNull(RemoteShortcuts.buttonForKey(0));
    }

    @Test
    public void resetReturnsToDefault() {
        RemoteShortcuts shortcuts = new RemoteShortcuts();
        shortcuts.assign(RemoteShortcuts.Action.SOURCES, RemoteShortcuts.Button.LEFT);
        shortcuts.assign(RemoteShortcuts.Action.NONE, RemoteShortcuts.Button.UP_DOWN);

        shortcuts.reset();

        assertDefault(shortcuts);
    }

    @Test
    public void savedValueRoundTrips() {
        RemoteShortcuts shortcuts = new RemoteShortcuts();
        shortcuts.assign(RemoteShortcuts.Action.SOURCES, RemoteShortcuts.Button.LEFT);
        shortcuts.assign(RemoteShortcuts.Action.NONE, RemoteShortcuts.Button.UP_DOWN);

        RemoteShortcuts restored = RemoteShortcuts.fromSavedValue(shortcuts.encode());

        for (RemoteShortcuts.Button button : RemoteShortcuts.Button.values()) {
            assertEquals(button.name(), shortcuts.actionFor(button), restored.actionFor(button));
        }
    }

    @Test
    public void damagedSavedValueReadsAsDefault() {
        assertDefault(RemoteShortcuts.fromSavedValue(null));
        assertDefault(RemoteShortcuts.fromSavedValue(""));
        assertDefault(RemoteShortcuts.fromSavedValue("cualquier cosa"));
        // Acción desconocida.
        assertDefault(RemoteShortcuts.fromSavedValue(
                "OK=OTRA;OK_DOUBLE=DETAIL;OK_HOLD=SETTINGS;LEFT=GUIDE;RIGHT=SOURCES;"
                        + "PLAY_PAUSE=NONE;UP_DOWN=ZAP;CHANNEL=ZAP"));
        // Botón desconocido.
        assertDefault(RemoteShortcuts.fromSavedValue(
                "OTRO=INFO;OK_DOUBLE=DETAIL;OK_HOLD=SETTINGS;LEFT=GUIDE;RIGHT=SOURCES;"
                        + "PLAY_PAUSE=NONE;UP_DOWN=ZAP;CHANNEL=ZAP"));
        // Falta un botón.
        assertDefault(RemoteShortcuts.fromSavedValue(
                "OK=INFO;OK_DOUBLE=DETAIL;OK_HOLD=SETTINGS;LEFT=GUIDE;RIGHT=SOURCES;"
                        + "PLAY_PAUSE=NONE;UP_DOWN=ZAP"));
        // Botón repetido.
        assertDefault(RemoteShortcuts.fromSavedValue(
                "OK=INFO;OK=DETAIL;OK_HOLD=SETTINGS;LEFT=GUIDE;RIGHT=SOURCES;"
                        + "PLAY_PAUSE=NONE;UP_DOWN=ZAP;CHANNEL=ZAP"));
        // Acción repetida entre los botones sueltos.
        assertDefault(RemoteShortcuts.fromSavedValue(
                "OK=INFO;OK_DOUBLE=DETAIL;OK_HOLD=SETTINGS;LEFT=INFO;RIGHT=SOURCES;"
                        + "PLAY_PAUSE=NONE;UP_DOWN=ZAP;CHANNEL=ZAP"));
        // ZAP fuera de los pares.
        assertDefault(RemoteShortcuts.fromSavedValue(
                "OK=INFO;OK_DOUBLE=DETAIL;OK_HOLD=SETTINGS;LEFT=ZAP;RIGHT=SOURCES;"
                        + "PLAY_PAUSE=NONE;UP_DOWN=ZAP;CHANNEL=ZAP"));
        // Acción de canal en un par.
        assertDefault(RemoteShortcuts.fromSavedValue(
                "OK=INFO;OK_DOUBLE=DETAIL;OK_HOLD=SETTINGS;LEFT=GUIDE;RIGHT=SOURCES;"
                        + "PLAY_PAUSE=NONE;UP_DOWN=INFO;CHANNEL=ZAP"));
        // Ningún par conserva el zapeo.
        assertDefault(RemoteShortcuts.fromSavedValue(
                "OK=INFO;OK_DOUBLE=DETAIL;OK_HOLD=SETTINGS;LEFT=GUIDE;RIGHT=SOURCES;"
                        + "PLAY_PAUSE=NONE;UP_DOWN=NONE;CHANNEL=NONE"));
    }

    private static void assertDefault(RemoteShortcuts shortcuts) {
        assertEquals(RemoteShortcuts.Action.INFO, shortcuts.actionFor(RemoteShortcuts.Button.OK));
        assertEquals(RemoteShortcuts.Action.DETAIL,
                shortcuts.actionFor(RemoteShortcuts.Button.OK_DOUBLE));
        assertEquals(RemoteShortcuts.Action.SETTINGS,
                shortcuts.actionFor(RemoteShortcuts.Button.OK_HOLD));
        assertEquals(RemoteShortcuts.Action.GUIDE, shortcuts.actionFor(RemoteShortcuts.Button.LEFT));
        assertEquals(RemoteShortcuts.Action.SOURCES,
                shortcuts.actionFor(RemoteShortcuts.Button.RIGHT));
        assertEquals(RemoteShortcuts.Action.NONE,
                shortcuts.actionFor(RemoteShortcuts.Button.PLAY_PAUSE));
        assertEquals(RemoteShortcuts.Action.ZAP,
                shortcuts.actionFor(RemoteShortcuts.Button.UP_DOWN));
        assertEquals(RemoteShortcuts.Action.ZAP,
                shortcuts.actionFor(RemoteShortcuts.Button.CHANNEL));
    }

    @Test
    public void moveSwapsLooseButtonsAndMovesZapBetweenPairs() {
        RemoteShortcuts shortcuts = RemoteShortcuts.defaults();
        assertTrue(shortcuts.move(RemoteShortcuts.Button.LEFT, RemoteShortcuts.Button.PLAY_PAUSE));
        assertEquals(RemoteShortcuts.Action.GUIDE,
                shortcuts.actionFor(RemoteShortcuts.Button.PLAY_PAUSE));
        assertEquals(RemoteShortcuts.Action.NONE, shortcuts.actionFor(RemoteShortcuts.Button.LEFT));

        assertTrue(shortcuts.move(RemoteShortcuts.Button.UP_DOWN, RemoteShortcuts.Button.CHANNEL));
        assertEquals(RemoteShortcuts.Action.NONE,
                shortcuts.actionFor(RemoteShortcuts.Button.UP_DOWN));
        assertEquals(RemoteShortcuts.Action.ZAP,
                shortcuts.actionFor(RemoteShortcuts.Button.CHANNEL));
        assertTrue(shortcuts.move(RemoteShortcuts.Button.UP_DOWN, RemoteShortcuts.Button.UP_DOWN));
        assertEquals(RemoteShortcuts.Action.ZAP,
                shortcuts.actionFor(RemoteShortcuts.Button.UP_DOWN));

        assertFalse(shortcuts.move(RemoteShortcuts.Button.UP_DOWN, RemoteShortcuts.Button.OK));
        assertFalse(shortcuts.move(RemoteShortcuts.Button.LEFT, RemoteShortcuts.Button.CHANNEL));
    }
}
