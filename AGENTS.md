# AGENTS.md — VibeM3U

App Android TV (`cl.streambox.tv`, Media3/ExoPlayer) que reproduce lo que publica el repo
[Lista M3U](https://github.com/SPxMM3R1/lista-m3u). Reglas propias de la app: `REGLAS.md` (mandan
sobre todo lo demás). Estado de hoy y pendientes: `ESTADO.md`.

## Protocolo (obligatorio)

- El usuario cambia de proveedor de IA sin aviso: todo lo que otro agente necesite va en este
  repo, nunca solo en el chat. Al empezar lee este archivo, `REGLAS.md` y `ESTADO.md`.
- Con cada cambio, en el mismo commit: `ESTADO.md` (estado actual y pendientes), este archivo si
  cambió la forma de trabajar, un comando o una prueba esperada, y `REGLAS.md` si cambió una regla.
  **Sin diario**: la historia la cuentan los commits; no se agregan fechas, mediciones ni datos de publicación que no sean una regla.
  `DocsSizeTest` falla si estos archivos pasan su tope.
- `CLAUDE.md`, `GEMINI.md` y `.github/copilot-instructions.md` solo apuntan aquí; `opencode.json`
  carga este archivo, `REGLAS.md` y `ESTADO.md`. No se agregan reglas en ellos.
- Mockups y capturas que aún sirven: `design/` (solo en el PC, ignorada por git).
- Detalle viejo (por qué se decidió algo): `docs/archivo/` (`AGENTS-hasta-2026-11-28.md`,
  `ESTADO-hasta-2026-11-28.md`). Solo se consulta si hace falta; no se actualiza.

## Informes que envía la app

- Cierres: `CrashReports` en `filesDir/crash`; issue solo con la TV vinculada, firma 7 días, ≤3/día. Informe de la TV: `SignalReports` cifrado a `lista-m3u/data/tv-reports/` (clave `TV_REPORTS_PRIVATE_KEY`).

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
  usar `providersTab`/`updatesTab`, no constantes fijas. La 8.ª es Labs (candado propio; ver
  «Labs y voz»). Los interruptores se guardan al instante.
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
- Opciones › Canales › «Volver a la señal principal» borra `source_*`/`resolver_source_*` y
  `TvVooSourceHistory` y reabre el canal actual en su principal.
- EPG: se descarga al disco con huella SHA-256 (nunca a un `byte[]`), tope 64 MB, acepta gzip y
  `data-guide-of` (guías compartidas). La instantánea guardada no se vuelve a normalizar
  (`EpgProgramme.fromSnapshot`). La combinación corre en `epgMergeExecutor`.
- Logos: `ChannelLogoCache` ≥ 2× los logos publicados; `LogoFit` recorta y aplica el volumen
  visible (1.000 dp² Guía / 2.250 OSD; caja 78×28 / 117×42 dp) al logo completo. CHV se gira
  90° solo en la Guía (`forGuideDisplay`). El logo del layout publicado
  (`logoPath`/`logoOverride`) manda sobre el `tvg-logo` de la M3U.

## Reproducción

- Vavoo/TvVoo: `VavooSessionClient` usa solo el índice público `live2/index` y `/live/resolve`
  (la vía firmada `mediahubmx-*` está muerta: no volver a agregarla). Si Vavoo falla, revisar los
  commits recientes de TvVoo y streamvix. Al abrir basta la
  primera copia de cada versión; la búsqueda de calidad y el selector piden todas. `TvVooFastRace`
  abre con la versión del editor o la primera aceptada. Enlaces del CDN (IP o dominio rotativo,
  `/sunshine/`) por HTTP, se guardan 8 min; conservar el esquema que entrega el proveedor.
  `VavooLive2Store` guarda en disco solo datos públicos (id live2 por versión, 24 h; índice
  reducido): nunca URL resueltas ni tokens. Nada de `String.replaceAll` por entrada.
