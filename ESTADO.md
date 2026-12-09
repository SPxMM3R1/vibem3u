# ESTADO.md — VibeM3U hoy

Cómo está todo **ahora** y qué falta. No es un diario: al cambiar algo se reemplaza lo que dejó de
ser cierto (la historia queda en los commits y en `docs/archivo/`). Reglas: `AGENTS.md`.

## Versión publicada

- **0.7.6** (`versionCode` 315): «Promover a principal» en el selector al elegir a mano un respaldo directo (#104).
- **0.7.5** (`versionCode` 314): selector con calidad en dos líneas, acciones fijas y lo que suena abajo a la derecha como el OSD (#101).
- **0.7.4** (`versionCode` 313): Roboto 3 incluida en toda la app; AC3 en el selector; texto de HBO Family/Pop/Xtreme a tamaño oficial en el OSD.
- **0.7.3** (`versionCode` 312): Guía HBO con texto natural; OSD con título hasta 740 dp; Opciones sin textos cortados.
- **0.6.93** (`versionCode` 302), tag `v0.6.93`: el aviso de mejor calidad también busca en el respaldo TvVoo cuando la principal es Highfly o directa.
- **0.6.91** (`versionCode` 300), tag `v0.6.91`: selector de respaldos liviano y telemetría de memoria (issues #45, #42 y #43). Pendiente: probarlo con canales reales y en la Hisense.
- Contenido reciente que conviene conocer:
  - 0.6.85: perfil de arranque (`baseline-prof.txt`), `RecentPlaylists`, logos listos antes y Guía con `RenderNode` por fila.
  - 0.6.84: el logo del layout manda sobre el `tvg-logo` de la M3U y los wordmarks oscuros se
    dibujan en blanco. Pendiente en Lista M3U: logo de Golden (fila 58 aún con `GOLDEN HD` viejo).
  - 0.6.82–0.6.83: Vavoo abre rápido en frío (id live2 e índice por versión en disco); al zapear
    el cuadro del canal nuevo se dibuja antes de guardar la fuente y los logos suben a la GPU
    desde el hilo de fondo.
  - Guía: HBO Family, Pop y Xtreme van con la proporción oficial: el texto a su tamaño natural;
    las letras se achican si no entra (issues #75, #77 y #79). Xtreme conserva sus 181 filas.
  - Toda la app usa la Roboto 3 incluida (`@font/roboto`, `AppFonts`); nunca `sans-serif*`.
  - Selector: «Promover a principal» al elegir a mano un respaldo directo; pide `promote-main` a Lista M3U.
    Con `keepOldMain` el paso `swap` no es fila nueva y vence a las 24 h.

## Fluidez medida en la Hisense (2026-11-28, ADB autorizado por el usuario)

- Hisense «SmartTV 4K FFM», Android 12, MediaTek mt5896 (4 núcleos, 2,4 GB), 4K a 60 Hz dibujando a 1920 × 1080; el cuello es la GPU.
- Guía: casi siempre en tiempo (GPU p50 ~5 ms); los tirones son al rehacer la escena al bajar.
- Zapeo: cuadros tarde al abrir canal (p90 48 ms), logos nuevos y GPU (~10 ms); 0.6.82 y 0.6.85 sin medir.
- Con el OSD quieto la app no dibuja (0 cuadros): no hay redibujos innecesarios.

## Pendiente de verificar en la TV del usuario (Hisense)

- Que Opciones no corte textos (puntos 1 a 5) y el título del OSD llegue a 740 dp.
- Que la Roboto 3 incluida se vea igual que en los mockups (0.7.4).
- Nitidez de los logos con el achicado en CPU (0.6.95).
- Que ESPN 8 y Premium se vean al píxel (0.6.96).
- Selector de 0.7.5 (#101).
- Texto de abajo de HBO Family/Pop/Xtreme a tamaño oficial en el OSD (la línea «027 · …» baja si se desborda).
- Letras iguales en los 6 HBO (0.6.94).
- Roberto (#107/#109): resolución 25 s y arranque sin primer cuadro 30 s. `playbackExecutor`
  elástico (2→6) con techo de 4 hilos de respaldo; saturado registra «hilos de reproducción
  saturados» y sigue por falla normal. Caché y logos esperan con `task.get` y tiempo (topes
  totales en #112). Buscar «resolución colgada»/«arranque sin imagen»/«hilos de reproducción
  saturados» en `VibeM3U-Playback`.
- Fluidez de Guía y animaciones con 0.6.80 (p99 de interfaz 83→13 ms).
- Que las barras de avance se vean finas (aviso de actualización).
- Que 028 y 029 no aparezcan duplicados (no se reprodujo en el emulador).
- Si los segmentos TS llegan cortados en la TV (`VibeM3U-Playback`, «segmento TS incompleto aceptado»); en el emulador pasa siempre. Pedir mirarlo.
- El aviso de mejor calidad busca también el respaldo TvVoo cuando se ve la principal
  (Highfly o directa), no solo si la fuente es TvVoo; al aceptar pasa al respaldo y si falla en
  20 s vuelve a la principal. Falta verlo en la Hisense con `VibeM3U-Quality`.

## Ideas abiertas (no empezar sin que el usuario lo pida)

- En pausa por decisión del usuario: mascotas (Pixi y Ghosty) y animación de inicio.

## Entorno

- Windows; repos en `D:\Users\SP4MM3R\Documents\Codex\`; `gh` autenticado. El disco D tiene poco
  espacio: si un commit falla por espacio, avisar; no borrar nada del usuario.
- Emulador y SDK en `%LOCALAPPDATA%/Android/Sdk`. Para APK release local: `assembleRelease` y
  firmar con `apksigner` y la clave de depuración (desinstalar antes la versión oficial).
- Mockups: imagen con la Roboto del emulador; nunca Segoe UI.

## Automatización

- OpenCode (`.github/workflows/opencode.yml`, `opencode/muse-ember-1.1-free` de Zen): `/opencode` en un issue.
  Instala la última OpenCode 1.x con el token (la acción oficial moría por el límite de la API;
  la 2 no la instala el instalador v1).
