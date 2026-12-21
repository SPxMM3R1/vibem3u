# ESTADO.md — VibeM3U hoy

Qué hay **ahora** y qué falta; al cambiar algo se reemplaza lo que dejó de ser cierto (historia
en commits y `docs/archivo/`). Reglas: `AGENTS.md`.

## Versión publicada

- **0.7.08** (326): vuelve el diseño de 0.7.05 a pedido del usuario (#155/#156) conservando #151 y el título limpio del selector sin fuentes (#158). APK `VibeM3U-v0.7.08.apk` (3.063.384 bytes, SHA-256 `a4ff31e12f7565c50c2105944b6d90b09ef4fbf8b4d6d5107acd129d2c825983`): https://github.com/SPxMM3R1/vibem3u/releases/tag/v0.7.08
- **0.7.06–0.7.07** (324–325): rediseño implícito (reemplazado en 0.7.08); #151.
- **0.7.05** (323): lista publicada vacía reemplaza la caché (#148).
- **0.7.04** (322): informe de la TV cifrado (`SignalReports`, `TvReportCrypto`).
- **0.7.03** (321): RWND: hora real del tema y nombre de iTunes.
- Reciente: arranque con `baseline-prof.txt` y `RecentPlaylists`, logos listos, Guía `RenderNode`
  por fila, Vavoo frío rápido, HBO a proporción oficial, Roboto 3 (`AppFonts`) y cierres (#110).

## Sin publicar

- Datos técnicos: una sola línea igual en OSD y selector (bitrate de audio, 5.1/7.1, sin idioma ni punto); OSD y selector a 27 dp del borde; «Cambio automático de señal» pasa del selector a Opciones › Video y audio
- #161: borra 8 métodos y constantes sin uso.
- Zapeo rápido: la primera vista previa corta el canal anterior (negro, sin audio); verificar.
- Tope de 90 s por apertura sin primer cuadro (con respaldos y reintentos), luego pantalla de error (#170).
- Errores de reproducción en español, nunca el texto de Media3 («Source error») (#169).

- Rediseño aprobado (21 dic) en `docs/diseno/rediseno-24/`; se pasa a la app por partes.

## Fluidez medida en la Hisense (2026-11-28, ADB autorizado)

- «SmartTV 4K FFM», Android 12, MediaTek mt5896 (4 núcleos, 2,4 GB), 4K a 60 Hz dibujando
  1920×1080; cuello: GPU. Guía casi en tiempo (GPU p50 ~5 ms; tirones al rehacer la escena al
  bajar); zapeo con cuadros tarde al abrir canal (p90 48 ms; logos nuevos y GPU ~10 ms); OSD
  quieto no dibuja (0 cuadros). 0.6.82 y 0.6.85 sin medir.

## Pendiente de verificar en la TV (Hisense)

- Informe de la TV (0.7.04): que suba y `tv-reports.yml` lo procese.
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
- Vuelta de otra app (#137) y catálogo ETag (#139), 0.7.02.
- Una lista publicada vacía (solo `#EXTM3U`) vacía la caché; la TV deja de mostrar la Lista 2 vieja.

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
