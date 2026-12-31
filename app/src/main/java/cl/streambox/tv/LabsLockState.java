package cl.streambox.tv;

/**
 * Estado en memoria del candado de Labs. Java puro para poder probarlo sin Android.
 *
 * <p>Reglas:
 * <ul>
 *   <li>Entrar a Labs con la clave solo abre Labs; no abre los canales de adultos.</li>
 *   <li>Desbloquear canales de adultos en esta sesión también abre Labs.</li>
 *   <li>Bloquear Labs lo cierra aunque los canales de adultos sigan abiertos.</li>
 *   <li>Bloquear los canales de adultos cierra también Labs.</li>
 *   <li>Un adultos ya desbloqueado de una sesión anterior no abre Labs por sí solo: al iniciar
 *       el proceso se vuelve a pedir la clave.</li>
 * </ul>
 */
final class LabsLockState {
    private boolean unlocked;
    /**
     * Los eventos de adultos empiezan en cero al iniciar el proceso. Así un adultos que venía
     * desbloqueado de una ejecución anterior no abre Labs: solo un cambio de esta sesión lo hace.
     */
    private long seenAdultEvents;

    synchronized boolean isUnlocked(boolean adultsUnlocked, long adultEvents) {
        if (adultEvents != seenAdultEvents) {
            seenAdultEvents = adultEvents;
            unlocked = adultsUnlocked;
        }
        return unlocked;
    }

    synchronized void unlock() {
        unlocked = true;
    }

    synchronized void lock() {
        unlocked = false;
    }

    synchronized void resetForTest() {
        unlocked = false;
        seenAdultEvents = 0L;
    }
}
