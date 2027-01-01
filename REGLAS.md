# REGLAS.md — reglas vigentes de VibeM3U

Reglas propias de la app; mandan sobre cualquier otro documento de este repositorio. Las del
catálogo, la EPG y los logos publicados están en el `REGLAS.md` de
[Lista M3U](https://github.com/SPxMM3R1/lista-m3u); aquí va lo que la app debe cumplir para
leerlos. Sin fechas ni historia: al cambiar una regla se reemplaza la línea. Cómo trabajar:
`AGENTS.md`. Estado de hoy: `ESTADO.md`.

## 1. Trabajo con el usuario

- Responder en español de Chile, tuteando. Ser proactivo: ejecutar lo pedido hasta el final.
- **Su pedido es la aprobación**: se aplica y se une con las pruebas en verde, sin esperar otro
  «ok». Preguntar solo ante una duda real. Publicar una versión es aparte (§7).
- Antes de decir que un canal «no funciona», comprobarlo más de una vez y decir «en este momento».
- Nada destructivo sin confirmación.

## 2. Límites y seguridad

- Este repositorio es la app Android TV y el auxiliar local del editor (`local-catalog`). No
  modificar Lista M3U desde este checkout; un commit por repositorio.
- Nunca force-push ni reescribir historia.
- Nunca tokens, credenciales, URL firmadas ni URL HLS de sesión en el repo, JSON públicos, logs o
  commits. Credenciales (GitHub, Highfly Premium) solo cifradas con Android Keystore; URL y tokens
  de sesión solo en RAM.
- No conectarse por ADB a la TV del usuario (Hisense) sin su permiso: diagnosticar en el emulador
  o preguntar.

## 3. Identidad y proveedores

- Identidad estable: `tvg-id` (M3U), `catalogKey` (Highfly) y `countryKey|alias` (TvVoo).
  `providerResourceId`, `resolverSlug`, `leaf:` y las URL HLS rotan: nunca son identidad.
- TvVoo: `providerResourceId` = `catalogKey`; `countryKey` = prefijo de `catalogKey`; `country` es
  solo texto visible. Highfly: `resolverSlug` = hoja sin `leaf:`; `identityState` no impide
  reproducir.
- Un canal con dos proveedores tiene una sola fila. `x-tvvoo-aliases` sirve solo para EPG y logo:
  no lo vuelve TvVoo. La app reproduce cada selección con su propio proveedor desde el layout.
- `app/src/test/resources/contracts/layout-provider-rows.json` es copia idéntica del contrato de
  Lista M3U (lo validan editor, runner, app y auxiliar). Toda regla nueva de filas va ahí primero.
- Un host nuevo de la API o de la configuración de un resolutor (p. ej. TVN) se agrega a la lista
  permitida de la app en el mismo cambio, con test del catálogo: sin eso la app pierde todos los
  resolutores. Los hosts HLS de Highfly no van en esa lista: salen de su JSON de streams.
- Highfly: el manifiesto/API sigue en `sports.highfly.to`; los hosts HLS se leen del JSON de
  streams en cada resolución (sin allowlist fija de CDNs). Abrir el enlace directo y, si la hoja
  rotó, usar el resolutor. Premium se pega en cada TV; la verificación de Highfly no se automatiza.
- Nauta y M6Foot están retirados por completo: no volver a agregarlos sin pedido nuevo.

## 4. Catálogo y listas

- Orden, número, visibilidad, nombre y logo se cambian publicando desde el editor de Lista M3U, no
  en la app, y no requieren APK nueva. La TV nunca edita el catálogo: solo deja
  `data/app-requests/*.json`, que Lista M3U aplica. Una acción nueva exige su contraparte allá.
- **Solo existen Lista 1 y Lista 2** (decisión permanente del usuario). La app no agrega canales
  que ninguna lista encendida trae.
- Los filtros se arman con `group`. Las filas enlazadas como respaldo (`backupm3u`) o señal
  preferida (`preferredM3u`) no se muestran como canal ni ocupan número.
- Respaldos del layout: hasta 16 por canal, con identidad estable y HTTP(S); nunca resolutores,
  enlaces firmados ni IDs opacos.
- Los canales de `adultos.json` quedan ocultos hasta poner la clave.
- Datos vencidos se descartan: `data/highfly-live.json` con más de 24 h y
  `data/tvvoo-variantes.json` con más de 7 días.

## 5. Guía (EPG)

- La guía se lee desde la cabecera `x-tvg-url` de cada M3U. No se asigna por posición, nombre
  parecido, bitrate ni URL; sin guía real no se inventa programación.
- La app lee `<title>` y `<desc>`, no `<sub-title>`: el usuario decidió dejarlo así; no volver a
  proponerlo.
- `Live` solo vale para RWND (`RewindTV.cl@SD`), que la app reemplaza por el tema al
  aire cuando lo conoce.

## 6. Logos

- La app solo acepta logos de `logos/` de Lista M3U y manda el del layout publicado. Ni el nombre
  con `(FHD)`, ni el `leaf`, ni el archivo remoto identifican un logo; nunca usar el de otra región.
- Tamaño (Guía/OSD): el logo visible completo ocupa hasta 1.000/2.250 dp² dentro de
  78×28/117×42 dp; si no cabe, manda el alto o el ancho, sin deformar. Se miden también las
  segundas filas y los sufijos (ESPN 8 The Ocho, ESPN Premium, HBO Family/Pop/Xtreme, HBO 2/Plus).
- Guía: CHV se muestra horizontal (su logo vertical girado 90°); en el OSD sigue vertical.
- Familias exactas (ESPN, TNT Sports, Eurosport): las variantes con el mismo lienzo se dibujan a
  la misma medida y posición; las que agregan fila, sufijo o un lienzo distinto (p. ej. ESPN 8,
  ESPN Premium) se miden completas. Los logos UHD conservan el alto de su versión normal.

## 7. Versiones y publicación

- **Publicar una versión solo cuando el usuario lo pide expresamente.** Los demás cambios se unen
  sin subir `versionName` ni `versionCode`.
- Cada versión sube solo el último número, siempre con dos dígitos (0.7.01, nunca 0.7.1); tras
  .99, la serie siguiente con .00. Otro salto lo decide el usuario. `versionCode` +1.
- Antes: CI en verde y prueba en el emulador. Una validación JVM no reemplaza la prueba en
  Android/TV. Después: verificar tamaño y SHA-256 del APK. Pasos: `AGENTS.md`.

## 8. Diseño y control

- **Todo cambio de diseño o función visible lleva primero un mockup**, mostrado al usuario, y se
  implementa sin esperar otro «ok»: su pedido ya lo aprueba. Si pidió solo el mockup, se queda en
  el mockup. Lo que no pidió no se implementa.
- El mockup se dibuja con código y es fiel a la pantalla real: se leen los layouts y el código de
  hoy, nunca se inventan pantallas. La app debe quedar igual al mockup.
- **Diseño minimalista**, sin relleno para ocupar espacio. Línea vigente: `DISENO.md`.
- Control por defecto: OK muestra el OSD; segundo OK o INFO, Detalle; ◀ o GUIDE, Guía; ▶, fuentes
  y calidad; OK mantenido o MENU, Opciones. Los atajos se editan en Opciones › Interfaz.
- En la Guía: OK corto abre; OK mantenido pone o quita un recordatorio (el aviso llega con la app
  cerrada si tiene «Mostrar sobre otras apps»; se gestionan en Opciones); ◀ ▶ mueven el foco entre
  programas; ▲ desde el primer canal va a los filtros.

## 9. Labs, voz e imagen experimental

- Labs es la 8.ª pestaña de Opciones y todo lo suyo está apagado por defecto. Se entra con la
  misma clave y los mismos intentos/bloqueo que los canales de adultos, pero entrar a Labs no
  desbloquea esos canales. El desbloqueo de Labs vive solo en memoria: cerrar la app, pulsar
  «Bloquear Labs» o bloquear adultos lo cierra. «Restablecer Labs» borra solo `labs_*` e
  `image_quality_*`; no toca listas, canales ni ajustes normales.
- Cada función se apaga por separado: voz (maestro, «Responder en voz» y las familias Canales
  y zapeo, Reproducción y Guía, Consultas de la guía) e imagen (Escalado Apagado|FSR, Detalle,
  Luz, Deband). El maestro de voz apaga y deshabilita «Responder en voz», «Probar búsqueda»,
  «Tecla de activación» y «Funciones de voz»; el maestro de imagen apaga y deshabilita sus
  efectos. Escalado y Detalle son independientes: Detalle (CAS) funciona con FSR en Apagado.
  El estado guardado de las funciones se conserva al reactivar el maestro.
- Voz: el audio se procesa solo en el equipo con TinyASR (Apache-2.0, revisión fijada en
  `third_party/tinyasr/`); no se envía a internet ni se guarda. El micrófono se abre solo
  mientras se mantiene apretado el botón de hablar y se cierra al soltar, cerrar el panel o
  salir; no hay escucha permanente, palabra de activación ni captura en segundo plano.
- La respuesta hablada usa la voz TTS en español del sistema (se prefiere una offline; también
  vale una del sistema que use red). Si no hay motor o voz en español, usa un respaldo en línea
  (Google Translate TTS); a ese respaldo solo se envía el texto de la respuesta, nunca audio.
  Suena solo con «Responder en voz» encendido y Labs desbloqueado; si falla, la respuesta queda
  en pantalla. La activación «Mantén Play/Pausa» exige Labs desbloqueado y la voz encendida; un
  toque corto conserva la función normal de Play/Pausa. Con la voz abierta, Play/Pausa no cambia
  la reproducción.
- TinyASR y sus modelos son locales (armv7, arm64 y x86_64); si falta la librería o el modelo,
  la app debe avisar y seguir funcionando sin voz. ProGuard debe conservar `TinyAsrNative`.
- Imagen experimental: solo SDR y salida ≤1080p; con efectos activos se desactiva el modo túnel;
  los canales HDR no se procesan. El desentrelazado B2.2 sigue pendiente.
