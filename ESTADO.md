# ESTADO.md — VibeM3U hoy

Qué hay **ahora** y qué falta; al cambiar algo se reemplaza lo que dejó de ser cierto (historia
en commits y `docs/archivo/`). Reglas: `AGENTS.md`.

## Versión publicada

- **0.7.02** (320): volver de otra app no lanza la recuperación y hay vigía de «apertura perdida» a los 10 s (#137); catálogo revisado en cada `onStart` y bajado solo si cambió (ETag/304, #139).
- **0.7.01** (319): vuelta a dos dígitos; SVG de familia medidos igual que el PNG (#127) y RWND en vivo en OSD y Guía (#86).
- **0.7.9** (318): puente hacia 0.7.01.
- **0.7.8** (317): Highfly con el ID del `resolver_catalog.json` actualizado; migra el link
  viejo y recupera Sky/TNT gratis.
- **0.7.7** (316): techo de hilos, todo el HTTP por OkHttp con topes totales, informes de
  cierre a GitHub (#109–#119).
- **0.7.6** (315): «Promover a principal» al elegir a mano un respaldo directo (#104;
  `keepOldMain`: el `swap` vence a las 24 h sin fila nueva).
- Reciente que conviene conocer: arranque con `baseline-prof.txt` y `RecentPlaylists`, logos
  listos y Guía `RenderNode` por fila (0.6.85); manda el logo del layout sobre el `tvg-logo` y
  los wordmarks oscuros van en blanco (0.6.84); Vavoo frío rápido (id live2 e índice por
  versión en disco) y zapeo que pinta el cuadro antes de guardar la fuente, con logos a la GPU
  en segundo plano (0.6.82–0.6.83); HBO Family/Pop/Xtreme a proporción oficial (#75/#77/#79);
  Roboto 3 en toda la app (`@font/roboto`, `AppFonts`), nunca `sans-serif*`; cierres (#110)
  saneados, con envío a GitHub ~20 s tras el primer canal si la TV está vinculada y sin
  repetir firma en 7 días.

## En `main` sin publicar

- RWND en vivo: el tema empieza y termina a su hora real (playlist VOD del video, `gc/index.m3u8`),
  nombre oficial «Artista – Tema» de iTunes solo con coincidencia exacta (si no, el del slug),
  corrido según el atraso de lo que se ve; se muestra al tiro y se corrige al llegar la duración;
  «Después» del OSD igual que la Guía. Verificado en el emulador (2026-12-13).

## Fluidez medida en la Hisense (2026-11-28, ADB autorizado)

- «SmartTV 4K FFM», Android 12, MediaTek mt5896 (4 núcleos, 2,4 GB), 4K a 60 Hz dibujando
  1920×1080; cuello: GPU. Guía casi en tiempo (GPU p50 ~5 ms; tirones al rehacer la escena al
  bajar); zapeo con cuadros tarde al abrir canal (p90 48 ms; logos nuevos y GPU ~10 ms); OSD
  quieto no dibuja (0 cuadros). 0.6.82 y 0.6.85 sin medir.

## Pendiente de verificar en la TV (Hisense)

- Opciones sin cortes de texto (puntos 1 a 5) y título del OSD a 740 dp.
- Roboto 3 igual que en mockups (0.7.4).
- Nitidez de logos con el achicado en CPU (0.6.95).
- ESPN 8 y Premium al píxel (0.6.96).
- Highfly (Sky/Tennis/Premier/TNT) con el addon nuevo.
- Código Highfly gratuito cambiado (el anterior quedó bloqueado).
- Selector de 0.7.5 (#101).
- Texto inferior de HBO Family/Pop/Xtreme a tamaño oficial en el OSD (la línea «027 · …» baja
  si se desborda).
- Letras iguales en los 6 HBO (0.6.94).
- Roberto (#107/#109): resolución 25 s y arranque sin cuadro 30 s; `playbackExecutor` 2→6 + 4
  de respaldo (buscar «resolución colgada», «arranque sin imagen» y «hilos de reproducción
  saturados» en `VibeM3U-Playback`); HTTP por OkHttp con `callTimeout` (caché 60/20/180 s;
  actualizador 20 s, APK 10 min, #112).
- Fluidez de Guía/animaciones con 0.6.80 (p99 UI 83→13 ms).
- Barras de avance finas (aviso de actualización).
- Que 028 y 029 no aparezcan duplicados (no reproducido en emulador).
- Segmentos TS cortados en la TV («segmento TS incompleto aceptado» en `VibeM3U-Playback`); en
  emulador pasa siempre: pedir mirarlo.
- Aviso de mejor calidad: también busca el respaldo TvVoo con principal Highfly/directa; al
  aceptar cambia y si falla en 20 s vuelve. Falta verlo en Hisense (`VibeM3U-Quality`).
- Que un ANR/cierre nativo se envíe como issue en el siguiente arranque con la TV vinculada
  (#110).
- RWND en vivo (#86, 0.7.01): tema real desde el slug en OSD y fila de la Guía mientras
  suena o está abierta, reemplazando el `Live` solo en la app; si la consulta falla o vence,
  vuelve el `Live`. Verificar en TV/emulador.
- Volver de otra app sin recuperación (#137) y catálogo por ETag (#139) en la TV (0.7.02).

## Ideas abiertas (no empezar sin que el usuario lo pida)

- En pausa por decisión del usuario: mascotas (Pixi y Ghosty) y animación de inicio.
- Seguir separando `MainSelector`, `MainPlayback` y `SettingsActivity` (#111).

## Entorno

- Windows; repos en `D:\Users\SP4MM3R\Documents\Codex\`; `gh` autenticado. Disco D con poco
  espacio: si un commit falla por espacio, avisar; no borrar nada del usuario.
- Emulador y SDK en `%LOCALAPPDATA%/Android/Sdk`. APK release local: `assembleRelease` y firmar
  con `apksigner` y la clave de depuración (desinstalar antes la versión oficial).
- Mockups: imagen con la Roboto del emulador; nunca Segoe UI.
- Setup de entorno (ambos repos) y glosario de la operación: `Lista M3U/docs/entorno.md` y
  `Lista M3U/docs/glosario.md`.

## Automatización

- OpenCode (`.github/workflows/opencode.yml`, `opencode/muse-ember-1.1-free` de Zen):
  `/opencode` en un issue. Instala la 1.x con token (la acción oficial moría por límite de la
  API; la 2 no la instala el instalador v1).
