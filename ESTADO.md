# ESTADO.md — VibeM3U hoy

Cómo está todo **ahora** y qué falta. No es un diario: al cambiar algo se reemplaza lo que dejó de
ser cierto (la historia queda en los commits y en `docs/archivo/`). Reglas: `AGENTS.md`.

## Versión publicada

- **0.6.84** (`versionCode` 293), tag `v0.6.84`. La app se actualiza sola desde GitHub Releases.
- Contenido reciente que conviene conocer:
  - 0.6.84: el logo publicado del layout (`logoPath`/`logoOverride`) manda sobre el `tvg-logo`
    de la M3U; los wordmarks monocromáticos oscuros se dibujan en blanco (Discovery ya con su
    wordmark). Pendiente en Lista M3U: publicar el logo actualizado de Golden; su fila 58 sigue
    apuntando al `GOLDEN HD` viejo (`logos/lista2/765f1257f5fd.png`) y el nuevo
    `logos/catalogue/golden-mx.png` ya existe.
  - 0.6.83: Vavoo abre rápido en frío. Guarda en disco el id live2 de cada versión (abre sin
    índice) y el índice reducido ya normalizado; las expresiones se compilan una vez; si un
    dominio de `/live/resolve` no contesta en 0,8 s se pregunta al siguiente a la vez. Emulador,
    DAZN F1 tras abrir la app: de 15 s a 3,1 s para resolver (18 → 5,9 s hasta la imagen); solo
    con índice en disco 5,0 s; id guardado muerto 5,6 s; primera vez tras instalar 9,2 s. Con la
    app abierta sigue en ~3 s (pedir enlace + lista + 32 KB, en serie).
  - 0.6.82: al zapear, el cuadro con el canal nuevo en el OSD se dibuja antes de guardar el
    canal y armar la fuente; los logos quedan subidos a la GPU desde el hilo de fondo. Se quitó
    la sombra difusa que aparecía arriba a la izquierda del OSD (la sombra del reloj se ubicaba
    con coordenadas de su columna desde la 0.6.80).
  - 0.6.81: las animaciones de vistas chicas usan capa de hardware mientras duran (en la Hisense,
    cuadros tarde al zapear de 316 a 234 de 600).
  - 0.6.80: en el OSD, mientras no hay datos técnicos el reloj/fecha queda abajo (a la altura de
    la fila de audio) y sube animado al aparecer las dos filas.
  - 0.6.79: OSD técnico sin los rótulos VIDEO/AUDIO (solo los datos).
  - 0.6.78: Guía con `RenderNode` (fluidez), barras finas de 1 dp,
    menos trabajo en el hilo principal al cambiar de canal.
  - 0.6.77: Vavoo solo por `live2`; búsqueda de mejor calidad con todas las copias y listas HLS
    cortadas toleradas; se borraron MediaFlow y el modo clásico.
  - 0.6.72–0.6.74: catálogo liviano (`data/app-layout.json`), guía guardada más rápida, solo los
    vecinos directos se precalientan.

## Fluidez medida en la Hisense (2026-11-28, ADB autorizado por el usuario)

- Hisense «SmartTV 4K FFM», Android 12, MediaTek mt5896 (4 núcleos, 2,4 GB), pantalla 4K a
  60 Hz; las apps dibujan a 1920 × 1080. El cuello de botella es la GPU y el trabajo puntual al
  abrir un canal, no la CPU de la UI.
- Guía: casi siempre en tiempo (GPU p50 ~5 ms); los tirones son al rehacer la escena al bajar.
- Zapeo: cuadros tarde por el hilo principal ocupado al abrir el canal (p90 48 ms), por la subida
  de imágenes nuevas (logo) y por la GPU (~10 ms). La 0.6.82 reparte la apertura en dos cuadros
  y prepara el logo; falta medirla en la TV (solo si el usuario lo pide).
- Con el OSD quieto la app no dibuja (0 cuadros): no hay redibujos innecesarios.

## Pendiente de verificar en la TV del usuario (Hisense)

- Fluidez de la Guía y de las animaciones con la 0.6.80 (en el emulador mejoró: hilo de interfaz
  p99 de 83 a 13 ms al mover el foco).
- Que las barras de avance se vean finas (aviso de actualización).
- Que 028 y 029 no aparezcan duplicados (no se reprodujo en el emulador).
- Si los segmentos TS llegan cortados también en la TV (`adb logcat -s VibeM3U-Playback`, línea
  «segmento TS incompleto aceptado»); en el emulador pasa siempre. Pedirle al usuario que lo
  mire; no conectarse a la TV.

## Ideas abiertas (no empezar sin que el usuario lo pida)

- En pausa por decisión del usuario: mascotas (Pixi y Ghosty) y animación de inicio.

## Entorno

- Windows; repos en `D:\Users\SP4MM3R\Documents\Codex\`; `gh` autenticado. El disco D tiene poco
  espacio: si un commit falla por espacio, avisar; no borrar nada del usuario.
- Emulador y SDK en `%LOCALAPPDATA%/Android/Sdk`. Para APK release local: `assembleRelease` y
  firmar con `apksigner` y la clave de depuración (desinstalar antes la versión oficial).
- Mockups: imagen con la Roboto del emulador; nunca Segoe UI.
