# Labs, voz e imagen experimental

Detalle de Labs en 0.7.23. Reglas vigentes: `REGLAS.md` §9; arquitectura general: `AGENTS.md`.
Labs es la 8.ª pestaña de Opciones y todo lo suyo está apagado por defecto; la imagen conserva
sus claves `image_quality_*` y se movió desde «Video y audio».

## Acceso y sesión

- `LabsAccess` guarda el desbloqueo solo en memoria. La clave se valida con
  `AdultChannels.verifyPin(context, pin, now)` (PBKDF2, mismos intentos y bloqueo de 30 s) sin
  tocar `unlocked`: entrar a Labs no desbloquea los canales de adultos.
- `LabsLockState` sigue `AdultChannels.sessionEvents()`: cerrar la app, «Bloquear Labs» o
  bloquear adultos cierra Labs. Si Labs estaba abierto al bloquear adultos, la pestaña se cierra.
- `SettingsActivity` añade `tab_labs`/`tab_page_labs` al final, con foco propio y PIN automático
  al entrar si Labs está bloqueado. El diálogo reutiliza el keypad de adultos.
- `LabsSettings` sobre el mismo `SharedPreferences` de Opciones:
  - `labs_voice_enabled` (maestro, false), `labs_voice_respond` (TTS, false);
  - `labs_voice_channels`, `labs_voice_controls`, `labs_voice_guide` (familias, true);
  - `labs_voice_activation`: 0 En pantalla, 1 Botón de voz, 2 Mantén Play/Pausa;
  - `image_quality_*`: `enabled`, `scale`, `detail`, `light`, `deband`.
- «Restablecer Labs» borra solo esas claves; «Bloquear Labs» cierra la sesión. Nada de esto toca
  listas, canales ni ajustes normales.

### Lógica de los interruptores

- **Voz (maestro):** apagado deshabilita y atenúa «Responder en voz», «Probar búsqueda por voz»,
  «Tecla de activación» y «Funciones de voz»; «Diagnóstico del micrófono» sigue disponible. La
  preferencia guardada de las funciones se conserva y vuelve al encender el maestro.
- **Responder en voz:** depende del maestro de voz y de que el TTS esté disponible; si no, se
  muestra deshabilitado y apagado. No controla el reconocimiento ni las demás funciones.
- **Funciones de voz:** tres interruptores independientes (Canales y zapeo; Reproducción y Guía;
  Consultas de la guía), habilitados solo con el maestro de voz encendido; cada uno se guarda al
  instante y bloquea sus acciones con «Esa función está apagada en Labs.».
- **Imagen (maestro):** apagado deshabilita y atenúa los botones de efecto; se conserva la
  selección guardada de cada uno.
- **Escalado, Detalle, Luz y Deband:** independientes entre sí. Escalado en Apagado no bloquea
  Detalle: CAS se aplica igual (en emulador, FSR Apagado + Detalle Normal + Luz Suave + Deband
  Auto → «sin FSR (no amplía) · efectos=3»). FSR solo se aplica si el video es más chico que la
  salida; en 1080p nativo no amplía y Detalle sigue activo.

## Voz

- `VoicePlaybackSession` es un `KeyDialog` modal sobre el video (`dialog_voice.xml`) con
  push-to-talk: se abre, se mantiene OK (o el botón de voz) y al soltar se transcribe. Muestra
  estado, nivel, transcripción, lista navegable de resultados (▲▼ y OK) y avisos; no tiene
  escucha permanente. El permiso `RECORD_AUDIO` se pide la primera vez.
- `VoiceEngine` carga TinyASR nativo bajo demanda si `VoiceRecorder`/`VoiceEngine` tienen éxito;
  el modelo no se carga si el maestro de voz está apagado. `VoicePlaybackSession` verifica el
  maestro tanto al abrir como al ejecutar.
- Familias (`LabsSettings.voiceFamilyEnabled`): Canales y zapeo (zapeo, siguiente/anterior,
  filtros), Reproducción y Guía (volumen, mute, Guía, subtítulos, fuentes, Opciones), Consultas
  de la guía (EPG por canal, ahora, género). `UNKNOWN` no se bloquea: muestra «No entendí ese
  pedido». Una familia apagada no ejecuta nada y muestra «Esa función está apagada en Labs.».
- Activación (`LabsSettings.KEY_ACTIVATION`):
  - **En pantalla**: «Probar búsqueda» en Labs abre `MainActivity` y el panel;
  - **Botón de voz**: `KEYCODE_VOICE_ASSIST`/`ASSIST`/`SEARCH` abre el panel (o PTT directo);
  - **Mantén Play/Pausa**: con Labs desbloqueado y voz encendida, 400 ms de Play/Pausa abren el
    panel en PTT; soltar antes conserva el toque corto de siempre. Con el panel abierto,
    Play/Pausa se consume.
- El parser (`voice/VoiceCommandParser`) es puro y está cubierto por JUnit; `VoiceChannelIndex`
  arma el índice de canales (excluye adultos) y `VoiceGenres`/`VoiceCategories` mapean géneros y
  categorías EPG. `VoiceText` normaliza y `SpanishNumbers` entiende números hablados.
- Consultas de guía: `EPG_CHANNEL`/`EPG_NOW` usan el canal pedido o el que suena; una pregunta
  abierta de género («¿qué películas de acción hay?») no se ata al canal actual y busca en una
  ventana por defecto de 6 h. Las ventanas explícitas («próximas 2 horas», «en 1 hora») se
  respetan. Los resultados saltan al canal/programa elegido.
