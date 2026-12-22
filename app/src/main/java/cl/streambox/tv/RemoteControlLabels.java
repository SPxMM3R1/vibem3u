package cl.streambox.tv;

import java.util.ArrayList;
import java.util.List;

/**
 * Rótulos y encendido del dibujo del control (pura, sin Android): qué acción
 * corresponde a cada botón según {@link RemoteShortcuts}, qué línea lleva el
 * foco y qué parte del control se enciende. La vista
 * {@link RemoteControlView} solo pinta lo que esto decide y traduce cada
 * {@link RemoteShortcuts.Action} a su texto de {@code strings.xml}.
 */
final class RemoteControlLabels {

    /** Renglones con rótulo, en el orden del mockup. */
    enum Callout {
        UP_DOWN,
        LEFT,
        BACK,
        RIGHT,
        OK,
        CHANNEL,
        PLAY_PAUSE
    }

    /** Parte del control que se enciende con el foco (sin contar el modo aprender). */
    enum Lit {
        NONE,
        LEFT_WEDGE,
        RIGHT_WEDGE,
        UP_DOWN_WEDGES,
        OK_CIRCLE,
        CHANNEL_BOX,
        PLAY_BOX
    }

    static final class Label {
        final Callout callout;
        /** Botón del renglón; {@code null} en Atrás, que no es asignable. */
        final RemoteShortcuts.Button button;
        /**
         * Acción del título (▲▼, ◀, ▶, OK) o de debajo del título (CH, Play/Pausa);
         * {@code null} en Atrás.
         */
        final RemoteShortcuts.Action action;
        /** Solo en OK: acción del «Dos veces: …». */
        final RemoteShortcuts.Action doubleAction;
        /** Solo en OK: acción del «Mantener: …». */
        final RemoteShortcuts.Action holdAction;
        /** Título apagado (Atrás, o acción {@code NONE}). */
        final boolean muted;
        final boolean titleFocused;
        /** Sub-línea de OK con el foco: 0 = «Dos veces», 1 = «Mantener», -1 = ninguna. */
        final int focusedSub;
        /** Aprendiendo y este es el atajo elegido: va «Aprieta un botón…» debajo. */
        final boolean pressButton;

        private Label(Callout callout, RemoteShortcuts.Button button,
                RemoteShortcuts.Action action, RemoteShortcuts.Action doubleAction,
                RemoteShortcuts.Action holdAction, boolean muted, boolean titleFocused,
                int focusedSub, boolean pressButton) {
            this.callout = callout;
            this.button = button;
            this.action = action;
            this.doubleAction = doubleAction;
            this.holdAction = holdAction;
            this.muted = muted;
            this.titleFocused = titleFocused;
            this.focusedSub = focusedSub;
            this.pressButton = pressButton;
        }
    }

    private RemoteControlLabels() {}

    /**
     * Rótulos del control: siempre ▲▼, ◀, Atrás, ▶ y OK; CH y Play/Pausa solo
     * en el control Hisense. {@code focused} puede ser {@code null} (ninguno).
     */
    static List<Label> labels(RemoteShortcuts shortcuts, RemoteShortcuts.Button focused,
            boolean learning, boolean hisense) {
        RemoteShortcuts values = shortcuts == null ? RemoteShortcuts.defaults() : shortcuts;
        List<Label> labels = new ArrayList<>();
        labels.add(row(Callout.UP_DOWN, RemoteShortcuts.Button.UP_DOWN, values, focused, learning));
        labels.add(row(Callout.LEFT, RemoteShortcuts.Button.LEFT, values, focused, learning));
        labels.add(new Label(Callout.BACK, null, null, null, null, true, false, -1, false));
        labels.add(row(Callout.RIGHT, RemoteShortcuts.Button.RIGHT, values, focused, learning));
        labels.add(okRow(values, focused, learning));
        if (hisense) {
            labels.add(row(Callout.CHANNEL, RemoteShortcuts.Button.CHANNEL, values, focused, learning));
            labels.add(row(Callout.PLAY_PAUSE, RemoteShortcuts.Button.PLAY_PAUSE, values, focused, learning));
        }
        return labels;
    }

    private static Label row(Callout callout, RemoteShortcuts.Button button,
            RemoteShortcuts shortcuts, RemoteShortcuts.Button focused, boolean learning) {
        RemoteShortcuts.Action action = shortcuts.actionFor(button);
        boolean titleFocused = focused == button;
        return new Label(callout, button, action, null, null,
                action == RemoteShortcuts.Action.NONE, titleFocused, -1,
                learning && titleFocused);
    }

    private static Label okRow(RemoteShortcuts shortcuts, RemoteShortcuts.Button focused,
            boolean learning) {
        RemoteShortcuts.Action action = shortcuts.actionFor(RemoteShortcuts.Button.OK);
        int focusedSub = focused == RemoteShortcuts.Button.OK_DOUBLE ? 0
                : focused == RemoteShortcuts.Button.OK_HOLD ? 1 : -1;
        boolean titleFocused = focused == RemoteShortcuts.Button.OK;
        return new Label(Callout.OK, RemoteShortcuts.Button.OK, action,
                shortcuts.actionFor(RemoteShortcuts.Button.OK_DOUBLE),
                shortcuts.actionFor(RemoteShortcuts.Button.OK_HOLD),
                action == RemoteShortcuts.Action.NONE, titleFocused, focusedSub,
                learning && (titleFocused || focusedSub >= 0));
    }

    /** Parte que se enciende con el foco, fuera del modo aprender. */
    static Lit litFor(RemoteShortcuts.Button focused) {
        if (focused == null) return Lit.NONE;
        switch (focused) {
            case LEFT:
                return Lit.LEFT_WEDGE;
            case RIGHT:
                return Lit.RIGHT_WEDGE;
            case UP_DOWN:
                return Lit.UP_DOWN_WEDGES;
            case OK:
            case OK_DOUBLE:
            case OK_HOLD:
                return Lit.OK_CIRCLE;
            case CHANNEL:
                return Lit.CHANNEL_BOX;
            case PLAY_PAUSE:
                return Lit.PLAY_BOX;
            default:
                return Lit.NONE;
        }
    }
}
