package cl.streambox.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

public final class RemoteControlLabelsTest {

    private static RemoteControlLabels.Label byCallout(
            List<RemoteControlLabels.Label> labels, RemoteControlLabels.Callout callout) {
        for (RemoteControlLabels.Label label : labels) {
            if (label.callout == callout) return label;
        }
        throw new AssertionError("sin rótulo " + callout);
    }

    @Test
    public void defaultsHisense() {
        List<RemoteControlLabels.Label> labels = RemoteControlLabels.labels(
                RemoteShortcuts.defaults(), null, false, true);

        assertEquals(7, labels.size());

        RemoteControlLabels.Label upDown = byCallout(labels, RemoteControlLabels.Callout.UP_DOWN);
        assertEquals(RemoteShortcuts.Button.UP_DOWN, upDown.button);
        assertEquals(RemoteShortcuts.Action.ZAP, upDown.action);
        assertFalse(upDown.muted);
        assertFalse(upDown.titleFocused);
        assertEquals(-1, upDown.focusedSub);
        assertFalse(upDown.pressButton);

        RemoteControlLabels.Label left = byCallout(labels, RemoteControlLabels.Callout.LEFT);
        assertEquals(RemoteShortcuts.Button.LEFT, left.button);
        assertEquals(RemoteShortcuts.Action.GUIDE, left.action);
        assertFalse(left.muted);

        RemoteControlLabels.Label back = byCallout(labels, RemoteControlLabels.Callout.BACK);
        assertNull(back.button);
        assertNull(back.action);
        assertTrue(back.muted);
        assertFalse(back.titleFocused);
        assertFalse(back.pressButton);

        RemoteControlLabels.Label right = byCallout(labels, RemoteControlLabels.Callout.RIGHT);
        assertEquals(RemoteShortcuts.Button.RIGHT, right.button);
        assertEquals(RemoteShortcuts.Action.SOURCES, right.action);
        assertFalse(right.muted);

        RemoteControlLabels.Label ok = byCallout(labels, RemoteControlLabels.Callout.OK);
        assertEquals(RemoteShortcuts.Button.OK, ok.button);
        assertEquals(RemoteShortcuts.Action.INFO, ok.action);
        assertEquals(RemoteShortcuts.Action.DETAIL, ok.doubleAction);
        assertEquals(RemoteShortcuts.Action.SETTINGS, ok.holdAction);
        assertFalse(ok.muted);
        assertEquals(-1, ok.focusedSub);

        RemoteControlLabels.Label channel = byCallout(labels, RemoteControlLabels.Callout.CHANNEL);
        assertEquals(RemoteShortcuts.Button.CHANNEL, channel.button);
        assertEquals(RemoteShortcuts.Action.ZAP, channel.action);
        assertFalse(channel.muted);

        RemoteControlLabels.Label playPause =
                byCallout(labels, RemoteControlLabels.Callout.PLAY_PAUSE);
        assertEquals(RemoteShortcuts.Button.PLAY_PAUSE, playPause.button);
        assertEquals(RemoteShortcuts.Action.NONE, playPause.action);
        assertTrue(playPause.muted);
    }

    @Test
    public void chromecastOmitsChannelAndPlayPause() {
        List<RemoteControlLabels.Label> labels = RemoteControlLabels.labels(
                null, null, false, false);

        assertEquals(5, labels.size());
        assertEquals(RemoteControlLabels.Callout.UP_DOWN, labels.get(0).callout);
        assertEquals(RemoteControlLabels.Callout.LEFT, labels.get(1).callout);
        assertEquals(RemoteControlLabels.Callout.BACK, labels.get(2).callout);
        assertEquals(RemoteControlLabels.Callout.RIGHT, labels.get(3).callout);
        assertEquals(RemoteControlLabels.Callout.OK, labels.get(4).callout);
    }