- `HlsStreamValidator` reutiliza una vez, hasta 3 s, la lista raíz que bajó la prueba liviana
  (`RecentPlaylists`) cuando la prueba completa pide el mismo enlace con los mismos encabezados.
- Highfly abre primero el enlace de `data/highfly-live.json`; Premium va antes que la gratuita y
  un 401/403 no se reintenta. La gratuita usa el addon con ID de `resolver_catalog.json` (sin ID:
  «Please reinstall»).
- Highfly acepta los hosts HLS que publique su JSON de streams (sin allowlist fija de hosts de
  stream): exige HTTPS, sin userinfo ni puerto no estándar, ruta `.m3u8`, y rechaza hosts locales
  o IP privadas. El manifiesto/API sigue restringido a `sports.highfly.to`. No agregar CDNs nuevos
  a mano; el decodificador de `papacito.cfd` y los enlaces directos publicados
  (`PublishedHighflyLinks`) quedan como están.
- `ResolverCatalog` rechaza todo el catálogo si un host no está en su lista permitida: agregar el
  host en el mismo cambio. Motores: tvn, meganoticias, tvvoo, highfly. Esa lista valida la
  configuración del catálogo (manifiesto/API), no los candidatos HLS de runtime de Highfly.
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
- Todo HTTP va por OkHttp, con `callTimeout` total por pedido
  (60 s texto/JSON/M3U, 20 s logos, 180 s EPG; actualizador 20 s y APK 10 min); no volver a
  `HttpURLConnection`.
- Aviso de mejor calidad: desde `markPlaybackStarted`, exige `measureSustained` (2 segmentos
  ≥1,5× tiempo real, con reintento); si el cambio falla en 20 s vuelve atrás.
- `TsAudioFilterDataSource` envuelve toda fuente: solo edita tipo y CRC de la PMT; acepta segmentos
  TS ≥90 % completos. `TokenHttpClient` acepta listas HLS cortadas hasta su última línea completa
  (los nodos de Vavoo las cortan); cualquier otra respuesta cortada es error.
- Selector de respaldos: al abrir, solo lista maestra y de medios; el bitrate medido va al
  enfocar (HEAD + Range 256 KiB) y se cachea 10 min por canal + variante; un hilo cancelable.
- Solo los vecinos directos se precalientan (`NeighborPrefetch`); no precargar video de vecinos.
- Al perder el foco se libera el reproductor completo: todo código fuera de la reproducción
  tolera `player == null`.
- Entrelazados en el Chromecast 4K: su decodificador da un cuadro por campo, con la hora adelantada
  hasta 420 ms en ciclos de 105 cuadros (la verdadera es la más baja);
  `SmoothVideoRenderer` + `FieldTimestampSmoother` las emparejan (en túnel no pasa por ahí).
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
  dato nuevo que cambie lo que dibuja `drawRow` entra en `rowKey`. El hueco del foco se pinta sin
  texto (`drawLiftedFocus`).
  Medir con `dumpsys gfxinfo` release.
- OSD: datos técnicos en dos filas (VIDEO y AUDIO); Opciones › Información de la señal lee
  `signalVideoSummary`/`signalCodecSummary`. No agregar trabajo por cuadro a la UI.
  `OsdScrimView` sigue a la hora y al logo; rehace sus degradados solo si cambia la altura.
- Zapeo: `playChannel` deja en el primer cuadro solo lo visual; guardar el canal y
  `resolveAndPlay` van en `openPendingChannel` (post tras el dibujo, con control de generación).
  El reproductor viejo se detiene al instante. Logos con `LogoFit.trimForDisplay` (sube a la GPU
  en el hilo de fondo); los ya recortados quedan en `osdReadyLogos` y `prefetchNeighborLogos`
  prepara los del anterior y el siguiente solo desde la caché local (nunca red).
- Perfil de arranque: `baseline-prof.txt` lo instala `profileinstaller`; una librería nueva que
  se use al abrir o zapear suma su paquete.
