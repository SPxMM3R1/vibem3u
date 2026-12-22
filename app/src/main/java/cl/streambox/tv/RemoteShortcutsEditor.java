package cl.streambox.tv;

import android.os.Handler;
import android.os.Looper;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.View;

import java.util.Locale;

/**
 * Atajos del control en Opciones › Interfaz: mueve el foco entre los rótulos de
 * {@link RemoteControlView}, aprende el botón nuevo y guarda. OK sobre un rótulo pide un botón;
 * ese botón se queda con lo que hacía el rótulo elegido y se intercambian. Atrás cancela.
 */
final class RemoteShortcutsEditor {
    /** Espera del segundo OK para distinguir «OK» de «dos veces». */
    private static final long DOUBLE_PRESS_MS = 400L;

    private static final RemoteShortcuts.Button[] LEFT_COLUMN = {
            RemoteShortcuts.Button.UP_DOWN, RemoteShortcuts.Button.LEFT};
    private static final RemoteShortcuts.Button[] RIGHT_COLUMN = {
            RemoteShortcuts.Button.RIGHT, RemoteShortcuts.Button.OK,
            RemoteShortcuts.Button.OK_DOUBLE, RemoteShortcuts.Button.OK_HOLD,
            RemoteShortcuts.Button.CHANNEL, RemoteShortcuts.Button.PLAY_PAUSE};

    private final RemoteControlView view;
    private final PlaybackPreferences preferences;
    private final Runnable leaveUp;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private RemoteShortcuts shortcuts;
    private RemoteControlView.Model model = RemoteControlView.Model.CHROMECAST;
    private RemoteShortcuts.Button selected = RemoteShortcuts.Button.LEFT;
    private View leaveLeft;
    private boolean learning;
    private boolean okDown;
    private boolean okTapped;
    /** Tecla ya atendida: sus repeticiones y su soltada no hacen nada más. */
    private int spentKey = KeyEvent.KEYCODE_UNKNOWN;
    private final Runnable singleOk = () -> {
        okTapped = false;
        learn(RemoteShortcuts.Button.OK);
    };

    RemoteShortcutsEditor(RemoteControlView view, PlaybackPreferences preferences, Runnable leaveUp) {
        this.view = view;
        this.preferences = preferences;
        this.leaveUp = leaveUp;
        shortcuts = preferences.getRemoteShortcuts();
        view.setShortcuts(shortcuts);
        view.setOnFocusChangeListener((ignored, focused) -> {
            if (!focused) stopLearning();
            view.setFocusedButton(focused ? selected : null);
        });
        refreshModel();
    }

