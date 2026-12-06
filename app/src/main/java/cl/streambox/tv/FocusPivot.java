package cl.streambox.tv;

/**
 * Elige el pivote horizontal con el que un texto con foco crece dentro de su columna: a la
 * izquierda si cabe hacia la derecha, a la derecha si solo cabe hacia la izquierda y a la
 * izquierda si no cabe de ninguna forma. Coordenadas en px y función pura para probar en JVM.
 */
final class FocusPivot {
    private FocusPivot() {}

    /** {@code true} cuando el pivote va a la derecha (el texto crece hacia la izquierda). */
    static boolean pivotRight(int viewStartInClip, int viewWidth, int clipWidth, float scale) {
        float grown = viewWidth * scale;
        boolean fitsRight = viewStartInClip + grown <= clipWidth;
        if (fitsRight) return false;
        boolean fitsLeft = viewStartInClip + viewWidth - grown >= 0f;
        return fitsLeft;
    }
}
