# AGENTS.md — VibeM3U

App Android TV (`cl.streambox.tv`, Media3/ExoPlayer) que reproduce lo que publica el repo
[Lista M3U](https://github.com/SPxMM3R1/lista-m3u). Reglas compartidas de ambos proyectos
(identidad, EPG, logos, catálogo, versiones): `Lista M3U/REGLAS.md`; mandan sobre todo lo demás.

## Protocolo (obligatorio)

- El usuario cambia de proveedor de IA sin aviso: todo lo que otro agente necesite va en este
  repo, nunca solo en el chat. Al empezar lee este archivo, `ESTADO.md` y `REGLAS.md`.
- Con cada cambio, en el mismo commit: `ESTADO.md` (estado actual y pendientes) y, si cambió una
  regla, un comando o una prueba esperada, este archivo. **Sin diario**: la historia la cuentan
  los commits; no se agregan fechas, mediciones ni datos de publicación que no sean una regla.
  `DocsSizeTest` falla si estos archivos pasan su tope.
- `CLAUDE.md`, `GEMINI.md` y `.github/copilot-instructions.md` solo apuntan aquí; `opencode.json`
  carga este archivo y `ESTADO.md`. No se agregan reglas en ellos.
- Detalle viejo (por qué se decidió algo): `docs/archivo/` (`AGENTS-hasta-2026-11-28.md`,
  `ESTADO-hasta-2026-11-28.md`). Solo se consulta si hace falta; no se actualiza.

## El usuario

- Responder en español de Chile, tuteando. Ser proactivo: ejecutar lo pedido hasta el final.
- **Diseño**: todo cambio visual va primero como mockup; se implementa solo con «aplícalo» (o
  «publica» tras un mockup). Línea oficial «Flotante minimalista»: ver `DISENO.md`. Sin relleno
  para ocupar espacio.
- Antes de decir que un canal «no funciona», comprobarlo más de una vez y decir «en este momento».
- Nunca force push ni reescribir historia; nada destructivo sin confirmación; nunca tokens ni URL
  firmadas en el repo, JSON públicos o logs.
- No conectarse por ADB a la TV del usuario (Hisense): diagnosticar en el emulador o preguntar.

## Límites

- No modificar Lista M3U desde este checkout; un commit por repositorio.
- La identidad de un canal es `catalogKey`/`tvg-id`; URL, slugs y hojas de proveedor rotan.
- Orden, números, visibilidad, logos y nombres se cambian publicando desde el editor de Lista
  M3U, no en la app. La TV nunca edita el catálogo: solo deja `data/app-requests/*.json`
  (`trash`, `promote-backup`) que Lista M3U aplica.
- Credenciales (GitHub, Highfly Premium) solo cifradas con Android Keystore; URL y tokens de
  sesión solo en RAM.
- Cierres (#110): `CrashReports` en `filesDir/crash` (≤12 KB, 3); issue en `SPxMM3R1/vibem3u` solo con la TV vinculada, ~20 s tras el 1.er canal, firma 7 días, ≤3/día, borrado tras 5 fallos.
- Informe de la TV (0.7.04): `SignalReports` + `SignalReportSender`, cifrado con `TvReportCrypto` a `lista-m3u/data/tv-reports/`; pública en `tv-reports-public.pem`, privada en el secreto `TV_REPORTS_PRIVATE_KEY`.

## Arquitectura

- Pantalla principal en capas: `MainState` (campos, constantes, utilidades) ← `MainPlayback`
  (reproductor, apertura, resolución, recuperación, calidad) ← `MainOverlays` (carga, OSD, logo,
  avisos, error) ← `MainGuide` ← `MainSelector` («Fuentes y calidades») ← `MainActivity` (ciclo
  de vida, listas, EPG, catálogo, teclas, Opciones). Código nuevo en la capa de su tema. Un
  método que una capa usa y otra superior implementa se declara `abstract` en `MainState`.
- Lint de Media3: `MainActivity` es API inestable; otras clases no leen sus constantes (van en
  clases propias como `LogoFit`). Marcar `@UnstableApi`/`@OptIn` solo en la clase que lo usa.
- Las piezas puras del selector viven en `SelectorPulseModel`, `SelectorLabels` y `SelectorViews`.
- Opciones: una página por `res/layout/settings_page_*.xml`; pestañas desde `tabIds`/`pageIds`;
  usar `providersTab`/`updatesTab`, no constantes fijas. Los interruptores se guardan al instante.
- Contratos: `docs/osd-hilos.md` (hilos y superficies del OSD), `docs/contrato-resolutores.md`,
  `docs/receta-resolutores-v1.md`, `docs/contrato-tvvoo-m3u.md`. El contrato
  `app/src/test/resources/contracts/layout-provider-rows.json` es copia exacta del de Lista M3U.

## Catálogo, listas y EPG

- Autoridad de canales: `data/app-layout.json` de Lista M3U (layout sin filas borradas); si falla,
  `channel-editor-layout.json`. La primera lista se muestra solo con el catálogo aplicado.
  Límites: 8 MiB y 25.000 filas. No usar `String.matches` ni crear `Matcher` por texto al leerlo.
- Catálogo y JSON publicados se revisan en cada `onStart` y cada 30 min, con `If-None-Match`
  (ETag en `<archivo>.etag`): un 304 no baja nada y un documento igual no rearma la lista.
- Solo hay Lista 1 y Lista 2, cada una con dirección e interruptor; la Lista 2 viene precargada y
  apagada. La app solo recuerda canales de Lista 1 y pide primero su EPG.
- Respaldos: `backupTvVoo`, `preferredM3u` y `backupm3u` (≤16) en el layout; `backups.json` hasta
  24 por canal (`PublishedDirectBackups.MAX_PER_CHANNEL`); lo que pase el tope nunca se prueba.
- EPG: se descarga al disco con huella SHA-256 (nunca a un `byte[]`), tope 64 MB, acepta gzip y
  `data-guide-of` (guías compartidas). La instantánea guardada no se vuelve a normalizar
  (`EpgProgramme.fromSnapshot`). La combinación corre en `epgMergeExecutor`.
- Logos: `ChannelLogoCache` ≥ 2× los logos publicados; `LogoFit` recorta y aplica tamaño óptico;
  `EXACT_FAMILIES` (ESPN, TNT Sports, Eurosport) miden igual; `-uhd` = normal + caja UHD. El logo
  del layout publicado (`logoPath`/`logoOverride`) manda sobre el `tvg-logo` de la M3U; los
  wordmarks monocromáticos oscuros se dibujan en blanco para que se vean sobre el OSD/Guía.

## Reproducción

- Vavoo/TvVoo: `VavooSessionClient` usa solo el índice público `live2/index` y `/live/resolve`
  (la vía firmada `mediahubmx-*` está muerta y se borró; no volver a agregarla sin probar que
  funciona). Si Vavoo falla, revisar los commits recientes de TvVoo y streamvix. Al abrir basta la
  primera copia de cada versión; la búsqueda de calidad y el selector piden todas. `TvVooFastRace`
  abre con la versión del editor o la primera aceptada. Enlaces del CDN (IP o dominio rotativo,
  `/sunshine/`) por HTTP, se guardan 8 min; conservar el esquema que entrega el proveedor.
  `VavooLive2Store` guarda en disco solo datos públicos (id live2 por versión, 24 h; índice
  reducido): nunca URL resueltas ni tokens. Nada de `String.replaceAll` por entrada del índice.
- `HlsStreamValidator` reutiliza una vez, hasta 3 s, la lista raíz que bajó la prueba liviana
  (`RecentPlaylists`) cuando la prueba completa pide el mismo enlace con los mismos encabezados.
- Highfly abre primero el enlace de `data/highfly-live.json`; Premium va antes que la gratuita y
  un 401/403 de Premium no se reintenta.
- Highfly gratis usa el addon con ID de `resolver_catalog.json`; el link sin ID devuelve «Please reinstall».
- `ResolverCatalog` rechaza todo el catálogo si un host no está en su lista permitida: agregar el
  host en el mismo cambio. Motores: tvn, meganoticias, tvvoo, highfly.
- RWND en vivo (#86): solo para `RewindTV.cl@SD`, la app consulta en segundo plano la media
  playlist pública `rewindmusic.cl/senal/m3u/playlist.m3u8` (nunca las APIs con sesión) mientras
  suena, al abrir la Guía y al dibujar/enfocar su fila con datos &gt;20 s (`RewindNowPlaying`).
  El tema actual/siguiente reemplaza el `Live` solo en OSD y Guía; si falla o vence, vuelve el
  `Live`. Título desde el slug capitalizado, sin descripción.
- Recuperación: 3 intentos (2/5/10 s); un corte en los primeros 15 s reconecta la misma señal y
  la segunda vez pasa al respaldo (`EarlyStallPolicy`). El vigía mira el progreso del
  decodificador (`getVideoDecoderCounters`), válido también en modo túnel.
- Topes duros: la resolución tiene 25 s, el arranque de Media3 30 s sin primer cuadro y la
  apertura completa 90 s en total; al vencer se registra «resolución colgada»/«arranque sin
  imagen» y se sigue por reintentos/respaldo.
  `playbackExecutor` es elástico (2→6) con techo de 4 hilos de respaldo (total 10); saturado
  registra «hilos de reproducción saturados» y falla normal. Las esperas de `HttpResourceCache`
  y `ChannelLogoCache` usan `task.get` con tiempo. Tras ≥30 s en segundo plano, al volver se
  descartan las conexiones ociosas de `SharedHttpClient` en un hilo de fondo.
- Todo HTTP va por OkHttp derivado de `SharedHttpClient`, con `callTimeout` total por pedido
  (60 s texto/JSON/M3U, 20 s logos, 180 s EPG; actualizador 20 s y APK 10 min); no volver a
  `HttpURLConnection`.
- Aviso de mejor calidad: se programa desde `markPlaybackStarted`; exige `measureSustained`
  (2 segmentos ≥1,5× tiempo real, con un reintento); si el cambio falla en 20 s vuelve atrás.
- `TsAudioFilterDataSource` envuelve toda fuente: solo edita tipo y CRC de la PMT; acepta segmentos
  TS ≥90 % completos. `TokenHttpClient` acepta listas HLS cortadas hasta su última línea completa
  (los nodos de Vavoo las cortan); cualquier otra respuesta cortada es error.
- Selector de respaldos: al abrir solo la lista maestra y la de medios (nunca un segmento
  completo); el bitrate medido va al enfocar (HEAD + Range 256 KiB) y se cachea 10 min por canal
  + variante. Un solo hilo, cancelable al cerrar.
- Solo los vecinos directos se precalientan (`NeighborPrefetch`); no precargar video de vecinos.
- Al perder el foco se libera el reproductor completo: todo código fuera de la reproducción
  tolera `player == null`.
- `Mp2AudioRenderer` va al final de los renderers; nivelación de volumen a −22 dB RMS ponderado.
- BACK: no agregar comparaciones con `KEYCODE_BACK` (lint); los paneles usan
  `markBackConsumedByPanel`. Red en el hilo principal prohibida también al salir.

## Interfaz y rendimiento

- Un solo estilo (el clásico se borró). Diálogos = «escena» (`SceneDialog`). Barras de avance con
  `Widget.VibeM3U.LineProgress` (1 dp); nunca la barra estándar de Android.
- Guía (`EpgGuideView`): escena estática en un `RenderNode` con capa en la GPU, detalle en otro
  `RenderNode`, apertura animando solo `setTranslationY` de nodos grabados. Nada de `Bitmap` por
  software, `Shader`, `Date`, `StaticLayout` ni `ellipsize` por cuadro; al cambiar contenido,
  `invalidateScene()`. Cada fila visible va en su propia `RenderNode` (`rowNode`/`rowKey`): todo
  dato nuevo que cambie lo que dibuja `drawRow` entra en `rowKey`. La escena se dibuja sin el
  hueco del bloque con foco (ahí van fondo y bloque sin texto); el bloque lo pinta `drawLiftedFocus`.
  Medir con `dumpsys gfxinfo <pkg> framestats` sobre una APK release (el recuento de cuadros
  tarde del emulador varía mucho entre corridas).
- OSD: datos técnicos en dos filas (VIDEO y AUDIO); Opciones › Información de la señal lee
  `signalVideoSummary`/`signalCodecSummary`. No agregar trabajo por cuadro a la UI.
  `OsdScrimView` sigue a la hora y al logo; rehace sus degradados solo si cambia la altura.
- Zapeo: `playChannel` deja en el primer cuadro solo lo visual; guardar el canal y
  `resolveAndPlay` van en `openPendingChannel` (post tras el dibujo, con control de generación).
  El reproductor viejo se detiene al instante. Logos con `LogoFit.trimForDisplay` (sube a la GPU
  en el hilo de fondo); los ya recortados quedan en `osdReadyLogos` y `prefetchNeighborLogos`
  prepara los del anterior y el siguiente solo desde la caché local (nunca red).
- Perfil de arranque: `app/src/main/baseline-prof.txt` (reglas por paquete) lo instala
  `profileinstaller`. Una librería nueva que se use al abrir o zapear suma su paquete ahí.
- Fuente: Roboto 3 incluida (`@font/roboto`, `_medium`, `_light`; en código `AppFonts`); nunca
  `sans-serif*` ni `Typeface.DEFAULT`. Se regenera con `tools/fonts/build-roboto.sh`. Un `TextView` nuevo pasa por `AppFonts.exact`.
- Textos dentro de filas enfocables: color con estado (`ColorStateList`), no colores fijos.
- `Motion.run` pone capa de hardware solo a vistas de hasta ¼ de la pantalla mientras animan; una
  capa casi de pantalla completa empeora la Hisense. Medir fluidez en la TV con la variante
  experimental (paquete aparte, sin tocar la app ni los ajustes del usuario) y desinstalarla al
  terminar; ADB a la TV solo con permiso del usuario.

## Pruebas y publicación

- Ramas: al unir un PR se borra su rama (`opencode/*` incluidas); `backup/*` se conserva; las viejas sin PR, tag `archivo/<rama>`.
- Pruebas: `./gradlew testDebugUnitTest testExperimentalUnitTest testReleaseUnitTest lintDebug
  lintExperimental lintRelease assembleDebug assembleExperimental assembleRelease
  :local-catalog:test :local-catalog:installDist` (lo mismo que el CI). `local-catalog` compila
  una lista explícita de clases de la app: una clase nueva que use un resolutor se agrega ahí.
  Lógica pura → JUnit en `app/src/test/java/cl/streambox/tv/`.
- Emulador obligatorio antes de publicar: AVD `VibeTV` del SDK, siempre oculto (`emulator -avd
  VibeTV -no-snapshot-save -no-window`); abrir un canal con `adb shell am start -n
  cl.streambox.tv/.MainActivity --es cl.streambox.tv.extra.OPEN_CHANNEL_IDENTITY tvg:<id>`; logs
  `VibeM3U-Startup`, `VibeM3U-Quality`, `VibeM3U-Playback`. Cerrarlo al terminar.
- Versión: solo sube el último número (0.6.78 → 0.6.79; tras .99, la serie siguiente con .00);
  otro salto lo decide el usuario. `versionCode` +1 en `app/build.gradle.kts`.
- El último número va siempre con dos dígitos (0.7.01, nunca 0.7.1). 0.7.0–0.7.8 salieron mal; 0.7.9 es la puente que acepta 0.7.01; la siguiente versión es **0.7.01**.
- Publicar: con CI y emulador bien y el visto bueno del usuario, se une a main el PR que sube
  `versionName` (y `versionCode`). El workflow «Publicar APK» crea la etiqueta `vX.Y.Z` y el release
  solo si no existían; no hace falta subir tags a mano. Una etiqueta subida a mano también publica.
  Verificar con `gh release view`. Si la versión ya existe, el workflow no publica nada.
- Checklist de la próxima release (requisitos duros vs. pendientes en la Hisense):
  `docs/release-checklist.md`. Setup de entorno de ambos repos: `Lista M3U/docs/entorno.md`.
- Commits en español con prefijo: `feat(osd)`, `fix(guia)`, `perf(...)`, `docs:`.
