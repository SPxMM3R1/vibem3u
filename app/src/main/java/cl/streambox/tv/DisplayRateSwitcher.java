package cl.streambox.tv;

import android.content.Context;
import android.hardware.display.DisplayManager;
import android.os.SystemClock;
import android.util.Log;
import android.view.Display;
import android.view.Window;
import android.view.WindowManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Pide al sistema el modo de 50 o 60 Hz para la ventana del video. Usa
 * {@code preferredDisplayModeId} y no {@code setFrameRate}: por HDMI el cambio tiene corte, y
 * {@code setFrameRate} solo lo hace si además el usuario lo permitió en los ajustes del equipo.
 * Al salir de la app el sistema vuelve solo a su modo.
 */
final class DisplayRateSwitcher {
    private static final String TAG = "VibeM3U-Playback";
    /** Tras soltar un modo, la pantalla tarda en volver al del sistema y aún informa el anterior. */
    private static final long SETTLE_MS = 5_000L;

    private final Context context;
    private final Window window;
    private FrameRateMatcher.Mode baseMode;
    private int requestedModeId;
    private long releasedAtMs = -SETTLE_MS;

    DisplayRateSwitcher(Context context, Window window) {
        this.context = context;
        this.window = window;
    }

    /** {@link FrameRateMatcher#UNKNOWN} deja la pantalla como está. */
    void apply(int family) {
        if (family == FrameRateMatcher.UNKNOWN) return;
        Display display = display(context);
        if (display == null) return;
        List<FrameRateMatcher.Mode> modes = modes(display);
        if (requestedModeId == 0
                && SystemClock.elapsedRealtime() - releasedAtMs >= SETTLE_MS) {
            baseMode = FrameRateMatcher.find(modes, display.getMode().getModeId());
        }
        // El modo del sistema se busca por resolución y Hz: si al cambiar de frecuencia la pantalla
        // se reconecta, los números son otros y buscar el viejo haría ir y venir la imagen.
        int baseId = FrameRateMatcher.sameMode(baseMode, modes);
        request(FrameRateMatcher.chooseMode(family, modes, baseId), family);
    }

    /** Opción apagada: la pantalla vuelve al modo del sistema. */
    void release() {
        request(0, FrameRateMatcher.UNKNOWN);
    }

    private void request(int modeId, int family) {
        if (modeId == requestedModeId) return;
        if (modeId == 0) releasedAtMs = SystemClock.elapsedRealtime();
        requestedModeId = modeId;
        WindowManager.LayoutParams attributes = window.getAttributes();
        attributes.preferredDisplayModeId = modeId;
        window.setAttributes(attributes);
        Log.i(TAG, "pantalla modo=" + modeId + " canal=" + family + " Hz");
    }

    /** Para Opciones › Sistema: el equipo ofrece 50 Hz con la resolución actual. */
    static boolean deviceOffers50(Context context) {
        Display display = display(context);
        return display != null
                && FrameRateMatcher.offers50(modes(display), display.getMode().getModeId());
    }

    private static Display display(Context context) {
        DisplayManager manager = context.getSystemService(DisplayManager.class);
        return manager == null ? null : manager.getDisplay(Display.DEFAULT_DISPLAY);
    }

    private static List<FrameRateMatcher.Mode> modes(Display display) {
        List<FrameRateMatcher.Mode> modes = new ArrayList<>();
        for (Display.Mode mode : display.getSupportedModes()) {
            modes.add(new FrameRateMatcher.Mode(mode.getModeId(), mode.getPhysicalWidth(),
                    mode.getPhysicalHeight(), mode.getRefreshRate()));
        }
        return modes;
    }
}
