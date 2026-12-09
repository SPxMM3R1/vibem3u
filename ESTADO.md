# ESTADO.md — VibeM3U hoy

Cómo está todo **ahora** y qué falta. No es un diario: se reemplaza lo que dejó de ser cierto
(historia en commits y `docs/archivo/`). Reglas: `AGENTS.md`.

## Versión publicada

- **0.7.7** (`versionCode` 316): techo de hilos, todo el HTTP por OkHttp con topes totales, informes de cierre a GitHub (#109–#119).
- **0.7.6** (`versionCode` 315): «Promover a principal» en el selector al elegir a mano un respaldo directo (#104).
- **0.7.5** (`versionCode` 314): selector con calidad en dos líneas, acciones fijas y lo que suena abajo a la derecha como el OSD (#101).
- **0.7.4** (`versionCode` 313): Roboto 3 incluida en toda la app; AC3 en el selector; texto de HBO Family/Pop/Xtreme a tamaño oficial en el OSD.
- **0.6.93** (`versionCode` 302), tag `v0.6.93`: el aviso de mejor calidad también busca en el respaldo TvVoo cuando la principal es Highfly o directa.
- **0.6.91** (`versionCode` 300), tag `v0.6.91`: selector liviano y telemetría de memoria (#45/#42/#43). Pendiente: canales reales e Hisense.
- Contenido reciente que conviene conocer:
  - 0.6.85: perfil de arranque (`baseline-prof.txt`), `RecentPlaylists`, logos listos y Guía `RenderNode` por fila.
  - 0.6.84: manda el logo del layout sobre el `tvg-logo`; wordmarks oscuros van en blanco.
    Pendiente en Lista M3U: logo de Golden (fila 58 aún con `GOLDEN HD` viejo).
  - 0.6.82–0.6.83: Vavoo abre rápido en frío (id live2 e índice por versión en disco); al zapear
    se pinta el cuadro antes de guardar la fuente y los logos suben a la GPU en segundo plano.
  - Guía: HBO Family, Pop y Xtreme a proporción oficial (texto natural; se achica si no entra, #75/#77/#79). Xtreme: 181 filas.
  - Roboto 3 incluida en toda la app (`@font/roboto`, `AppFonts`); nunca `sans-serif*`.
  - Selector: «Promover a principal» al elegir un respaldo directo (`promote-main`); con `keepOldMain`, `swap` vence a las 24 h sin fila nueva.
  - Cierres (#110): `CrashReports` guarda el informe saneado al caer (Java) y lee ANR/nativo
    al arrancar; ~20 s tras el primer canal, `CrashReportSender` lo envía a GitHub si la TV
    está vinculada (sin repetir firma en 7 días). Log «informe de cierre enviado #N».

## Fluidez medida en la Hisense (2026-11-28, ADB autorizado por el usuario)

- Hisense «SmartTV 4K FFM», Android 12, MediaTek mt5896 (4 núcleos, 2,4 GB), 4K a 60 Hz dibujando a 1920 × 1080; el cuello es la GPU.
- Guía: casi siempre en tiempo (GPU p50 ~5 ms); los tirones son al rehacer la escena al bajar.
- Zapeo: cuadros tarde al abrir canal (p90 48 ms), logos nuevos y GPU (~10 ms); 0.6.82 y 0.6.85 sin medir.
- Con el OSD quieto no dibuja (0 cuadros).

## Pendiente de verificar en la TV del usuario (Hisense)

- Que Opciones no corte textos (puntos 1 a 5) y el título del OSD llegue a 740 dp.
- Roboto 3 incluida igual que en mockups (0.7.4).
- Nitidez de los logos con el achicado en CPU (0.6.95).
- Que ESPN 8 y Premium se vean al píxel (0.6.96).
- Selector de 0.7.5 (#101).
- Texto de abajo de HBO Family/Pop/Xtreme a tamaño oficial en el OSD (la línea «027 · …» baja si se desborda).
- Letras iguales en los 6 HBO (0.6.94).
- Roberto (#107/#109): resolución 25 s, arranque sin cuadro 30 s; `playbackExecutor` 2→6 + 4
  de respaldo. Buscar «resolución colgada», «arranque sin imagen» y «hilos de reproducción
  saturados» en `VibeM3U-Playback`. Todo el HTTP ya va por OkHttp con `callTimeout`:
  caché 60/20/180 s y actualizador 20 s / APK 10 min (#112).
- Fluidez de Guía/animaciones con 0.6.80 (p99 UI 83→13 ms).
- Barras de avance finas (aviso de actualización).
- Que 028 y 029 no aparezcan duplicados (no se reprodujo en el emulador).
- Si los segmentos TS llegan cortados en la TV (`VibeM3U-Playback`, «segmento TS incompleto aceptado»); en el emulador pasa siempre. Pedir mirarlo.
- El aviso de mejor calidad también busca el respaldo TvVoo con principal Highfly/directa; al
  aceptar cambia y si falla en 20 s vuelve. Falta verlo en Hisense (`VibeM3U-Quality`).
- Que un ANR/cierre nativo se envíe como issue en el siguiente arranque con la TV vinculada (#110).

## Ideas abiertas (no empezar sin que el usuario lo pida)

- En pausa por decisión del usuario: mascotas (Pixi y Ghosty) y animación de inicio.
- Seguir separando `MainSelector`, `MainPlayback` y `SettingsActivity` (#111).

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
