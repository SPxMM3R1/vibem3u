package cl.streambox.tv;

import android.content.Context;

/**
 * Acceso a Opciones › Labs: misma clave y mismos intentos que los canales de adultos, pero
 * Labs queda abierto solo en memoria y entrar con su clave nunca desbloquea contenido adulto.
 * El estado de adultos se sigue por sus eventos de sesión para no acoplar la base estable a
 * Labs (ver {@link AdultChannels#sessionEvents()}).
 */
final class LabsAccess {
    private static final LabsLockState STATE = new LabsLockState();

    private LabsAccess() {
    }

    static boolean isUnlocked(Context context) {
        return STATE.isUnlocked(AdultChannels.isUnlocked(context), AdultChannels.sessionEvents());
    }

    /** Verifica la clave sin tocar el estado de los canales de adultos. Llamar fuera del hilo principal. */
    static boolean verifyPin(Context context, String pin, long nowMillis) {
        return AdultChannels.verifyPin(context, pin, nowMillis);
    }

    /** Se llama en el hilo principal después de que {@link #verifyPin} devolvió true. */
    static void unlockAfterPin() {
        STATE.unlock();
    }

    static void lock() {
        STATE.lock();
    }

    static void resetForTest() {
        STATE.resetForTest();
    }
}
