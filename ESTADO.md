# ESTADO.md — VibeM3U hoy

Cómo está todo **ahora** y qué falta. No es un diario: al cambiar algo se reemplaza lo que dejó de
ser cierto (la historia queda en los commits y en `docs/archivo/`). Reglas: `AGENTS.md`.

## Versión publicada

- **0.7.2** (`versionCode` 311): HBO, HBO 2 y HBO Plus comparten las letras al píxel (sufijo aparte, alineado a la izquierda en OSD y Guía); la Guía revalida el logo por sesión y reemplaza el render viejo (ESPN Premium ya blanco).
- **0.6.96** (`versionCode` 305): ESPN 8 y Premium dibujan la fila exacta de ESPN 7; el texto de abajo se carga aparte y se compone sin volver a escalar la fila.
- **0.6.95** (`versionCode` 304): logos achicados en la CPU al tamaño exacto y dibujados 1:1; Android 12 no usa mipmaps.
- **0.6.94** (`versionCode` 303): HBO mide como su familia (`LogoFit`).
- **0.6.93** (`versionCode` 302), tag `v0.6.93`: el aviso de mejor calidad también busca en el respaldo TvVoo cuando la principal es Highfly o directa (PR #55); 0.6.92 dejó de rendirse por búfer bajo (PR #49). Sin prueba con Vavoo real.
- **0.6.91** (`versionCode` 300), tag `v0.6.91`: selector de respaldos liviano y telemetría de memoria (issues #45, #42 y #43). Pendiente: probarlo con canales reales y en la Hisense.
- Contenido reciente que conviene conocer:
  - 0.6.85: perfil de arranque (`baseline-prof.txt`); Vavoo reutiliza la lista de la prueba
    liviana (`RecentPlaylists`); logos del OSD y vecinos listos antes; Guía con una `RenderNode`
    por fila y sin el título doble del bloque con foco.
  - 0.6.84: el logo publicado del layout manda sobre el `tvg-logo` de la M3U y los wordmarks
    oscuros se dibujan en blanco. Pendiente en Lista M3U: el logo de Golden (la fila 58 sigue con
    el `GOLDEN HD` viejo).
  - 0.6.82–0.6.83: Vavoo abre rápido en frío (id live2 e índice por versión en disco); al zapear
    el cuadro del canal nuevo se dibuja antes de guardar la fuente y los logos suben a la GPU
    desde el hilo de fondo.
  - Guía: HBO Family, Pop y Xtreme usan las letras de HBO al píxel (issue #75); Pop y Xtreme
    piden el logo a un destino donde ningún archivo HBO se achica, para que no queden ~1 px
    más bajas (issue #77); la familia HBO se recorta con umbral 0 y Xtreme conserva sus 181
    filas. Falta verlo en la TV.

## Fluidez medida en la Hisense (2026-11-28, ADB autorizado por el usuario)

- Hisense «SmartTV 4K FFM», Android 12, MediaTek mt5896 (4 núcleos, 2,4 GB), pantalla 4K a
  60 Hz; las apps dibujan a 1920 × 1080. El cuello de botella es la GPU y el trabajo puntual al
  abrir un canal, no la CPU de la UI.
- Guía: casi siempre en tiempo (GPU p50 ~5 ms); los tirones son al rehacer la escena al bajar.
- Zapeo: cuadros tarde por el hilo principal al abrir el canal (p90 48 ms), la subida de logos
  nuevos y la GPU (~10 ms). 0.6.82 y 0.6.85 sin medir en la TV por decisión del usuario.
- Con el OSD quieto la app no dibuja (0 cuadros): no hay redibujos innecesarios.

## Pendiente de verificar en la TV del usuario (Hisense)

- Que el menú Opciones ya no corte textos (puntos 1 a 5).
- Nitidez de los logos con el achicado en CPU (0.6.95).
- Que ESPN 8 y Premium se vean al píxel (0.6.96).
- Letras iguales en los 6 HBO (0.6.94).
- Título del programa en el OSD usa hasta 740 dp; verificar en la TV.
- Roberto reportó que tras un rato los canales dejan de abrir o se pegan. Se acotaron `urlLocks` y
  `committedSequences` de `HttpResourceCache` (512) y `TvVooDeadVersions` (256, vencidas primero),
  y se agregó `VibeM3U-Memory` (ejecutores, hilos, memoria del sistema y heap) al abrir y cada 60 s.
  Falta una sesión en la TV para leerlo; no tocar `playbackExecutor` sin esos logs.
- Fluidez de la Guía y animaciones con 0.6.80 (p99 de interfaz 83→13 ms).
- Que las barras de avance se vean finas (aviso de actualización).
- Que 028 y 029 no aparezcan duplicados (no se reprodujo en el emulador).
- Si los segmentos TS llegan cortados en la TV (`VibeM3U-Playback`, «segmento TS incompleto
  aceptado»); en el emulador pasa siempre. Pedir que lo mire.
- El aviso de mejor calidad ya busca también el respaldo TvVoo cuando se ve la principal
  (Highfly o directa), no solo cuando la fuente actual es TvVoo; al aceptar se pasa al respaldo y
  si falla en 20 s vuelve a la principal. Falta verlo en la Hisense con `VibeM3U-Quality`.

## Ideas abiertas (no empezar sin que el usuario lo pida)

- En pausa por decisión del usuario: mascotas (Pixi y Ghosty) y animación de inicio.

## Entorno

- Windows; repos en `D:\Users\SP4MM3R\Documents\Codex\`; `gh` autenticado. El disco D tiene poco
  espacio: si un commit falla por espacio, avisar; no borrar nada del usuario.
- Emulador y SDK en `%LOCALAPPDATA%/Android/Sdk`. Para APK release local: `assembleRelease` y
  firmar con `apksigner` y la clave de depuración (desinstalar antes la versión oficial).
- Mockups: imagen con la Roboto del emulador; nunca Segoe UI.

## Automatización

- OpenCode Go (`.github/workflows/opencode.yml`, `deepseek-v4.1-flash`). Falta: GitHub App y
  secreto `OPENCODE_API_KEY`, ambos los hace el usuario.
