# TinyASR nativo para VibeM3U

Motor de reconocimiento de voz local para Labs: **TinyASR** de
[dkaraush/tinyasr](https://github.com/dkaraush/tinyasr) (Apache-2.0) compilado como biblioteca
nativa Android para `arm64-v8a`, `armeabi-v7a` y `x86_64`, con un puente JNI C propio que expone
`cl.streambox.tv.voice.TinyAsrNative` (incluido sesgo por contexto de nombres de canales).

No se usa el motor GPL de `ampl0/tinyasr`: el puente
([`tinyasr_jni.c`](../../app/src/main/cpp/tinyasr_jni.c)) es propio y enlaza contra la biblioteca
y los modelos Apache-2.0 de `dkaraush/tinyasr`.

## Revisión fijada

- Repositorio: <https://github.com/dkaraush/tinyasr>
- Commit: `c2e03f26442ab2e4b9e14c3919a85eede2f86d84`
  (`Update README.md: Zipformer mention`, 2026-12-29)
- Código: Apache-2.0 ([`LICENSE`](LICENSE)); modelos entrenados principalmente con YODAS v3
  (CC BY 3.0) y VAD de Silero (MIT). Detalle y atribuciones en [`MODELS.md`](MODELS.md).
- El código upstream no se modifica ni se vendoriza en el repo. El script clona un checkout
  disperso en una caché fuera del repo y compila `--features c-api`.

## Entregables

| ABI | Biblioteca | Bytes | SHA-256 |
|---|---|---|---:|
| `arm64-v8a` | `app/src/main/jniLibs/arm64-v8a/libtinyasr_jni.so` | 933 784 | `c9156dec205ff44892eb428bf4a43c4df386e69d2a742a1c4b382480c592fa5f` |
| `armeabi-v7a` | `app/src/main/jniLibs/armeabi-v7a/libtinyasr_jni.so` | 662 144 | `002ac92fa802cbb4a3796c50f2d76da2ee6524a430be13757fd43403f39facb8` |
| `x86_64` | `app/src/main/jniLibs/x86_64/libtinyasr_jni.so` | 1 311 080 | `e6361106961f74da45ed1c5e797f5c2af1925b2e18a0b4d831d8f2e8590df68d` |

| Asset (comprimido, tal cual upstream) | Bytes | SHA-256 |
|---|---:|---|
| `app/src/main/assets/models/en-es-it-pt.tzf.gz` | 32 201 841 | `7f2dcfcf16abd076769291aff538afa48ae08697c1ec69b90c7b9896f28b2e20` |
| `app/src/main/assets/models/silero_vad.onnx.gz` | 1 936 861 | `4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13` |

Los `.gz` se copian byte a byte desde `models/` del commit fijado: el repo los entrega
comprimidos y el código Java deja los modelos descomprimidos en `filesDir` antes de `load()`.
El JNI no descomprime nada y solo acepta los archivos ya descomprimidos.

Archivos de esta carpeta:

- [`build-android.ps1`](build-android.ps1): build reproducible (clon fijado, Rust, NDK, modelos,
  verificación ELF y hashes).
- [`LICENSE`](LICENSE): Apache-2.0 de TinyASR (código y modelos, según su README).
- [`LICENSE-CC-BY-3.0.txt`](LICENSE-CC-BY-3.0.txt) y
  [`LICENSE-silero-vad-MIT.txt`](LICENSE-silero-vad-MIT.txt); atribuciones en
  [`MODELS.md`](MODELS.md).

## API exacta

Clase `cl.streambox.tv.voice.TinyAsrNative`; los siete métodos son `static native`:

```java
static native String version();
static native long   load(String asrPath, String vadPath, int threads);
static native String lastError();
static native String languages(long handle);
static native String transcribe(long handle, float[] pcm, String language, int beam);
static native String transcribeWithContext(long handle, float[] pcm, String language, int beam,
                                            String context);
static native void   free(long handle);
```

| Método | Contrato |
|---|---|
| `version()` | `String` con la versión de API/modelos de TinyASR: `"10"` (`tinyasr_version()`). No es la versión de la app. |
| `load(asrPath, vadPath, threads)` | Rutas **absolutas a archivos reales ya descomprimidos** (`.tzf` y `.onnx`, no `.gz`). Devuelve un handle `> 0`, o `0` si falla; el motivo queda en `lastError()` (p. ej. `load: model file: cannot open`). `threads`: `0` = automático (núcleos grandes; si no se detectan, hasta 4); `1..8` explícito (`1` = sin hilos extra; se recorta a 8). |
| `lastError()` | Último error de `load`/`languages`/`transcribe`/`transcribeWithContext`/`free`, legible y en inglés de TinyASR con prefijo de contexto; `""` si la última operación tuvo éxito. Es un mensaje de proceso protegido por lock: puede leerse desde un hilo distinto al que falló. También se registra en logcat con tag `TinyAsrJni`. |
| `languages(handle)` | Códigos del modelo separados por coma, en el orden del archivo: `"en,es,it,pt"`. `null` y `lastError` si el handle no es válido. |
| `transcribe(handle, pcm, language, beam)` | `pcm` es PCM mono a 16 kHz en `float` `[-1, 1]` (el audio ya viene remuestreado). `language` es **un** código del modelo (`"es"`); una lista o un código ausente da error. `beam`: `0` = 4 por defecto, `1` = greedy, `> 1` ancho de haz; negativo = error. Devuelve texto plano UTF-8, o `null` si falla (motivo en `lastError()`). Silencio o array vacío devuelven `""`. Une las palabras con un espacio, salvo las marcadas `join` (cambios de escritura como chino/jemer); no añade párrafos ni saltos de línea porque no se carga `tinypar`. El reconocimiento es de segundo pase completo sobre el archivo, en trozos de 10 s para acotar memoria (~2–3 MiB de audio según upstream), no streaming. |
| `transcribeWithContext(handle, pcm, language, beam, context)` | Igual que `transcribe` pero sesga el segundo pase con hasta 32 frases extraídas de `context` (texto UTF-8 con nombres de canales). `null`, vacío o solo espacios equivalen a `transcribe`. Ver [Contexto de canales](#contexto-de-canales-transcribewithcontext). |
| `free(handle)` | Libera el modelo. `free(0)` no hace nada. Un handle ya liberado deja `free: invalid handle` en `lastError()`. El handle tiene contador de referencias: si hay un `transcribe` en curso, `free()` quita el handle del registro y la memoria del modelo se libera cuando termina ese `transcribe`. |

Extra: `JNI_OnLoad` devuelve `JNI_VERSION_1_6` y registra la carga en logcat. La biblioteca
exporta exactamente esas siete funciones más `JNI_OnLoad` (símbolos dinámicos); todos los demás
símbolos quedan ocultos (`-fvisibility=hidden`, `-Wl,--exclude-libs,ALL`). El `+25–37 KB` de cada
`.so` respecto a la revisión anterior es el código de sesgo de contexto de TinyASR
(`tinyasr_file_set_context` y su grafo Aho-Corasick), que antes el enlazador descartaba.

### Contexto de canales (`transcribeWithContext`)

`transcribeWithContext(handle, pcm, language, beam, context)` es igual que `transcribe` pero,
justo después de `tinyasr_file_new()` y antes del primer `push`, llama a
`tinyasr_file_set_context(f, nombres, NULL, NULL, 0.0f)`. `context` es texto UTF-8 con nombres
de canales separados por coma, punto y coma, barra vertical, tabulador, salto de línea o un
punto seguido de espacio/fin. El JNI los normaliza a frases independientes unidas por `" | "`.
`null`, cadena vacía o solo espacios equivalen a `transcribe` (sin sesgo) y devuelven el mismo
texto. Los errores usan el prefijo `transcribeWithContext:` en `lastError()`; el resto del
contrato (tipos, `beam`, `null` en fallo, `""` en silencio, handle) es el de `transcribe`.

Decisiones, con el modelo `en-es-it-pt` del commit fijado y TTS es-MX de Windows en host
x86_64:

- **Campo `title`.** `tinyasr_file_set_context` pondera `title` 2.0, `caption` 1.3 y
  `description` 1.0, y solo `title` conserva palabras de un solo token si son acrónimos o
  CamelCase. Con 11 nombres y `pon_tvn`, `title`, `caption` y `description` dieron exactamente
  la misma salida, así que se eligió `title` por su mayor peso y cobertura de acrónimos.
- **Score 0 → valor por defecto de upstream (1.3).** Es el único ajuste que no perjudicó
  ninguna frase de las 24 probadas. Subirlo cambia el comportamiento de forma abrupta: con la
  lista de 11 canales y `score` 1.3–11 la salida es idéntica a la de sin contexto; a 12–13
  `«Pon TVN.»` pasa a `«Ponte Espné.»` y a 14–15 a `«Mega Espn TVN.»`. Con frases «Pon X /
  Canal X / Ver X» a 12 acierta `«Pon TVN.»` y `«Pon ESPN.»`, pero convierte `«Pon música»` en
  `«Pon Mega.»`, `«¿Qué películas de acción hay…?»` en `«Mega Mega Mega películas…»` y
  `«¿Qué dan ahora en TVN?»` en `«Mega Mega Mega Mega Mega ahora en TVNE.»`. Por eso el JNI no
  expone un score alto y usa el valor por defecto.
- **Normalización de separadores.** TinyASR extrae bigramas de palabras adyacentes del `title`
  aunque haya una coma o un punto en medio. Con `"TVN, TVN3, Mega, CHV, Canal 13, ESPN,
  ESPN 2, HBO, TNT, Telehit, RWND"` el extractor produce 18 candidatos, 8 de ellos bigramas
  entre canales contiguos (`TVN TVN3`, `Telehit RWND`, `TVN3 Mega`, `TNT Telehit`, `Mega CHV`,
  `CHV Canal`, `ESPN ESPN`, `HBO TNT`) que puntúan más alto que los nombres sueltos. El JNI
  reemplaza los separadores por `" | "` (token de una letra que TinyASR descarta) y el mismo
  contexto produce 10 nombres sueltos sin bigramas cruzados (verificado replicando
  `extract_phrases` sobre las piezas del modelo).
- **Límites de tamaño.** TinyASR conserva como máximo 32 frases (`MAX_PHRASES`); los nombres
  extra se ordenan y se descartan dentro del motor. El JNI acepta hasta 8192 bytes UTF-8 de
  contexto (entrada); si se superan, corta en el nombre anterior y lo registra en logcat
  (`tinyasr context truncated...`). Coste de construir el grafo en host (x86_64, 4 hilos):
  11 nombres 3.9 ms; 32 → 14.6 ms; 60 → 37.8 ms; 80 → 46.2 ms; 100 → 60.7 ms; 120 → 62.7 ms.
  La transcripción de `pon_tvn` (1,8 s) tardó 78–176 ms en ese mismo host; no se midió en
  dispositivo Android (el emulador estaba ocupado).

Evidencia de transcripción (TTS es-MX `Microsoft Sabina Desktop`, 16 kHz mono; 16 muestras en
`%TEMP%\vibem3u-voice-samples` más 8 frases nuevas «Pon CHV/NatGeo/Telehit/TNT/TVN3/RWND/HBO/
Canal 13»). Con la lista de 11 nombres normalizada y score por defecto:

| Frase / audio | Sin contexto | Con contexto |
|---|---|---|
| `pon_tvn` | `Ponte VN.` | `Ponte VN.` |
| `pon_espn` | `Pone SPN.` | `Pone SPN.` |
| `pon_mega` | `Pon Mega.` | `Pon Mega.` |
| `pon_canal_tvn` | `Pone el canal TVN.` | `Pone el canal TVN.` |
| `que_dan_tvn` | `Quedan ahora en TVN.` | `Quedan ahora en TVN.` |
| `peliculas_accion_6h` | `¿Qué películas de acción hay en las próximas seis horas?` | igual |
| `pon_chv` | `Ponce HV.` | `Ponce HV.` |
| `pon_natgeo` | `Ponnat Geo.` | `Ponnat Geo.` |
| `pon_telehit` | `Pontelate.` | `Pontelate.` |
| `pon_tnt` | `Ponte NT.` | `Ponte NT.` |
| `pon_tvn3` | `Ponte VN3.` | `Ponte VN3.` |
| `pon_rwnd` / `pon_hbo` / `pon_canal13` | `Pone RWND.` / `Pon HBO.` / `Pon Canal 13.` | iguales |

Las otras 10 muestras de la carpeta también quedaron idénticas. Con `null`, vacío o espacios el
resultado coincide con `transcribe`; con coma, salto de línea, punto, `|` o `;` el JNI produce
el mismo texto normalizado (79 bytes para los 11 nombres).

Conclusión práctica: con el score por defecto el sesgo es conservador y no empeora ninguna
frase probada, pero tampoco corrige las confusiones de estas TTS (`Pon TVN` → `Ponte VN`,
`Pon ESPN` → `Pone SPN`, `Pon CHV` → `Ponce HV`, etc.). Los arreglos que sí funcionaron
requerían score 10–14 y listas pequeñas: «TVN» solo a 12–14 da `TVN.`; «TVN | Pon TVN | Canal
TVN | Ver TVN» a 12–14 da `Pon TVN.`; «ESPN | ESPN 2 | Pon ESPN | Canal ESPN» a 10–14 da
`Pon ESPN.`. Con más nombres, u otras órdenes, el mismo score alucina canales: con la lista de
11 y frases con verbo a 12, `Pon Mega` → `Pon Mega Mega Mega Mega.`, `Pon música` → `Pon Mega.`,
`Canal 104` → `Canal Canal CHV Mega.` y `Sube el volumen` → `Sube el volumen Mega.`. Incluso la
lista corta «TVN | TVN3 | ESPN | ESPN 2» con verbos a 12 da `Pon TVN.` pero rompe
`Pon música` → `Pon Espné.`; a 10 arregla `Pon ESPN.` pero deja `Pon música` en `Pon.`.

Recomendación: usar `transcribeWithContext` con una lista corta y pertinente (idealmente los
candidatos del filtro/categoría activa; ≤ 32 nombres y, para el score actual, no hace falta
pasar más de 8–12) y no confiar en él para «Pon TVN» con el catálogo completo. Pasar 80–120
nombres cuesta ~40–65 ms de grafo en host y con el score por defecto da el mismo texto que sin
contexto; además, si se pasan nombres separados solo por espacios (sin separadores del
contrato), TinyASR los trata como texto corrido y puede formar bigramas entre ellos. Si el
objetivo es corregir `Ponte VN`/`Pone SPN` de forma fiable, conviene complementarlo en Java con
emparejamiento tolerante más que subir el score. No se probó con voz humana real ni en
dispositivo Android.

### Hilos y afinidad

- `threads` se pasa a `tinyasr_set_threads()` justo después de cargar; los hilos de trabajo de
  TinyASR nacen en el primer pase y heredan la afinidad del hilo que llama.
- `transcribe()` y `transcribeWithContext()` fijan el hilo llamante a los núcleos grandes con
  `sched_setaffinity` antes del primer pase (`cpu_capacity` ≥ 90 % del máximo, heuristic de la
  cabecera de TinyASR). Es best-effort: si sysfs o `sched_setaffinity` fallan, la transcripción
  sigue. El hilo queda fijado a esos núcleos durante el resto de su vida (comportamiento
  recomendado por upstream).
- En el emulador no existe `cpu_capacity` (`big_cores=0`): con `threads=0` se usan 4 hilos (o
  los núcleos online si son menos) y el pinning es no-op. `VoiceEngine` pasa
  `min(4, availableProcessors)` explícito.

## Integración en la app

`VoiceEngine` (Java, fuera del alcance de esta tarea) prepara
`filesDir/tinyasr/en-es-it-pt.tzf` y `filesDir/tinyasr/silero_vad.onnx` y llama
`TinyAsrNative.load(asr, vad, threads)` con esas rutas. Acepta tanto un asset ya descomprimido
por el empaquetado (`models/en-es-it-pt.tzf`) como el asset comprimido
(`models/en-es-it-pt.tzf.gz`, que se descomprime en tiempo de ejecución); en este repo los
assets se entregan como `.gz`. `languages()` debe contener `"es"`.
No se tocaron `build.gradle.kts`, Java de la app, `AndroidManifest.xml` ni documentación de
`docs/`: el AGP empaqueta `app/src/main/jniLibs/<abi>/*.so` y `app/src/main/assets/models/*.gz`
por las convenciones estándar.

## Build reproducible

Requisitos (verificados en Windows 11 x64):

- PowerShell 5.1 o PowerShell 7 (`pwsh`).
- Rust **1.100.1** (`rustc 1.100.1 (20ddd0171 2026-11-25)`) y `rustup`. El script agrega los
  targets `aarch64-linux-android`, `armv7-linux-androideabi` y `x86_64-linux-android` si faltan.
  Con otro `rustc` falla salvo `-AllowOtherRust` (los hashes pueden cambiar).
- NDK **r27c** (`27.2.12479018`) en `%LOCALAPPDATA%\Android\Sdk\ndk\android-ndk-r27c` o en
  `-Ndk <ruta>`. Instalación fuera del repo:

  ```powershell
  curl.exe -L -o android-ndk-r27c-windows.zip https://dl.google.com/android/repository/android-ndk-r27c-windows.zip
  New-Item -ItemType Directory -Force -Path "$env:LOCALAPPDATA\Android\Sdk\ndk" | Out-Null
  tar.exe -xf android-ndk-r27c-windows.zip -C "$env:LOCALAPPDATA\Android\Sdk\ndk"
  ```

- `git` y acceso a GitHub para el clon disperso del commit fijado.

Desde la raíz del repo:

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File third_party\tinyasr\build-android.ps1
```

(con PowerShell 7: `pwsh -File third_party/tinyasr/build-android.ps1`). Opciones:
`-Ndk <ruta>`, `-Api 29`, `-SourceDir <cache>` (por defecto
`%TEMP%\vibem3u-tinyasr\tinyasr`), `-NoModels`, `-AllowOtherRust`, `-SkipVerify`.

El script:

1. Clona `dkaraush/tinyasr` con `--filter=blob:none --no-checkout` y `sparse-checkout` (solo
   `Cargo.toml`, `LICENSE`, `README.md`, `include/`, `src/` y los dos modelos `.gz`), hace
   checkout del commit fijado y exige checkout limpio en ese SHA.
2. Compila `libtinyasr.a` con `cargo build --release --features c-api --target <triple>`
   (target dir dentro de la caché). Para `armeabi-v7a` usa
   `RUSTFLAGS=-C target-feature=+neon`: el kernel ARMv7 de TinyASR ejecuta asm NEON sin
   condicionarlo a la feature y sin el flag el ensamblador rechaza las instrucciones. `rustc
   1.100.1` emite un warning de feature inestable para `+neon`; es esperado y no fatal. Todos
   los SoC ARMv7 que corren Android 10+ (minSdk 29) tienen NEON.
3. Compila y enlaza `tinyasr_jni.c` con el clang wrapper del NDK para API 29:
   `-shared -fPIC -O2 -std=c11 -fvisibility=hidden -Wall -Wextra -Werror`,
   `-Wl,--exclude-libs,ALL -Wl,--gc-sections -Wl,--no-undefined`, `-llog -ldl -lm`; en
   `arm64-v8a` y `x86_64` añade `-Wl,-z,max-page-size=16384` (páginas de 16 KB para Android
   15+). Después aplica `llvm-strip --strip-unneeded`.
4. Copia los dos `.gz` desde el checkout fijado a `app/src/main/assets/models/` y exige tamaño
   y SHA-256 fijados.
5. Verifica con `llvm-readelf` clase/máquina ELF, `NEEDED` permitidos, exports exactos,
   alineación de todos los segmentos `LOAD` y muestra tamaños y SHA-256.

Tiempo observado: ~3 min 17 s desde un clon disperso nuevo y compilación completa (8 núcleos);
~1 s incremental con la caché caliente. El build desde un clon nuevo produjo **los mismos
SHA-256** que el build desde la caché existente (verificado). El resultado es reproducible con
las versiones fijadas; otro compilador o NDK puede cambiar los hashes aunque el comportamiento
sea el mismo.

## Verificación

Resultados de `llvm-readelf` / `llvm-objdump` (NDK r27c):

| ABI | ELF | Máquina | Bytes | `NEEDED` | `LOAD` align | Exports dinámicos |
|---|---|---|---:|---|---:|---:|
| `arm64-v8a` | ELF64 DYN | AArch64 | 933 784 | `libc.so`, `libdl.so`, `liblog.so`, `libm.so` | `0x4000` | 8 |
| `armeabi-v7a` | ELF32 DYN | ARM (VFPv3, NEONv1) | 662 144 | `libc.so`, `libdl.so`, `liblog.so`, `libm.so` | `0x1000` | 8 |
| `x86_64` | ELF64 DYN | Advanced Micro Devices X86-64 | 1 311 080 | `libc.so`, `libdl.so`, `liblog.so`, `libm.so` | `0x4000` | 8 |

Los 8 exports son `JNI_OnLoad` y las siete funciones
`Java_cl_streambox_tv_voice_TinyAsrNative_*` (incluida `..._transcribeWithContext`). No hay
`libc++_shared.so`, `libunwind.so`, `liblog` extra ni símbolos `tinyasr_*` visibles; `.symtab`
queda eliminado por `llvm-strip`. Los `.so` no se enlazan con `libstdc++`/C++: son C + Rust
estático. `--no-undefined` habría hecho fallar el enlace ante cualquier símbolo sin resolver.

Comandos de verificación manual:

```powershell
$bin = "$env:LOCALAPPDATA\Android\Sdk\ndk\android-ndk-r27c\toolchains\llvm\prebuilt\windows-x86_64\bin"
& "$bin\llvm-readelf.exe" -h app\src\main\jniLibs\arm64-v8a\libtinyasr_jni.so
& "$bin\llvm-readelf.exe" -d app\src\main\jniLibs\arm64-v8a\libtinyasr_jni.so
& "$bin\llvm-readelf.exe" --dyn-syms --wide app\src\main\jniLibs\arm64-v8a\libtinyasr_jni.so
& "$bin\llvm-readelf.exe" -l --wide app\src\main\jniLibs\arm64-v8a\libtinyasr_jni.so
```

`build-android.ps1` repite estas comprobaciones automáticamente y falla si algo no coincide.

### Pruebas funcionales realizadas

Audio de prueba: TTS de Windows (`Microsoft Sabina Desktop`, es-MX), 12,10 s, 16 kHz mono PCM
s16. Texto original:

> Hola, bienvenidos a VibeM3U. Hoy vamos a probar el reconocimiento de voz en español. Busca el
> canal de noticias y pon el partido de fútbol.

Salida del motor (idéntica en host, emulador y con `beam=1`/`beam=4` salvo mayúsculas):

> Hola, bienvenidos a VM3U. Hoy vamos a probar el reconocimiento de voz en español. Busca el canal
> de Noticias y pone el partido de fútbol.

Las diferencias (`VibeM3U`→`VM3U`, `pon`→`pone`, mayúscula en `Noticias`) son errores normales
del reconocimiento sobre voz sintética; la frase se entiende completa y correcta.

1. **JVM de host (Windows, Temurin 17.0.21.1)**, con la clase Java real
   `TinyAsrNative.java` del repo y el `tinyasr_jni.c` compilado como DLL de host (solo prueba,
   no se versiona; Zig 0.15.2 + `libtinyasr.a` de `x86_64-pc-windows-gnu`). Resultados:
   `version()=10`; `load()` 0,5–0,9 s; `languages()=[en,es,it,pt]`; `transcribe` 12,1 s en
   0,37–0,85 s; ruta de modelo ausente → `0` + `load: model file: cannot open`; idioma `xx` →
   `null` + mensaje de idiomas válidos; audio vacío → `""`; doble `free` → `free: invalid handle`.
2. **Emulador VibeTV (Android TV API 36, x86_64, 4 vCPU, WhPX)**, APK de prueba desechable
   instalado y desinstalado después:
   - JNI directo (clase espejo con las mismas firmas): `load()` 553 ms; `transcribe(beam=4)`
     899 ms; `transcribe(beam=1)` 788 ms; mismo texto; mismas rutas de error; `free` doble
     reportado; `languages()` `"en,es,it,pt"`.
   - **`VoiceEngine` + `TinyAsrNative` reales del repo** (probado con la versión vigente que
     acepta asset plano o `.gz`; el APK de prueba solo llevaba `.gz`, así que ejercitó el
     fallback gzip): `load=true`, `estado=READY`, `version=10`, `modelo=36923569 bytes`,
     `vad=2204103 bytes`; `VoiceEngine.transcribe(..., 4)` en **0,5–1,2 s** según corrida, con
     el texto de arriba; `release()` → `estado=UNLOADED`; recarga posterior `loadAgain=true`;
     `release()` final y `REAL_TEST_OK`. En este emulador `cpu_capacity` no existe
     (`big_cores=0`), así que con `threads=0` se usaron 4 hilos y el pinning fue no-op; con
     `VoiceEngine` se pasan 4 explícitos.
3. **Contexto (`transcribeWithContext`) en host, tras esta revisión**: mismo esquema de JVM de
   host y DLL recompilada desde el `tinyasr_jni.c` actual con el modelo real (`en-es-it-pt`).
   Se probaron `context` `null`, vacío, solo espacios, y la lista de 11 canales separada por
   comas, saltos de línea, puntos, `|` y `;` (todos normalizados a 79 bytes y mismo texto);
   120 nombres (113 ms de llamada total frente a 85 ms sin contexto) y 900 nombres (8890
   caracteres → truncado a 8189 bytes de entrada, 9017 normalizados); rutas de error (handle
   inválido, `pcm` nulo, `beam` negativo, idioma `xx` → `transcribeWithContext: …`), audio
   vacío → `""`, y `transcribe` normal sigue funcionando. Resultado `CTX_HOST_TEST_OK`. La DLL
   de host y el arnés no se versionan. **No se ejecutaron las `.so` nuevas en el emulador ni en
   hardware**: la prueba de dispositivo de arriba (VoiceEngine) es de la revisión anterior; las
   `.so` actuales se verificaron con el script (ELF, NEEDED, 8 exports, alineación) y el mismo
   código C se validó en host con el modelo real.

No se probó en hardware ARM real (ni caja Android TV ni teléfono): `arm64-v8a` y `armeabi-v7a`
están verificados estáticamente (ELF, ABI, dependencias, exports, alineación) y compilan con el
mismo código; falta un smoke test en dispositivo. Tampoco se probó streaming, `tinypar`,
timestamps por palabra, otros idiomas distintos de `es` ni audios largos (>12 s). El contexto
solo se midió en host con voz sintética (ver [Contexto de canales](#contexto-de-canales-transcribewithcontext)).

## Limitaciones y pendientes

- El JNI no escribe la clase Java ni toca Gradle/manifest/UI: el lead integra
  `TinyAsrNative`/`VoiceEngine`. Las pruebas se hicieron con copias desechables fuera del repo.
- Solo se entregan tres ABIs (`arm64-v8a`, `armeabi-v7a`, `x86_64`); no `x86` (32 bits).
- El modelo incluido (`en-es-it-pt`) cubre inglés, español, italiano y portugués; la app fija
  `"es"`. No hay detección automática de idioma (`tinylid`) ni cambio de idioma.
- La API expone el segundo pase completo (`tinyasr_file_*`), no sesiones de streaming ni
  eventos de fin de turno. No se carga `tinypar`, así que no hay párrafos ni saltos de línea; el
  texto es una sola línea de palabras separadas por espacios.
- El primer uso descomprime ~37 MB de `.tzf` y ~2 MB de VAD a `filesDir` (en el emulador tardó
  ~4,6 s); después se reutilizan si el marcador `model.id` coincide. El `.gz` se queda en
  `assets`, el `.tzf`/`.onnx` en `filesDir`: ocupan ~34 MB comprimidos en el repo/APK y ~39 MB
  descomprimidos en el dispositivo, más ~120 MB de RAM de trabajo según upstream.
- `lastError()` es un único mensaje por proceso; con dos transcripciones concurrentes el último
  error gana. Los handles serializan sus propias transcripciones con un mutex.
- El pinning de `transcribe` deja el hilo llamante fijado a los núcleos grandes; si se reutiliza
  ese hilo para otra cosa, conviene tenerlo en cuenta. Es la práctica que recomienda upstream.
- `arm64-v8a`/`x86_64` quedan alineados a 16 KB; `armeabi-v7a` a 4 KB (no aplica 16 KB a 32
  bits). `armv7` requiere NEON (ver arriba).
- Un cambio de Rust o NDK puede cambiar los hashes; el script fija Rust 1.100.1 y fue validado
  con NDK r27c. La revisión de upstream queda fijada por SHA.
- `transcribeWithContext` usa el score por defecto (1.3): en las 24 muestras TTS probadas no
  cambió ninguna transcripción. Subir el score (10–14) sí arregla `Pon TVN`/`Pon ESPN` con
  listas pequeñas, pero alucina canales en otras frases; no se expone en la firma. TinyASR
  admite como máximo 32 frases de contexto (las demás se ordenan fuera) y el C API no expone
  `set_context_phrases`; el JNI tampoco añade variantes con verbo. La entrada se corta a 8192
  bytes UTF-8 y los nombres separados solo por espacios pueden formar bigramas entre sí.
