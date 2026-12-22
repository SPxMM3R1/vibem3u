package cl.streambox.tv;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;

/**
 * Atajos del control en el video directo: qué hace cada botón. Java puro, sin Android;
 * el guardado vive aparte (en {@link PlaybackPreferences}) como texto de {@link #encode()}.
 *
 * <p>Por omisión, todo hace lo mismo que antes de poder configurarlos. Asignar una acción
 * intercambia con el botón que la tenía, así ninguna se pierde; los pares de zapeo
 * (▲▼ y CH±) solo aceptan «cambiar de canal» o nada, y al menos uno conserva el zapeo.
 */
final class RemoteShortcuts {

    enum Button {
        OK,
        OK_DOUBLE,
        OK_HOLD,
        LEFT,
        RIGHT,
        PLAY_PAUSE,
        UP_DOWN,
        CHANNEL;

        boolean isPair() {
            return this == UP_DOWN || this == CHANNEL;
        }
    }

    enum Action {
        INFO,
        DETAIL,
        SETTINGS,
        GUIDE,
        SOURCES,
        ZAP,
        NONE
    }

    // Códigos de android.view.KeyEvent, repetidos para no depender de Android.
    private static final int KEY_DPAD_UP = 19;
    private static final int KEY_DPAD_DOWN = 20;
    private static final int KEY_DPAD_LEFT = 21;
    private static final int KEY_DPAD_RIGHT = 22;
    private static final int KEY_DPAD_CENTER = 23;
    private static final int KEY_ENTER = 66;
    private static final int KEY_MEDIA_PLAY_PAUSE = 85;
    private static final int KEY_CHANNEL_UP = 166;
    private static final int KEY_CHANNEL_DOWN = 167;

    private final Map<Button, Action> assignments = new EnumMap<>(Button.class);

    RemoteShortcuts() {
        reset();
    }

    private RemoteShortcuts(Map<Button, Action> values) {
        assignments.putAll(values);
    }

    static RemoteShortcuts defaults() {
        return new RemoteShortcuts();
    }

    /** Acción actual de un botón; {@code NONE} si el botón es nulo. */
    Action actionFor(Button button) {
        if (button == null) return Action.NONE;
        Action action = assignments.get(button);
        return action == null ? Action.NONE : action;
    }

    /**
     * Le da {@code action} a {@code button}. En los botones sueltos intercambia con el que
     * la tenía (ninguna acción se pierde). En los pares solo vale {@code ZAP} o {@code NONE}
     * y al menos uno de los dos conserva {@code ZAP}: el par no intercambia, porque
     * {@code ZAP} solo vive en los pares y {@code NONE} puede repetirse.
     * Una asignación no válida no cambia nada y devuelve falso.
     */
    boolean assign(Action action, Button button) {
        if (action == null || button == null) return false;
        Action current = assignments.get(button);
        if (current == action) return true;
        if (button.isPair()) {
            if (action != Action.ZAP && action != Action.NONE) return false;
            if (action == Action.NONE) {
                Button other = button == Button.UP_DOWN ? Button.CHANNEL : Button.UP_DOWN;
                if (assignments.get(other) != Action.ZAP) return false;
            }
            assignments.put(button, action);
            return true;
        }
        if (action == Action.ZAP) return false;
        Button holder = null;
        for (Button candidate : Button.values()) {
            if (!candidate.isPair() && assignments.get(candidate) == action) {
                holder = candidate;
                break;
            }
        }
        if (holder == null) return false;
        assignments.put(holder, current);
        assignments.put(button, action);
        return true;
    }

    /**
     * Pasa lo que hace {@code from} a {@code to}. Los botones sueltos se intercambian. Entre los
     * pares se muda «cambiar de canal»: queda solo en el elegido; un par sin asignar lo recupera
     * al apretarlo. Entre un par y un botón suelto no se puede, y devuelve falso.
     */
    boolean move(Button from, Button to) {
        if (from == null || to == null || from.isPair() != to.isPair()) return false;
        if (!from.isPair()) return assign(actionFor(from), to);
        if (!assign(Action.ZAP, to)) return false;
        return from == to || assign(Action.NONE, from);
    }

