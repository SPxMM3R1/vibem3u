# ESTADO.md — VibeM3U hoy

Cómo está todo **ahora** y qué falta. No es un diario: al cambiar algo se reemplaza lo que dejó de
ser cierto (la historia queda en los commits y en `docs/archivo/`). Reglas: `AGENTS.md`.

## Versión publicada

- **0.6.91** (`versionCode` 300), tag `v0.6.91`: selector de respaldos liviano (PR #45) y caché y telemetría de memoria del issue #42 (PR #43). Pendiente: probar el menú de señales con canales reales y en la Hisense.
- **0.6.90** (`versionCode` 299), tag `v0.6.90` al unir: ESPN 8 no mueve nada del OSD (se revirtió el desplazamiento de la 0.6.87). Su logo se mide con el lienzo de ESPN 7 (`LogoFit.STACKED`) y THE OCHO se dibuja debajo fuera de la medida (sin `clipChildren`), achicado si no cabe. La fila del logo es `OsdLogoRow` con `hasOverlappingRendering()` en false: el fundido de entrada usaba un búfer propio y recortaba THE OCHO; va sin capa de hardware (`Motion.keepUnlayered`), que también recorta. En reposo no cambia. Emulador: ESPN y el OSD en las mismas filas en 027 y 028. Sin prueba en la Hisense.
- **0.6.85** (`versionCode` 294), tag `v0.6.85` (CI en verde, sin prueba en el emulador).
- Contenido reciente que conviene conocer:
  - 0.6.85 (publicada sin prueba en el emulador): perfil de arranque
    (`baseline-prof.txt` + `profileinstaller`); Vavoo no vuelve a pedir la lista que la prueba
    liviana acaba de bajar (`RecentPlaylists`, 3 s, un uso); logos del OSD recortados en memoria
    y los de los vecinos preparados antes (salen en el primer cuadro); Guía con una `RenderNode`
    por fila (al bajar solo se graba la que entra) y sin el título doble del bloque con foco
    (la escena traía el título normal bajo el destacado translúcido; ahora se recorta ese hueco).
  - 0.6.84: el logo publicado del layout manda sobre el `tvg-logo` de la M3U y los wordmarks
    oscuros se dibujan en blanco. Pendiente en Lista M3U: el logo de Golden (la fila 58 sigue con
    el `GOLDEN HD` viejo).
  - 0.6.82–0.6.83: Vavoo abre rápido en frío (id live2 e índice por versión en disco); al zapear
    el cuadro del canal nuevo se dibuja antes de guardar la fuente y los logos suben a la GPU
    desde el hilo de fondo.
  - Selector de respaldos (0.6.91): al abrir pide solo la lista maestra y la de medios (sin
    segmentos); al enfocar una barra mide bitrate con HEAD y SPS con Range de 256 KiB; cachea
    10 min por canal + variante y cae a `backups.json` marcado «diario». Log `VibeM3U-Pulse` con
    los bytes. Falta probarlo en el emulador y en la TV.

## Fluidez medida en la Hisense (2026-11-28, ADB autorizado por el usuario)

- Hisense «SmartTV 4K FFM», Android 12, MediaTek mt5896 (4 núcleos, 2,4 GB), pantalla 4K a
  60 Hz; las apps dibujan a 1920 × 1080. El cuello de botella es la GPU y el trabajo puntual al
  abrir un canal, no la CPU de la UI.
- Guía: casi siempre en tiempo (GPU p50 ~5 ms); los tirones son al rehacer la escena al bajar.
- Zapeo: cuadros tarde por el hilo principal al abrir el canal (p90 48 ms), la subida de logos
  nuevos y la GPU (~10 ms). 0.6.82 y 0.6.85 sin medir en la TV por decisión del usuario.
- Con el OSD quieto la app no dibuja (0 cuadros): no hay redibujos innecesarios.

## Pendiente de verificar en la TV del usuario (Hisense)

- Roberto reportó que tras un rato los canales dejan de abrir o se pegan. Se acotaron `urlLocks` y
  `committedSequences` de `HttpResourceCache` (512) y `TvVooDeadVersions` (256, vencidas primero),
  y se agregó `VibeM3U-Memory` (ejecutores, hilos, memoria del sistema y heap) al abrir y cada 60 s.
  Falta una sesión en la TV para leerlo; no tocar `playbackExecutor` sin esos logs.
- Fluidez de la Guía y animaciones con 0.6.80 (p99 de interfaz 83→13 ms en el emulador).
- Que las barras de avance se vean finas (aviso de actualización).
- Que 028 y 029 no aparezcan duplicados (no se reprodujo en el emulador).
- Si los segmentos TS llegan cortados también en la TV (`VibeM3U-Playback`, «segmento TS incompleto
  aceptado»); en el emulador pasa siempre. Pedirle al usuario que lo mire.
- El aviso de mejor calidad de TvVoo ya no se rinde por búfer bajo (acepta el borde del vivo) y los
  aplazamientos son por búsqueda, sin perder las de 2 y 10 min; falta verlo en la Hisense con
  `VibeM3U-Quality`.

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
