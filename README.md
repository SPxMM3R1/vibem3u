# VibeM3U

[![Android CI](https://github.com/SPxMM3R1/vibem3u/actions/workflows/android-ci.yml/badge.svg)](https://github.com/SPxMM3R1/vibem3u/actions/workflows/android-ci.yml)

Reproductor M3U para Android TV inspirado en la experiencia de un set-top box:
abre directamente la señal, muestra primero la lista y la programación desde su
caché local, valida cambios en segundo plano y muestra una barra compacta al
cambiar de canal.

Reproduce el catálogo que se publica desde el editor web de
[Lista M3U](https://github.com/SPxMM3R1/lista-m3u) (listas M3U, Highfly y TvVoo). Con el
control: OK muestra el OSD, un segundo OK el detalle del programa, ◀ la guía completa y ▶ las
fuentes y calidades. Se actualiza sola desde GitHub Releases. Reglas vigentes:
[`REGLAS.md`](REGLAS.md).

## Descargar

- [Descargar la versión más reciente](https://github.com/SPxMM3R1/vibem3u/releases/latest)
- [Ver todas las versiones](https://github.com/SPxMM3R1/vibem3u/releases)

## Actualizaciones en Android TV

Al abrir VibeM3U, la app consulta la última Release pública de GitHub. Si encuentra
una versión superior:

1. Muestra un aviso con **Actualizar** seleccionado.
2. Descarga el APK en el almacenamiento privado de la app.
3. Comprueba el nombre del paquete, el número de versión y el certificado.
4. Solicita, si hace falta, permiso para instalar desde VibeM3U.
5. Abre el instalador de Android para que el usuario confirme la actualización.

Android no permite a una app normal completar silenciosamente el último paso. La
versión 0.3.0 debe instalarse una vez mediante Downloader; las versiones posteriores
ya podrán anunciarse y descargarse desde la propia app.

Al volver a la app después de perder el foco (Home, otra app o pantalla apagada),
VibeM3U hace un reinicio interno de datos y reproducción: reabre el mismo canal y
revalida catálogo, listas, guía y actualización de APK. No hace falta cerrarla y
volver a abrirla; si hay una versión nueva, vuelve a ofrecer el aviso de actualización.

## Controles

- `↑` / `↓`: canal anterior o siguiente; el sentido puede invertirse en Configuración.
- `→`: elegir `Automático`, fijar una resolución/bitrate y activar o desactivar subtítulos del canal.
- `OK`: mostrar la información del canal.
- Mantener `OK`, botón `Menú` o botón `Configuración`: editar la URL M3U.
- `Atrás`: ocultar la información si está visible; si ya está oculta, confirmar salida.

En Configuración se puede activar la normalización general de volumen. Esta opción
procesa el audio PCM para reducir diferencias entre canales y puede desactivar el
passthrough de audio digital mientras está activa. Mide el nivel de los primeros
0,8 s de audio audible al abrir o cambiar de canal y mantiene fija esa ganancia mientras
se ve el canal; no persigue el volumen del programa. El limitador suave sigue protegiendo
los picos.

La programación y los logos se conservan en una caché privada. Al volver a abrir
la aplicación se reutiliza la copia disponible mientras se valida la M3U y el XML
con `ETag`/`Last-Modified`; si el servidor expone esos validadores y confirma que
no cambiaron, no se vuelve a descargar el contenido completo. Los tokens temporales de los proveedores
dinámicos no se guardan en la copia de la lista.

TVN y Meganoticias se resuelven únicamente en memoria. Cada apertura, reanudación
después de salir de la aplicación y reintento de un canal resuelto descarta la URL
anterior y solicita un token nuevo; las respuestas del resolutor se marcan como no
cacheables. Al leer una caché creada por una versión anterior, la aplicación elimina
las credenciales del respaldo antes de usarla o la descarta si no puede migrarla.

Configuración también muestra la versión instalada y permite buscar manualmente
una actualización desde GitHub.

La sección **Resolutores** muestra únicamente los motores integrados en la APK.
TvVoo se consulta mediante su servicio externo y Highfly usa el manifiesto/API
de `sports.highfly.to`; los hosts HLS de sus streams se leen del JSON que
publica Highfly en cada resolución, sin una allowlist fija de CDN. No existe una
ruta Vavoo directa ni una actualización remota de código o reglas. Para cambiar
un resolver se publica una nueva APK junto con sus pruebas.

TvVoo admite además la receta declarativa segura `bounded-payload-v1`. Esta
recupera URLs HLS desde respuestas públicas anidadas o codificadas, pero solo
cuando la M3U la solicita y el catálogo validado la autoriza con el mismo ID.
La APK no ejecuta código remoto y valida cada salto HTTP, playlist, variante y
firma multimedia antes de entregar la fuente a Media3. El contrato, sus límites
y la guía para continuarlo están en [docs/receta-resolutores-v1.md](docs/receta-resolutores-v1.md).

Al abrir una lista o cambiar de canal, la aplicación muestra una única línea de
texto centrada directamente sobre el fondo negro. El mensaje se reemplaza en cada
etapa técnica: caché, resolución de la fuente, validación de la playlist HLS,
configuración de Media3 y validación del primer segmento. No se muestran paneles,
spinners, nombres repetidos del canal ni identificadores del resolutor. El texto se
oculta cuando Media3 alcanza `STATE_READY`; el buffering posterior no vuelve a
cubrir el video.

Los resolutores ahora emiten subetapas reales, como preparación de sesión,
descarga y análisis del catálogo, búsqueda de coincidencias, intento de aliases,
solicitud de candidatos, validación de playlist/variante/segmento y construcción
de la fuente para Media3. La etiqueta de cada etapa queda fija mientras se anima
únicamente un espacio reservado para los tres puntos suspensivos, sin añadir otro
indicador gráfico.

El diagnóstico de reproducción mantiene el formato compacto `H.264 · AAC · 5.5 Mbps`.
Cuando Media3 carga segmentos multimedia con tiempos conocidos, el bitrate mostrado
usa una estimación suavizada del contenido reciente y no la velocidad de descarga de
la red. Si la información de pistas confirma que el audio está embebido en el grupo
principal, el valor mostrado es el total del segmento; la app no lo presenta como
video o audio por separado. Un `TRACK_TYPE_DEFAULT` aislado no se considera
suficiente para activar ese modo.

## Labs: voz e imagen experimental

**Opciones › Labs** reúne lo experimental, apagado por defecto. Se entra con la misma clave
de los canales de adultos (mismos intentos y bloqueo), pero escribirla ahí no desbloquea esos
canales. Labs se abre solo en memoria: al cerrar la app o pulsar «Bloquear Labs» vuelve a pedir
la clave. Cada función tiene su propio interruptor y «Restablecer Labs» lo apaga todo sin tocar
listas, canales ni ajustes normales. El maestro de voz apaga y deshabilita «Responder en voz»,
«Probar búsqueda», «Tecla de activación» y «Funciones de voz»; el maestro de imagen apaga y
deshabilita sus efectos.

### Voz

El reconocimiento corre **en el equipo**, con el modelo español incluido en la APK; no manda
audio a internet. Se activa con el panel de prueba de Labs, con el botón de voz del control si
el equipo lo entrega, o eligiendo **Mantén Play/Pausa**: con Labs abierto y la voz encendida,
mantener Play/Pausa unos 0,4 s abre el panel y empieza a escuchar; al soltar, reconoce. Un
toque corto conserva la función anterior de Play/Pausa.

- **Se puede apagar por separado:** búsqueda y zapeo («pon Mega», «canal 104», «pon música»),
  controles de reproducción y Guía (volumen, Guía, subtítulos, fuentes, opciones), consultas de
  la guía («¿qué películas de acción hay?», «¿qué deportes hay ahora?», «¿qué dan en TVN?») y
  «Responder en voz».
- **Respuesta hablada:** usa la voz TTS en español del sistema (primero una offline; si no hay,
  una del sistema que use internet). Si el equipo no tiene motor TTS o voz en español, usa un
  respaldo en línea (Google Translate TTS) para leer la respuesta; en Labs se ve como «Voz TTS:
  Disponible (en línea)». Mientras habla, baja el audio del canal y lo restaura al terminar. Al
  respaldo solo se envía el texto de la respuesta, nunca el audio del micrófono.
- **Privacidad:** el micrófono se abre solo al mantener apretado el botón de hablar y se cierra
  al soltarlo, al cerrar el panel o al salir de la app. No hay escucha permanente ni palabra de
  activación.

El motor es [TinyASR](https://github.com/dkaraush/tinyasr), Apache 2.0, fijado en
`third_party/tinyasr/`, con modelos entrenados con YODAS (CC BY 3.0) y Silero VAD (MIT). Se
compila para `armeabi-v7a` (Chromecast 4K y Pentonic 700 son de 32 bits), `arm64-v8a` y
`x86_64` (emulador). El modelo pesa unos 37 MB descomprimido y se prepara la primera vez. El
zapeo por número y categoría funciona; los nombres de canales muy abreviados pueden confundirse
(«Pon TVN» puede oírse como «Ponte VN»).

### Imagen

El modo de imagen vive solo en Labs (ya no está en «Video y audio») y mantiene sus preferencias.
Solo trabaja en canales SDR y con salida máxima de 1080p:

- **Escalado:** Apagado o FSR 1.0 (EASU + RCAS), solo cuando el video es más chico que la
  salida. En 1080p nativo o 1080i no se aplica; en 720p, 576i o 480i sí.
- **Detalle:** CAS en tres niveles; **Luz:** curvas suave y noche; **Deband:** aproximación
  propia en GPU (auto y fuerte; no es el deband de mpv). Cada uno tiene su «Apagado» y se elige
  por separado. **Detalle funciona aunque Escalado esté en Apagado**; FSR y Detalle no dependen
  entre sí.
- Mientras haya efectos activos, el modo túnel de video se desactiva. Los canales HDR pasan sin
  procesamiento de imagen.

El desentrelazado de los canales 1080i sigue dependiendo del decodificador del equipo al no usar
el túnel. La validación de fluidez y entrelazados en la Hisense queda pendiente.

FSR 1.0 y CAS derivan de AMD FidelityFX (MIT), adaptados desde VibePlayer; la licencia está en
los comentarios de cada shader.

## Compilación automática

GitHub Actions realiza toda la compilación:

- Cada cambio enviado a `main` ejecuta las pruebas, el análisis de Android y genera
  un APK descargable desde la ejecución de **Android CI**.
- Cada etiqueta con formato `vX.Y.Z` vuelve a compilar el proyecto en GitHub y
  publica el APK en **Releases**.
- La publicación compila y verifica solo la variante release; **Android CI** mantiene
  la cobertura completa de debug, experimental y release en cada PR y en `main`.
- La firma se recupera desde un secreto cifrado de GitHub para que el APK pueda
  actualizar instalaciones existentes.

Para publicar una nueva versión, primero actualiza `versionCode` y `versionName`,
y luego crea una etiqueta que coincida con la versión, por ejemplo `v0.3.0`.