- Fuente: Roboto 3 incluida (`@font/roboto`, `_medium`, `_light`; en código `AppFonts`); nunca
  `sans-serif*` ni `Typeface.DEFAULT`. Se regenera con `tools/fonts/build-roboto.sh`. Un `TextView` nuevo pasa por `AppFonts.exact`.
- Textos dentro de filas enfocables: color con estado (`ColorStateList`), no colores fijos.
- `Motion.run` pone capa de hardware solo a vistas de hasta ¼ de la pantalla mientras animan; una
  capa casi de pantalla completa empeora la Hisense. Medir fluidez en la TV con la variante
  experimental (paquete aparte, sin tocar la app ni los ajustes del usuario) y desinstalarla al
  terminar; ADB a la TV solo con permiso del usuario.

## Labs y voz

- Labs: 8.ª pestaña, doble columna, todo apagado. La clave se valida con
  `AdultChannels.verifyPin` sin desbloquear adultos; `LabsAccess`/`LabsLockState` guardan el
  desbloqueo en memoria y siguen `AdultChannels.sessionEvents()`. Intentos y bloqueo compartidos;
  «Restablecer Labs» borra solo `labs_*`/`image_quality_*`. Detalle: `docs/labs-voz.md`.
- Voz: `VoicePlaybackSession` (push-to-talk; activación en `MainActivity`), TinyASR nativo
  (conservar `TinyAsrNative` en ProGuard; modelos `.gz` en assets). `transcribeWithContext` no se
  usa (el sesgo perjudica otras frases). Micrófono solo apretado; `VoiceTts`: sistema o respaldo
  en línea (texto).
- Guía: categorías `<category>` (caché v4); revalidación de solo EPG cada 5 min con la Guía
  abierta; fila RWND con temas reales + `Live` residual.

## Pruebas y publicación

- Ramas: al unir un PR se borra su rama (`opencode/*` incluidas); `backup/*` se conserva; las viejas sin PR, tag `archivo/<rama>`.
- Pruebas: `./gradlew testDebugUnitTest testExperimentalUnitTest testReleaseUnitTest lintDebug
  lintExperimental lintRelease assembleDebug assembleExperimental assembleRelease
  :local-catalog:test :local-catalog:installDist` (lo mismo que el CI). `local-catalog` compila
  una lista explícita de clases de la app: una clase nueva que use un resolutor se agrega ahí.
  Lógica pura → JUnit en `app/src/test/java/cl/streambox/tv/`.
- Emulador obligatorio antes de publicar: AVD `VibeTV` del SDK, siempre oculto (`emulator -avd
  VibeTV -no-snapshot-save -no-window -no-audio -gpu host -feature -Vulkan`; sin esas banderas de
  GPU QEMU puede caerse al abrir la app); abrir un canal con `adb shell am start -n
  cl.streambox.tv/.MainActivity --es cl.streambox.tv.extra.OPEN_CHANNEL_IDENTITY tvg:<id>`; logs
  `VibeM3U-Startup`, `VibeM3U-Quality`, `VibeM3U-Playback`. Cerrarlo al terminar.
- Publicar (solo si el usuario lo pide, `REGLAS.md` §7): con CI y emulador bien, se une a main el PR
  que sube `versionName` y `versionCode` (`app/build.gradle.kts`), con el commit
  `chore(release): bump VibeM3U a X.Y.ZZ`. El workflow «Publicar APK» crea la etiqueta `vX.Y.ZZ` y el
  release solo si no existían; no hace falta subir tags a mano. Una etiqueta subida a mano también publica.
  Verificar con `gh release view`. Si la versión ya existe, el workflow no publica nada.
- Checklist de la próxima release (requisitos duros vs. pendientes en la Hisense):
  `docs/release-checklist.md`. Setup de entorno de ambos repos: `Lista M3U/docs/entorno.md`.
- Commits en español con prefijo: `feat(osd)`, `fix(guia)`, `perf(...)`, `docs:`.
