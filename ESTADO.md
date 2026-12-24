# ESTADO.md — VibeM3U hoy

Qué hay **ahora** y qué falta; al cambiar algo se reemplaza lo que dejó de ser cierto. Reglas: `REGLAS.md`.

## Versión publicada

- **0.7.11** (329): velo del OSD: https://github.com/SPxMM3R1/vibem3u/releases/tag/v0.7.11
- **0.7.10** (328): ver sus novedades.
- **0.7.09** (327): rediseño aprobado.
- **0.7.08** (326): vuelve el diseño 0.7.05 (#155/#156), con #151 y el título limpio del selector (#158).
- **0.7.06–0.7.07** (324–325): rediseño implícito (reemplazado en 0.7.08); #151.
- Reciente: arranque con `baseline-prof.txt` y `RecentPlaylists`, logos listos, Guía `RenderNode`
  por fila, Vavoo frío rápido, HBO a proporción oficial, Roboto 3 (`AppFonts`) y cierres (#110).

## Sin publicar

- Velo del OSD como el de la 0.7.08, menos alto.
- Clima: cinco ciudades fijas (`WeatherCity.PRESETS`) para elegir en Opciones › Interfaz, además
  de Automática y escribir otra. OK abre el teclado (también en Lista 1 y Lista 2); probar en la Hisense.

## Novedades de la 0.7.10

- Velos y sombras en negro puro, no azulado (`#020509`).
- Guía: logos y detalle centrados, 3 h 30; hora, fecha y clima (ciudad por IP o a mano).

## Novedades de la 0.7.09

- Datos técnicos: una sola línea en OSD y selector (bitrate de audio, 5.1/7.1, sin idioma ni punto); «Cambio automático» pasa a Opciones › Video y audio
- Atajos del control editables en Opciones › Interfaz; por defecto, igual que hoy.
- #161: borra 8 métodos y constantes sin uso.
- Zapeo rápido: la primera vista previa corta el canal anterior (negro, sin audio); verificar.
- Tope de 90 s por apertura sin primer cuadro (con respaldos y reintentos), luego pantalla de error (#170).
- Errores de reproducción en español, nunca el texto de Media3 («Source error») (#169).
- Rediseño aprobado: completo (OSD, detalle, Guía, selector, ventanas, error, avisos,
  «Conectando» y Opciones). Canales se guarda al encender o apagar, sin «Guardar».
  Letras con su ancho real y sin kerning si llevan interletrado (`AppFonts.exact`).

## Fluidez medida en la Hisense (2026-11-28, ADB autorizado)

- «SmartTV 4K FFM», Android 12, MediaTek mt5896 (4 núcleos, 2,4 GB), 4K a 60 Hz dibujando
  1920×1080; cuello: GPU. Guía casi en tiempo (GPU p50 ~5 ms; tirones al rehacer la escena al
  bajar); zapeo con cuadros tarde al abrir canal (p90 48 ms; logos nuevos y GPU ~10 ms); OSD
  quieto no dibuja (0 cuadros). 0.6.82 y 0.6.85 sin medir.

## Pendiente de verificar en la TV (Hisense)

- Informe de la TV: `visto` (#217, sin publicar), cortes/hora en Lista M3U.
- Opciones sin cortes de texto (puntos 1 a 5) y título del OSD a 740 dp.
- Roboto 3 igual que en mockups (0.7.4).
- Nitidez de logos con el achicado en CPU (0.6.95).
- Highfly (Sky/Tennis/Premier/TNT) con el addon nuevo.
- Código Highfly gratuito cambiado (el anterior quedó bloqueado).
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

- Windows; repos en `D:\Users\SP4MM3R\Documents\Proyectos IA\`; `gh` autenticado. Disco D con poco
  espacio: si un commit falla por espacio, avisar; no borrar nada del usuario.
- Emulador y SDK en `%LOCALAPPDATA%/Android/Sdk`. APK release local: `assembleRelease` y firmar
  con `apksigner` y la clave de depuración (desinstalar antes la versión oficial).
- Mockups: imagen con la Roboto del emulador; nunca Segoe UI.
- Setup de entorno (ambos repos) y glosario de la operación: `Lista M3U/docs/entorno.md` y
  `Lista M3U/docs/glosario.md`.

## Automatización

- El código lo escribe el agente a cargo; OpenCode ya no se usa por decisión del usuario. Su workflow
  (`.github/workflows/opencode.yml`) queda sin uso.
