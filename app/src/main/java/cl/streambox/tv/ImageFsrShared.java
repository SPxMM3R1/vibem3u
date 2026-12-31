package cl.streambox.tv;

/** Estado compartido entre EASU y RCAS: solo se activa si el cuadro realmente se amplia. */
final class ImageFsrShared {
    volatile boolean active;
}
