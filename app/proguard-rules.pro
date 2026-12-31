-keepattributes *Annotation*
-dontwarn org.checkerframework.**

# El JNI de TinyASR resuelve los métodos nativos por el nombre exacto de la clase y del método:
# sin esta regla R8 renombra TinyAsrNative y System.loadLibrary falla en la APK release.
-keep class cl.streambox.tv.voice.TinyAsrNative { *; }
