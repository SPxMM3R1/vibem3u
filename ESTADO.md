# ESTADO.md — VibeM3U hoy

Qué hay **ahora** y qué falta; al cambiar algo se reemplaza lo que dejó de ser cierto. Reglas: `REGLAS.md`.

## Versión publicada

- **0.7.21** (339): normalizador con ganancia fija por canal: mide 0,8 s de audio audible y no
  la mueve más hasta cambiar de canal (sin bombeo). Incluye el modo experimental de imagen SDR.
- **0.7.20** (338): nivelación de audio más rápida al abrir o cambiar de canal: https://github.com/SPxMM3R1/vibem3u/releases/tag/v0.7.20
- **0.7.19** (337): logos por volumen visible (Guía 1.000 dp² / OSD 2.250 dp²), CHV horizontal solo en la Guía y segundas filas completas en ESPN 8/Premium y HBO.
- **0.7.18** (336): Highfly lee el host HLS de su JSON de streams; Meganoticias con token nuevo; el OSD no reanima al cambiar de canal.
- Reciente: arranque con `baseline-prof.txt` y `RecentPlaylists`, logos listos, Guía `RenderNode` por fila, Vavoo frío rápido, HBO a proporción oficial, Roboto 3 (`AppFonts`) y cierres (#110).

## Calidad de imagen experimental (0.7.21)

- Opciones › Video y audio: interruptor propio, apagado por defecto. Detalle CAS (3 niveles),
  Luz (2), Deband (2) y FSR 1.0 (hasta 1080p, solo SDR y solo al ampliar). No toca la nivelación
  de volumen. El túnel de video se desactiva mientras haya efectos activos.
- Probado en emulador: 720p→1080p con FSR activo; 1080p y TVN 1080i con FSR inactivo. Falta la
  Hisense (fluidez, entrelazados y HDR). El desentrelazado sigue dependiendo del decodificador al
  quitar el túnel.

## Fluidez medida en la Hisense (2026-11-28, ADB autorizado)

- «SmartTV 4K FFM», Android 12, MediaTek mt5896 (4 núcleos, 2,4 GB), 4K a 60 Hz dibujando
  1920×1080; cuello: GPU. Guía casi en tiempo (GPU p50 ~5 ms; tirones al rehacer la escena al
  bajar); zapeo con cuadros tarde al abrir canal (p90 48 ms; logos nuevos y GPU ~10 ms); OSD
  quieto no dibuja (0 cuadros).

## Pendiente de verificar en la TV (Hisense)

- Chromecast 4K: entrelazados (HBO 2 a ~40 de 60); rehecho en 0.7.16, falta verlo.
- Informe de la TV: `visto` (#217), cortes/hora en Lista M3U.
- Opciones sin cortes de texto (puntos 1 a 5) y título del OSD a 740 dp.
- Roboto 3 igual que en mockups (0.7.4).
- Nitidez de logos con el achicado en CPU (0.6.95).
- Highfly (Sky/Tennis/Premier/TNT) con el addon nuevo.
- Código Highfly gratuito cambiado (el anterior quedó bloqueado).
- Logos (volumen, CHV, ESPN/Premium/HBO): vistos en emulador; falta la Hisense.
- Roberto (#107/#109): resolución 25 s y arranque sin cuadro 30 s; `playbackExecutor` 2→6 + 4
  de respaldo (buscar «resolución colgada», «arranque sin imagen» y «hilos de reproducción
  saturados» en `VibeM3U-Playback`); HTTP por OkHttp con `callTimeout` (caché 60/20/180 s;
  actualizador 20 s, APK 10 min, #112).
- Que 028 y 029 no se dupliquen (no reproducido en emulador).
- Segmentos TS cortados en la TV («segmento TS incompleto aceptado» en `VibeM3U-Playback`); en
  emulador pasa siempre: pedir mirarlo.
- Aviso de mejor calidad: busca el respaldo TvVoo con principal Highfly/directa; al aceptar cambia y si falla en 20 s vuelve. Falta verlo en Hisense (`VibeM3U-Quality`).
- Que un ANR/cierre nativo se envíe como issue en el siguiente arranque con la TV vinculada
  (#110).
- RWND en vivo (#86, 0.7.01): tema real desde el slug en OSD y fila de la Guía mientras
  suena o está abierta, reemplazando el `Live` solo en la app; si la consulta falla o vence,
  vuelve el `Live`. Verificar en TV/emulador.
- Vuelta de otra app (#137) y catálogo ETag (#139), 0.7.02.
- Una lista publicada vacía (solo `#EXTM3U`) vacía la caché; la TV deja de mostrar la Lista 2 vieja.

## Ideas abiertas (no empezar sin que el usuario lo pida)

- En pausa por decisión del usuario: mascotas (Pixi y Ghosty) y animación de inicio.
- Seguir separando `MainSelector`, `MainPlayback` y `SettingsActivity` (#111).

## Entorno

- Windows; repos en `D:\Users\SP4MM3R\Documents\Proyectos IA\`; `gh` autenticado. Disco D con poco
  espacio: si un commit falla por espacio, avisar; no borrar nada del usuario.
- Emulador y SDK en `%LOCALAPPDATA%/Android/Sdk`. APK release local: `assembleRelease` y firmar
  con `apksigner` y la clave de depuración (desinstalar antes la versión oficial).
- Mockups: imagen con la Roboto del emulador; nunca Segoe UI.
- Setup de entorno (ambos repos) y glosario de la operación: `Lista M3U/docs/entorno.md` y
  `Lista M3U/docs/glosario.md`.

## Automatización

- El código lo escribe el agente a cargo; OpenCode ya no se usa (decisión del usuario) y su workflow (`.github/workflows/opencode.yml`) queda sin uso.