    /** Vuelve a los atajos de siempre. */
    void reset() {
        assignments.put(Button.OK, Action.INFO);
        assignments.put(Button.OK_DOUBLE, Action.DETAIL);
        assignments.put(Button.OK_HOLD, Action.SETTINGS);
        assignments.put(Button.LEFT, Action.GUIDE);
        assignments.put(Button.RIGHT, Action.SOURCES);
        assignments.put(Button.PLAY_PAUSE, Action.NONE);
        assignments.put(Button.UP_DOWN, Action.ZAP);
        assignments.put(Button.CHANNEL, Action.ZAP);
    }

    /**
     * Botón asignable de una tecla, o {@code null} si no lo es: solo el OK, las flechas,
     * CH± y reproducir/pausar. En especial, {@code TV_INPUT} nunca: la tele abre igual
     * su menú de entradas, igual que Atrás, Inicio y volumen quedan como están.
     */
    static Button buttonForKey(int keyCode) {
        switch (keyCode) {
            case KEY_DPAD_CENTER:
            case KEY_ENTER:
                return Button.OK;
            case KEY_DPAD_LEFT:
                return Button.LEFT;
            case KEY_DPAD_RIGHT:
                return Button.RIGHT;
            case KEY_DPAD_UP:
            case KEY_DPAD_DOWN:
                return Button.UP_DOWN;
            case KEY_CHANNEL_UP:
            case KEY_CHANNEL_DOWN:
                return Button.CHANNEL;
            case KEY_MEDIA_PLAY_PAUSE:
                return Button.PLAY_PAUSE;
            default:
                return null;
        }
    }

    /** Texto guardable: «OK=INFO;OK_DOUBLE=DETAIL;…», en el orden de {@link Button}. */
    String encode() {
        StringBuilder out = new StringBuilder();
        for (Button button : Button.values()) {
            if (out.length() > 0) out.append(';');
            out.append(button.name()).append('=').append(actionFor(button).name());
        }
        return out.toString();
    }

    /**
     * Lee un valor guardado. Uno desconocido o incoherente (botón o acción desconocidos,
     * duplicados, {@code ZAP} fuera de los pares, una acción de canal en un par o ningún
     * par con zapeo) se lee como los atajos de siempre, entero.
     */
    static RemoteShortcuts fromSavedValue(String saved) {
        if (saved == null || saved.isEmpty() || saved.length() > 512) return defaults();
        String[] parts = saved.split(";", -1);
        if (parts.length != Button.values().length) return defaults();
        Map<Button, Action> values = new EnumMap<>(Button.class);
        try {
            for (String part : parts) {
                String[] pair = part.split("=", -1);
                if (pair.length != 2) return defaults();
                Button button = Button.valueOf(pair[0]);
                Action action = Action.valueOf(pair[1]);
                if (values.put(button, action) != null) return defaults();
            }
        } catch (IllegalArgumentException unknown) {
            return defaults();
        }
        if (values.size() != Button.values().length || !isCoherent(values)) return defaults();
        return new RemoteShortcuts(values);
    }

    private static boolean isCoherent(Map<Button, Action> values) {
        EnumSet<Action> looseActions = EnumSet.noneOf(Action.class);
        boolean pairHasZap = false;
        for (Button button : Button.values()) {
            Action action = values.get(button);
            if (action == null) return false;
            if (button.isPair()) {
                if (action != Action.ZAP && action != Action.NONE) return false;
                if (action == Action.ZAP) pairHasZap = true;
            } else {
                if (action == Action.ZAP) return false;
                if (!looseActions.add(action)) return false;
            }
        }
        return pairHasZap;
    }
}