    /** El control conectado puede cambiar con Opciones abierta. */
    void refreshModel() {
        String name = null;
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice device = InputDevice.getDevice(id);
            String text = device == null || device.getName() == null
                    ? "" : device.getName().toLowerCase(Locale.ROOT);
            if (text.contains("hisense") || text.contains("smartrc") || text.contains("smart rc")) {
                show(RemoteControlView.Model.HISENSE,
                        view.getContext().getString(R.string.remote_control_hisense_name));
                return;
            }
            if (text.contains("chromecast")) {
                name = view.getContext().getString(R.string.remote_control_chromecast_name);
            }
        }
        if (android.os.Build.MANUFACTURER.toLowerCase(Locale.ROOT).contains("hisense")) {
            show(RemoteControlView.Model.HISENSE,
                    view.getContext().getString(R.string.remote_control_hisense_name));
            return;
        }
        if (name == null && android.os.Build.MODEL.toLowerCase(Locale.ROOT).contains("chromecast")) {
            name = view.getContext().getString(R.string.remote_control_chromecast_name);
        }
        show(RemoteControlView.Model.CHROMECAST, name != null ? name
                : view.getContext().getString(R.string.remote_control_generic_name));
    }

    private void show(RemoteControlView.Model next, String name) {
        model = next;
        if (!isShown(selected)) selected = RemoteShortcuts.Button.LEFT;
        view.setModel(next, name);
        if (view.isFocused()) view.setFocusedButton(selected);
    }

    void restoreDefaults() {
        shortcuts = RemoteShortcuts.defaults();
        preferences.rememberRemoteShortcuts(shortcuts);
        view.setShortcuts(shortcuts);
    }

    /** Entra desde la columna izquierda; ◀ vuelve a {@code from}. */
    void enter(View from) {
        leaveLeft = from;
        selected = RemoteShortcuts.Button.LEFT;
        view.requestFocus();
    }

    /** Atrás mientras aprende: cancela sin salir de Opciones. */
    boolean cancelLearning() {
        if (!learning) return false;
        stopLearning();
        return true;
    }

    /** Verdadero si la tecla era del dibujo del control. */
    boolean dispatchKey(KeyEvent event) {
        int key = event.getKeyCode();
        boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
        if (key == spentKey && (!down || event.getRepeatCount() > 0)) {
            if (!down) spentKey = KeyEvent.KEYCODE_UNKNOWN;
            return true;
        }
        if (!view.isFocused()) return false;
        RemoteShortcuts.Button button = RemoteShortcuts.buttonForKey(key);
        if (button == null) {
            if (!learning || isSystemKey(key)) return false;
            if (down) view.setRejected(true);
            return true;
        }
        if (learning) {
            if (button == RemoteShortcuts.Button.OK) {
                learnOk(event, down);
            } else if (down) {
                spentKey = key;
                learn(button);
            }
            return true;
        }
        if (button == RemoteShortcuts.Button.OK) {
            if (down && event.getRepeatCount() == 0) {
                okDown = true;
            } else if (!down && okDown) {
                okDown = false;
                startLearning();
            }
            return true;
        }
        if (!down) return true;
        switch (key) {
            case KeyEvent.KEYCODE_DPAD_UP:
                move(-1);
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
                move(1);
                break;
            case KeyEvent.KEYCODE_DPAD_LEFT:
                if (isIn(RIGHT_COLUMN, selected)) select(RemoteShortcuts.Button.LEFT);
                else if (event.getRepeatCount() == 0 && leaveLeft != null) leaveLeft.requestFocus();
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
                if (isIn(LEFT_COLUMN, selected)) select(RemoteShortcuts.Button.RIGHT);
                break;
            default:
                break;
        }
        return true;
    }

    /** Atrás cancela y el volumen sigue siendo volumen; lo demás se responde con el aviso. */
    private static boolean isSystemKey(int key) {
        return key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_ESCAPE
                || key == KeyEvent.KEYCODE_VOLUME_UP || key == KeyEvent.KEYCODE_VOLUME_DOWN
                || key == KeyEvent.KEYCODE_VOLUME_MUTE;
    }

    private void learnOk(KeyEvent event, boolean down) {
        if (down && event.getRepeatCount() == 0) {
            okDown = true;
        } else if (down && okDown) {
            // Mantener OK: se reconoce en la primera repetición, igual que sobre el video.
            handler.removeCallbacks(singleOk);
            okTapped = false;
            okDown = false;
            spentKey = event.getKeyCode();
            learn(RemoteShortcuts.Button.OK_HOLD);
        } else if (!down && okDown) {
            okDown = false;
            handler.removeCallbacks(singleOk);
            if (okTapped) {
                okTapped = false;
                learn(RemoteShortcuts.Button.OK_DOUBLE);
            } else {
                okTapped = true;
                handler.postDelayed(singleOk, DOUBLE_PRESS_MS);
            }
        }
    }

    private void startLearning() {
        learning = true;
        view.setRejected(false);
        view.setLearning(true);
    }

    private void stopLearning() {
        handler.removeCallbacks(singleOk);
        okTapped = false;
        okDown = false;
        learning = false;
        view.setRejected(false);
        view.setLearning(false);
    }

    private void learn(RemoteShortcuts.Button button) {
        if (!learning) return;
        if (!isShown(button) || !shortcuts.move(selected, button)) {
            view.setRejected(true);
            return;
        }
        preferences.rememberRemoteShortcuts(shortcuts);
        view.setShortcuts(shortcuts);
        stopLearning();
        select(button);
    }

    private void move(int delta) {
        RemoteShortcuts.Button[] column = isIn(LEFT_COLUMN, selected) ? LEFT_COLUMN : RIGHT_COLUMN;
        int index = 0;
        while (column[index] != selected) index++;
        int next = index + delta;
        if (next < 0) {
            leaveUp.run();
        } else if (next < column.length && isShown(column[next])) {
            select(column[next]);
        }
    }

    private void select(RemoteShortcuts.Button button) {
        selected = button;
        view.setFocusedButton(button);
    }

    /** CH y Play/Pausa solo están rotulados en el control Hisense. */
    private boolean isShown(RemoteShortcuts.Button button) {
        return model == RemoteControlView.Model.HISENSE
                || button != RemoteShortcuts.Button.CHANNEL
                && button != RemoteShortcuts.Button.PLAY_PAUSE;
    }

    private static boolean isIn(RemoteShortcuts.Button[] column, RemoteShortcuts.Button button) {
        for (RemoteShortcuts.Button item : column) if (item == button) return true;
        return false;
    }
}
