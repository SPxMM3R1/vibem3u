package cl.streambox.tv.voice;

/**
 * Puente JNI con TinyASR (dkaraush/tinyasr, Apache-2.0). La librería nativa y los modelos se
 * empaquetan con la app; no se descarga nada en tiempo de ejecución.
 */
final class TinyAsrNative {
    static {
        System.loadLibrary("tinyasr_jni");
    }

    private TinyAsrNative() {
    }

    static native String version();

    /** Carga los modelos desde archivos ya descomprimidos. Devuelve 0 y deja el error en {@link #lastError()}. */
    static native long load(String asrPath, String vadPath, int threads);

    static native String lastError();

    /** Códigos de idioma del modelo, separados por coma. */
    static native String languages(long handle);

    /**
     * Reconoce una locución completa. El PCM es mono a 16 kHz en [-1, 1]; el idioma debe ser
     * uno de los del modelo. Devuelve texto UTF-8 o null si falla.
     */
    static native String transcribe(long handle, float[] pcm, String language, int beam);

    /**
     * Igual que {@link #transcribe}, con una lista corta de frases de contexto (nombres de
     * canales). TinyASR acepta hasta 32 frases; en la app se probó que no conviene pasar el
     * catálogo completo. Sin contexto equivale a {@link #transcribe}.
     */
    static native String transcribeWithContext(long handle, float[] pcm, String language,
                                              int beam, String context);

    static native void free(long handle);
}