- TTS: `VoiceTts` prefiere una voz española offline del sistema; si no la hay, acepta una voz
  española del sistema que use red. Si no hay motor TTS ni voz española utilizable, usa un
  respaldo en línea que descarga MP3 de Google Translate TTS con OkHttp y lo reproduce con
  `MediaPlayer` por trozos de hasta 180 caracteres (`VoiceTtsText`). El respaldo se anuncia como
  «Voz TTS: Disponible (en línea)» y solo se activa con «Responder en voz» encendido. Al
  respaldo solo va el texto de la respuesta, nunca el audio del micrófono. Mientras habla baja
  el volumen del reproductor y lo restaura; `stop()`/`close()` cancelan descarga y reproducción.
  El endpoint en línea no es oficial y puede fallar según red/país; si falla, la respuesta
  queda en pantalla. `VoiceTts.probe` usa un `TextToSpeech` temporal que cierra al terminar:
  comprobar disponibilidad no deja el motor enlazado. Cada respuesta recrea el motor del
  sistema y lo libera al recibir `onDone`/`onError`/`onStop`; `releaseEngine()` cierra motor,
  sonda y locución al salir de Opciones o bloquear Labs sin borrar el estado comprobado.

### TinyASR y modelos

- Motor: [dkaraush/tinyasr](https://github.com/dkaraush/tinyasr), Apache-2.0, revisión
  `c2e03f26442ab2e4b9e14c3919a85eede2f86d84`. El JNI es propio
  (`app/src/main/cpp/tinyasr_jni.c`); no se vendoriza el código Rust. Detalle de compilación,
  licencias, hashes y API exacta en `third_party/tinyasr/README.md` y `MODELS.md`.
- `.so` en `app/src/main/jniLibs/{armeabi-v7a,arm64-v8a,x86_64}/libtinyasr_jni.so`; el Chromecast
  4K y el Pentonic 700 son de 32 bits, por eso `armeabi-v7a` es obligatorio.
- `libtinyasr_jni.so` se carga recién al abrir una sesión de voz o la prueba real; desbloquear
  Labs o mostrar su pestaña solo comprueba el ABI. `VoiceEngine` trabaja con leases: el modelo
  se libera cuando no queda ninguna sesión activa, incluso si una se cierra durante la carga.
- Modelos en `app/src/main/assets/models/`: `en-es-it-pt.tzf.gz` (≈32,2 MB comprimido, ≈36,9 MB
  descomprimido) y `silero_vad.onnx.gz` (≈1,9 MB). `VoiceEngine` los descomprime a `filesDir` la
  primera vez; el JNI solo recibe rutas ya descomprimidas.
- `proguard-rules.pro` debe conservar `cl.streambox.tv.voice.TinyAsrNative` (`-keep class ... { *; }`).
- `TinyAsrNative.transcribeWithContext` existe y está documentado, pero **no se usa en la app**:
  con la lista completa de canales el sesgo útil degrada otras frases («Pon Mega» por «Pon
  música», etc.). El parser sigue cubriendo los casos conocidos; no volver a activar contexto sin
  una prueba que no empeore las demás órdenes.
- Límite conocido: «Pon TVN» puede oírse «Ponte VN» y «Pon ESPN» «Pone SPN»; «Pon Mega», «pon
  música», zapeo por número y las consultas de EPG funcionan. El modelo se entrenó con YODAS
  (CC BY 3.0) y Silero VAD (MIT).

## Imagen

- `ImageQuality` y los shaders de `MainPlayback` no cambiaron de semántica; «Normal» pasó a
  llamarse «Apagado» (`image_scale_normal`) y el escalado queda Apagado | FSR (EASU+RCAS) cuando
  el video es más chico que la salida. Detalle (CAS), Luz y Deband conservan sus «Apagado» y se
  eligen por separado. El bloque se incluye solo en Labs; ya no está en «Video y audio».
- Con cualquier efecto activo se desactiva el modo túnel de video; los canales HDR no se
  procesan. Solo SDR y salida ≤1080p. El desentrelazado B2.2 (GL) queda pendiente.

## Pruebas

- JUnit: `LabsSettingsTest`, `LabsLockStateTest`, `ImageQualityTest`, `VoiceTtsTextTest`,
  `VoiceLeaseTrackerTest` y todo `voice.*` (parser, índice de canales, géneros, categorías,
  números, texto). Guía:
  `MainGuideEpgRefreshTest` y `RewindNowPlayingTest`.
- Emulador `VibeTV`: se desbloqueó Labs con la clave de prueba, se encendieron voces, se probó
  apagar una familia (aviso correcto), hold Play/Pausa (~0,4 s), consulta de género y consulta
  «¿Qué dan en TVN?». Con PCM inyectado en builds debug se verificó la respuesta de TTS: con
  Google TTS del sistema sonó la respuesta; con el paquete TTS deshabilitado, Labs mostró
  «Voz TTS: Disponible (en línea)» y la respuesta se reprodujo con `MediaPlayer` (AudioTrack y
  NuPlayer iniciados). También se comprobó el foco de la columna derecha, el apagado en cascada
  de los hijos de voz y la independencia FSR/Detalle.
- La prueba en Hisense (micrófono del control, TTS audible, hold real) sigue pendiente.