    @Test
    public void swappedShortcutsChangeTheLabels() {
        RemoteShortcuts shortcuts = RemoteShortcuts.defaults();
        // ◀ pasa a «Fuentes y calidades» (y ▶ a «Guía»); OK dos veces a «Opciones»
        // y mantener OK a «Detalle del programa»; Play/Pausa a «Información del canal»
        // (y OK a «Sin asignar»).
        assertTrue(shortcuts.assign(RemoteShortcuts.Action.SOURCES, RemoteShortcuts.Button.LEFT));
        assertTrue(shortcuts.assign(RemoteShortcuts.Action.SETTINGS,
                RemoteShortcuts.Button.OK_DOUBLE));
        assertTrue(shortcuts.assign(RemoteShortcuts.Action.INFO,
                RemoteShortcuts.Button.PLAY_PAUSE));

        List<RemoteControlLabels.Label> labels = RemoteControlLabels.labels(
                shortcuts, null, false, true);

        assertEquals(RemoteShortcuts.Action.SOURCES,
                byCallout(labels, RemoteControlLabels.Callout.LEFT).action);
        assertEquals(RemoteShortcuts.Action.GUIDE,
                byCallout(labels, RemoteControlLabels.Callout.RIGHT).action);

        RemoteControlLabels.Label ok = byCallout(labels, RemoteControlLabels.Callout.OK);
        assertEquals(RemoteShortcuts.Action.NONE, ok.action);
        assertTrue(ok.muted);
        assertEquals(RemoteShortcuts.Action.SETTINGS, ok.doubleAction);
        assertEquals(RemoteShortcuts.Action.DETAIL, ok.holdAction);

        RemoteControlLabels.Label playPause =
                byCallout(labels, RemoteControlLabels.Callout.PLAY_PAUSE);
        assertEquals(RemoteShortcuts.Action.INFO, playPause.action);
        assertFalse(playPause.muted);
    }

    @Test
    public void focusAndLearning() {
        List<RemoteControlLabels.Label> labels = RemoteControlLabels.labels(
                RemoteShortcuts.defaults(), RemoteShortcuts.Button.LEFT, false, true);
        assertTrue(byCallout(labels, RemoteControlLabels.Callout.LEFT).titleFocused);
        assertFalse(byCallout(labels, RemoteControlLabels.Callout.RIGHT).titleFocused);
        assertFalse(byCallout(labels, RemoteControlLabels.Callout.OK).titleFocused);
        assertFalse(byCallout(labels, RemoteControlLabels.Callout.LEFT).pressButton);

        labels = RemoteControlLabels.labels(RemoteShortcuts.defaults(),
                RemoteShortcuts.Button.OK_DOUBLE, false, true);
        RemoteControlLabels.Label ok = byCallout(labels, RemoteControlLabels.Callout.OK);
        assertFalse(ok.titleFocused);
        assertEquals(0, ok.focusedSub);

        labels = RemoteControlLabels.labels(RemoteShortcuts.defaults(),
                RemoteShortcuts.Button.OK_HOLD, false, true);
        ok = byCallout(labels, RemoteControlLabels.Callout.OK);
        assertFalse(ok.titleFocused);
        assertEquals(1, ok.focusedSub);

        labels = RemoteControlLabels.labels(RemoteShortcuts.defaults(),
                RemoteShortcuts.Button.LEFT, true, true);
        assertTrue(byCallout(labels, RemoteControlLabels.Callout.LEFT).pressButton);
        assertFalse(byCallout(labels, RemoteControlLabels.Callout.RIGHT).pressButton);
        assertFalse(byCallout(labels, RemoteControlLabels.Callout.OK).pressButton);

        labels = RemoteControlLabels.labels(RemoteShortcuts.defaults(),
                RemoteShortcuts.Button.OK_HOLD, true, true);
        ok = byCallout(labels, RemoteControlLabels.Callout.OK);
        assertTrue(ok.pressButton);
        assertEquals(1, ok.focusedSub);
    }

    @Test
    public void litForEachButton() {
        assertEquals(RemoteControlLabels.Lit.NONE, RemoteControlLabels.litFor(null));
        assertEquals(RemoteControlLabels.Lit.LEFT_WEDGE,
                RemoteControlLabels.litFor(RemoteShortcuts.Button.LEFT));
        assertEquals(RemoteControlLabels.Lit.RIGHT_WEDGE,
                RemoteControlLabels.litFor(RemoteShortcuts.Button.RIGHT));
        assertEquals(RemoteControlLabels.Lit.UP_DOWN_WEDGES,
                RemoteControlLabels.litFor(RemoteShortcuts.Button.UP_DOWN));
        assertEquals(RemoteControlLabels.Lit.OK_CIRCLE,
                RemoteControlLabels.litFor(RemoteShortcuts.Button.OK));
        assertEquals(RemoteControlLabels.Lit.OK_CIRCLE,
                RemoteControlLabels.litFor(RemoteShortcuts.Button.OK_DOUBLE));
        assertEquals(RemoteControlLabels.Lit.OK_CIRCLE,
                RemoteControlLabels.litFor(RemoteShortcuts.Button.OK_HOLD));
        assertEquals(RemoteControlLabels.Lit.CHANNEL_BOX,
                RemoteControlLabels.litFor(RemoteShortcuts.Button.CHANNEL));
        assertEquals(RemoteControlLabels.Lit.PLAY_BOX,
                RemoteControlLabels.litFor(RemoteShortcuts.Button.PLAY_PAUSE));
    }
}
