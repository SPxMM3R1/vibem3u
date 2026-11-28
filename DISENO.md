# DISENO.md — Línea oficial de diseño de VibeM3U: «Flotante minimalista»

> Adoptada por el usuario el 2026-10-13 («déjalo incorporar al proyecto como línea oficial de
> diseño»). Nació con el selector «Fuentes y calidades» de la 0.5.95 y se extendió en mockups a
> la Guía y a Opciones. Todo diseño nuevo sigue estas reglas. Desde la 0.5.98 todas las pantallas siguen esta línea;
> el estilo clásico (0.5.40) se borró en la 0.6.77.
>
> El proceso no cambia: todo cambio visual se muestra primero como mockup (imagen, sobre un
> fotograma real de canal) y solo se implementa con «aplícalo» del usuario.

Referencias aprobadas en `docs/diseno/`:

| Pantalla | Archivo | Estado |
| --- | --- | --- |
| Selector «Fuentes y calidades» | escenario: `selector-escenario.jpg` (mockup «F2») · `selector-escenario-app.jpg` (app) · anteriores: `selector-respaldos.jpg`, `selector-calidad-app.jpg`, `selector-versiones-app.jpg` | implementado (0.5.95); escenario abajo desde la 0.6.22; señales directas como barras «Pulso» desde la 0.6.48 (`selector-pulso.jpg` mockup · `selector-pulso-app.jpg` app) |
| Selector con proveedores (canales con TvVoo) | `selector-proveedores.jpg`, `selector-proveedores-versiones.jpg` (mockups «B3») · `selector-proveedores-app.jpg`, `selector-proveedores-pistas-app.jpg` (app) | implementado (0.6.60) |
| Guía | `guia-ahora.jpg`, `guia-futuro.jpg` (mockup) · `guia-app.jpg` (app) · bloques: `guia-bloques-app.jpg` | implementado (0.5.96); bloques B1 en la 0.6.14 |
| Opciones | `opciones-*.jpg` (mockup) · `opciones-*-app.jpg` (app); pestaña Proveedores: `opciones-canales-app.jpg`, `opciones-proveedores-app.jpg` | implementado (0.5.96); Proveedores en la 0.6.02 |
| OSD | `osd.jpg` (app) | implementado (0.5.96) |
| Escenas (salir, actualización, papelera, Premium, GitHub, token vencido) | `*-app.jpg` | implementado (0.5.98) |
| Papelera de un canal con respaldos | `papelera-respaldos.jpg` (mockup) · `papelera-respaldos-app.jpg` (app) | implementado (0.6.57): tres acciones, foco inicial en Cancelar y una línea tenue debajo que explica la opción marcada |
| Avisos (mejor calidad, recordatorio) | `recordatorio-app.jpg` | implementado (0.5.98; MediaFlow se retiró en la 0.6.77) |
| Pantalla de error, ajuste del logo, avisos breves, «CONECTANDO» | `error-app.jpg`, `logo-ajuste-app.jpg`, `aviso-app.jpg` | implementado (0.5.99) |

En la app no hay desenfoque detrás del texto (Android no puede desenfocar el video de un
`SurfaceView`): por eso los degradados de la Guía y de Opciones son algo más oscuros que en los
mockups.

## Principios

1. **El texto flota sobre el video.** Sin paneles, tarjetas, bordes, píldoras ni cajas. Lo
   único detrás del texto es **una sola capa** de oscurecimiento difuminado.
2. **Una capa, no varias.** Un degradado negro (y, donde hay mucho texto, un desenfoque suave
   con máscara) que nace del lado donde está el contenido y se abre hacia el video:
   - selector: desde el borde derecho (`applyMinimalSelectorShade`);
   - Guía: desde abajo (grilla) y desde la izquierda (detalle);
   - Opciones: desde la izquierda (columna de texto).
   El video siempre asoma del otro lado. Nunca un color casi opaco que en videos claros se vea
   como banda sólida (incidente 0.5.94).
3. **Sin relleno.** Cada elemento mide lo que su contenido necesita. No se agregan títulos,
   datos ni adornos para ocupar espacio; no se duplica lo que ya dice la pestaña.
4. **Mismo código visual en toda la app** (ver «Estados»). Quien aprende el selector ya sabe
   usar la Guía y Opciones.

Colores de texto: blancos con transparencia (`minimal_muted` = #9EFFFFFF para lo secundario). El gris azulado `osd_muted` es del estilo anterior.

## Estados (iguales en todas las pantallas)

| Estado | Cómo se ve |
| --- | --- |
| Normal | texto blanco al 55–62 % |
| Foco | texto **blanco 100 % en negrita** + **línea blanca fina** (2–3 dp) debajo, del ancho del texto |
| En uso / elegido / en vivo | **punto verde** `#5BE9A0` (≈7–8 dp) después del texto (o antes, en etiquetas) |
| Sin señal / no disponible | texto al 25 % |
| Peligro (Papelera) | rosa `#FF9A9A`, sin fondo |
| Ahora / activo / interruptor encendido | cian `#00B8D9` (línea de «ahora» de la Guía, barra de avance, interruptor) |
| Recordatorio | anillo cian (borde de 1,5 dp, sin relleno) junto al título |

El foco nunca es un fondo de color, un velo ni un recuadro.

## Movimiento (0.6.64, «B · Apple TV» aprobado: «Aplica animaciones b para todo»)

Mockup interactivo en `Codex/mockups/animaciones/` (Hoy, A · Sutil, B · Apple TV); app: `animaciones-guia-app.jpg` (bloque levantado), `animaciones-cambio-canal-app.jpg` (velo y OSD entrando). Todo pasa por
`Motion.java`:

- **Resorte**: `PathInterpolator(0.34, 1.42, 0.64, 1)` (arranca rápido, frena con un rebote
  leve). Líneas y marcos que viajan usan uno más suave (`0.34, 1.3, 0.64, 1`).
- **Entrar**: sube (OSD 22 dp, filas 14 dp) con resorte en 620 ms mientras se funde en 350 ms;
  escalonado 55 ms por elemento (Guía: 45 ms por fila).
- **Salir**: baja 8 dp y se funde en 220 ms.
- **Foco**: la línea fina viaja desde la opción anterior (420 ms) en vez de saltar; el texto
  marcado crece 7 % (en las filas de Opciones solo el título; si creciera la fila, el valor de la derecha se cortaba); en la Guía el marco viaja y el bloque con
  foco se levanta 6 % con sombra y crece hacia los dos lados desde su centro, salvo que no
  pueda cruzar el borde izquierdo de la grilla (sobre los logos): ese lado se recorta, y un
  bloque que ya empieza en ese borde (programa empezado antes de la ventana) lo mantiene fijo y
  crece solo hacia la derecha, arriba y abajo (0.6.68, mockup `detalle-y-guia.png`); en el Pulso
  la barra marcada se ensancha.
- **Borde**: si ◀ ▶ ▲ ▼ no tiene a dónde ir, lo marcado rebota 5 dp hacia ese lado (320 ms).
- **Cambio de canal**: velo negro en 140 ms que se abre en 450 ms con el primer cuadro.
- El video nunca se anima (`SurfaceView`). Solo alfa, traslación y escala (GPU). Con las
  animaciones del sistema apagadas, Android las termina al instante.

## Tipografía y jerarquía (Roboto)

- **Etiqueta de sección / eyebrow**: MAYÚSCULAS, espaciado 0,2 em, `sans-serif-medium`, blanco
  al 42 % (secciones) o 60 % (eyebrow «TVN · 001 · NACIONALES»).
- **Título**: negrita, interletrado −0,015 em (selector 28 sp; detalle de Guía ≈30 sp).
- **Opción / fila**: regular; su detalle (subtítulo, horario, Mbps) más pequeño y al 40–50 %.
- **Datos de solo lectura** (señal, estado del servicio, atajos): rejilla de 3 columnas,
  etiqueta pequeña tenue arriba y valor debajo, sin recuadro.
- **Línea técnica** al final (resolución · fps · códec · bitrate): pequeña y al 36–40 %.
- Sombra de texto suave (≈10 px, negro al 45 %) para leer sobre video claro.

## Componentes

- **Pestañas / filtros**: fila de texto arriba a la izquierda, precedida por el nombre de la
  pantalla en eyebrow («GUÍA», «OPCIONES»); la activa en negrita con línea debajo. Reloj a la
  derecha como texto («Miércoles 14 · **00:20**»), sin caja.
- **Selector «Fuentes y calidades» — escenario (0.6.22, mockup «F2» aprobado)**: el selector
  moderno ya no es una columna a la derecha sino una franja abajo con el lenguaje del OSD, sobre
  un difuminado que sube desde el borde inferior. Etiqueta con punto verde («FUENTES Y CALIDADES ·
  036 · ESPN 2», 9,5 sp), la calidad en uso grande (30 sp, negrita) con «Mbps · fps» al lado
  (14 sp, liviana), una escala de tramos de 112 dp (raya arriba, cian = en uso; nombre 12 sp y
  Mbps 8,5 sp debajo), la señal o versión en una línea (11 sp, detalle tenue al lado) y, a la
  derecha, las acciones (12 sp) con la línea técnica (10 sp) debajo. Si no hay calidades, las
  señales o versiones van en la escala. Desde la 0.6.58 el foco empieza en la señal o versión en uso (ver «Foco y flechas» en la entrada 0.6.58); antes, en la primera acción
  («Cambio automático» u «Ocultar en esta TV», 0.6.53); ▲ lleva a calidades y señales.
  Historia: columna con cuadrícula (0.6.18–0.6.21).
- **Selector — «Pulso» (0.6.48, mockup «V2 · Pulso» aprobado)**: con respaldos directos (principal + copias de backups.json) la señal es una fila de barras, una por señal, con alto = bitrate medido (máx. 46 dp; ancho 6 dp, la principal 11 dp; 3 dp entre cajas de 10 dp). Blanca la del foco con su número debajo de la base («P», «09»; desde la 0.6.64, foto del usuario de ESPN 2 096: encima de la barra más alta quedaba fuera de la fila; mockup `Codex/mockups/pulso-numeros/`, «Aplica la propuesta». El alto máximo de las barras deja lugar a ese número), verde la que suena, gris al 34 % el resto, un guion de 2 dp si no abrió en la última medición y 10 dp tenue si no hay medición. A la derecha, el detalle de la marcada: «RESPALDO 09 DE 21» (8 sp), «1080p  2.6 Mbps · 30 fps» (15 sp, el detalle al 87 %). Desde la 0.6.68 no hay línea de estado («responde ahora», «en uso: …») ni etiqueta PROGRESSIVE/INTERLACED en este detalle (esa etiqueta va solo junto a la calidad que suena, arriba): la calidad queda al fondo del bloque, a la altura de «Auto» y «Cambio automático» (mockup `detalle-y-guia.png`). Las versiones de TvVoo siguen en texto.
- **Selector — «Pantallas» (0.6.54, mockup «E2» aprobado: «aplica el E2, me encantó»)**: cuando la señal tiene calidades (sin señales o con respaldos directos), las calidades de la que suena son contornos de pantalla anidados de su tamaño (la mayor 130 dp de ancho, 16:9, abajo a la izquierda), con el número en la esquina superior derecha (8 sp). Verde con relleno = la que suena, blanco = foco, gris = el resto; si dos casi coinciden, el número de la chica solo se ve con foco o en uso. Debajo, «Auto · suena 1080p» (verde si está elegido). Arriba, «EN USO · PRINCIPAL» en verde. A la derecha, aparte, «RESPALDOS» con las barras del Pulso (la que suena no se repite; desde la 0.6.65 su base con el número queda a la altura del borde inferior de las pantallas y crecen solo hacia arriba, mockup `Codex/mockups/pulso-base/`) y luego el detalle de lo marcado («CALIDAD», «1080p  1920 × 1080 · 5.1 Mbps»; desde la 0.6.68 sin línea de estado, la calidad queda al fondo del bloque). Las acciones van abajo, a la altura de «Auto», con la línea técnica encima. Flechas: ▲▼ entre pantallas y «Auto»; ◀▶ de grupo en grupo (calidades → respaldos → acciones); ◀ en las calidades cierra. Mockup `selector-pantallas.jpg`, app `selector-pantallas-app.jpg`. En los demás casos (TvVoo con versiones en línea, solo señales), ◀ desde la primera acción va a la última opción de la escala y ▶ al final de la escala, a las acciones.
- **Selector — 0.6.55 (pedidos del usuario: mockup «A · i en vez de p», «Aplicalo»; foto de Space con 16 respaldos: «se solapa… haz que el selector de señales tenga un máximo y haga scroll lateral»; «la barra… en uso se vea de otro color… del mismo verde»)**: señal entrelazada = «1080i» (calidad grande, pantallas, detalle de respaldo) y «ENTRELAZADO» en la línea técnica; los fps siempre son cuadros completos. Se detecta por el SPS H.264 (`frame_mbs_only_flag = 0`): del `Format.initializationData` para la que suena, del segmento en la medición en vivo y de `interlaced` en `backups.json`. Barras de señales: máximo 10 a la vista (`PULSE_MAX_VISIBLE`) en un desplazamiento lateral que sigue al foco, con bordes esfumados si hay más. La señal en uso se ve en verde dentro de las barras (antes se escondía) y el grupo se llama «SEÑALES». Mockup `entrelazado.jpg`, app `selector-pantallas-0655-app.jpg`.
- **Selector — 0.6.56, barrido (mockups «D · 59.9 + INTERLACED» y «E · PROGRESSIVE» aprobados; «que ahí salgan solo los fps» en la línea técnica; «Si»)**: reemplaza el «1080i» de la 0.6.55. La calidad se escribe siempre «1080p». Junto a la calidad grande y al final de la línea del detalle de cada respaldo va una etiqueta con recuadro fino (texto 55 %, negrita, borde blanco 75 %): «INTERLACED» o «PROGRESSIVE» (`ScanChipSpan`). Una entrelazada muestra sus campos por segundo (29,97 → «59.9», 25 → «50»; `fpsText`) también en la línea técnica, que no lleva la palabra. Sin SPS H.264 legible (HEVC, sin medición) no hay etiqueta. Mockups `interlaced.jpg`/`progressive.jpg`, app `interlaced-app.jpg`/`progressive-app.jpg`.
- **Selector — foco y flechas (0.6.58, pedido del usuario: «el foco al principio esté en la calidad de señal, cosa que si aprieto a la derecha me voy a la resolución, y si aprieto hacia la izquierda me voy hacia eliminación»)**: no cambia lo que se ve. Al abrir, el foco está en la barra de la señal que suena (o la primera; sin señales, en la calidad elegida). ◀▶ dan la vuelta: señales → calidades → acciones → señales; ◀ desde la primera barra llega a «Papelera» y ▶ desde la última barra, a las calidades. ◀ ya no cierra el selector en esos grupos; se cierra con Atrás.
- **Selector — proveedores (0.6.60, mockups «B3» aprobados: «me encanta», «Aplícalo»)**: un canal con versiones de TvVoo (como respaldo o como canal TvVoo) usa las pantallas de siempre a la izquierda y separa los proveedores: al centro sus señales directas en barras bajo «LISTA M3U» (o «HIGHFLY» si la principal la entrega Highfly), con punto verde si una suena y el detalle de la marcada en una línea debajo («Respaldo 07 de 11 · 720p · 4.9 Mbps · 60 fps»); a la derecha, tras una línea divisoria, «TVVOO · 3 VERSIONES» con una versión por renglón. En TvVoo no se muestra bitrate ni nombre (son la misma señal): calidad grande («1080p») y, al lado, fps y país de la versión («50 fps · Reino Unido»); «Sin señal» tenue si no responde, «Probando…» mientras consulta. Tres a la vista (190 dp de ancho fijo); con más se desplazan con el foco al centro, el encabezado pasa a «TVVOO · 4 DE 7», la línea divisoria muestra un tramo claro con la posición y hay flechas ⌃ ⌄ fijas a la derecha, solo del lado donde queda algo. Antes estos canales usaban la escala vieja y no mostraban sus respaldos directos (ESPN 3 tenía 11). Flechas: ◀▶ dan la vuelta señales → versiones → calidades → acciones; ▲▼ recorre versiones y calidades. Al abrir, el foco va a lo que suena.
- **Selector — pistas de las barras (0.6.60, pedido del usuario: «que las horizontales queden a una distancia fija, en los bordes, tal como en la vertical»)**: con más de 10 señales directas, bajo las barras va una línea fina con el tramo claro de lo visible y ‹ › en sus dos bordes, a ancho fijo (con proveedores, 158 dp: el mismo de la línea de detalle; las 10 barras se reparten en ese ancho). Cada flecha aparece solo si queda algo de ese lado. Con 10 o menos no hay pistas y las barras van juntas a la izquierda. Reemplaza los bordes esfumados de la 0.6.55.
- **Selector — números de las pantallas sin solaparse (0.6.61, foto del usuario de Al Jazeera: «no queda bien, se solapa»; mockup aprobado con «Si»)**: el número de una pantalla se escribe solo si ningún borde de una pantalla más chica lo cruza (antes solo se comparaba con el número de la pantalla de arriba, y con 1080/720/480/360/240 el borde de la 360 atravesaba «480p»). Las que quedan sin número siguen dibujadas y elegibles; su número aparece al marcarlas (o si es la que suena) sobre un fondo oscuro pequeño (negro al 72 %, esquinas de 1,5 dp). Mockup `pantallas-sin-solape.jpg`, app `pantallas-sin-solape-app.jpg`. Desde la 0.6.62 (foto del usuario de Mega 002, con dos pistas 1080: «en la foto se ven 2», opción «1»): una sola pantalla por resolución (la elegida o, si no, la de mayor bitrate; «Auto» sigue usando todas), y un número tampoco se escribe si choca con otro visible; el de la que suena siempre se ve. App `pantallas-dos-1080-app.jpg`.
- **Opciones elegibles** (calidades, versiones, Estándar|Invertidos): texto en
  línea con su detalle debajo; pasan a otra línea si no caben (`minimalRow`). ◀ ▶ recorre la
  fila; ▲ ▼ salta a la opción más cercana de la línea vecina.
- **Filas de ajuste**: título + descripción; la acción o el valor a la derecha como texto
  («Elegir otra ›», «100 % ›», «Vincular ›»). Los botones también son texto.
- **Interruptor**: pastilla pequeña (≈40×22 dp), cian encendida y gris al 22 % apagada; es el
  único elemento «sólido» permitido. Excepción aprobada (0.6.13, Opciones › Canales): los
  interruptores de las listas llevan «Encendida»/«Apagada» a su izquierda y con foco se marcan
  solo con **negrita** y la bolita blanca, **sin línea** debajo; su borde derecho se alinea con
  el de la última pestaña («Sistema»).
- **Barra de avance**: línea de 1 dp, fondo blanco al 18 % y avance cian. Toda barra usa el estilo
  `Widget.VibeM3U.LineProgress` (`drawable/line_progress.xml`, 0.6.78): la barra estándar de
  Android trae su propio grosor y en la Hisense se veía gorda (aviso de actualización). Sin avance
  conocido es la misma línea en cian tenue, quieta.
- **Datos técnicos del OSD** (0.6.78, mockup «B» aprobado): dos filas abajo a la derecha, cada
  una con su rótulo tenue en versalitas: «VIDEO 1920 × 1080 · 30 FPS · H.264 · 4.4 Mbps» y
  «AUDIO AC-3 · 5.1 · 48 kHz · 384 kbps · Español». Lo que la señal no informa no se muestra;
  sin punto de estado.
- **Guía** (0.6.14, B1 aprobada; excepción a «sin cajas»): cada programa es un **bloque tenue**
  del largo de su duración (blanco al 5,5 %, al aire 9 %, esquinas de 3 dp, 2 dp entre bloques),
  porque solo con texto parecía terminar donde terminaba el título. Texto a la izquierda,
  centrado en el alto; el tramo ya emitido del programa al aire en cian al 13 %; el **foco** es
  el bloque más claro (20 %) con **borde blanco** de 1 dp (no línea bajo el texto). Filas cada
  34 dp. Línea de «ahora» cian con la hora encima; punto verde junto al número del canal que se
  está viendo. Referencia: `docs/diseno/guia-bloques-app.jpg`.

## Opciones (0.6.02, opción A aprobada)

- Siete pestañas: En reproducción · Video y audio · Interfaz · Recordatorios · Canales ·
  **Proveedores** · Sistema. Canales tiene las listas y los ocultos; Proveedores, los
  interruptores de proveedores, Highfly Premium (vincular y región) y avanzado. Cada página es
  una sola columna y cabe sin cortarse.
- Highfly Premium aparece una sola vez (en Proveedores); Sistema › Vinculaciones solo tiene GitHub.
- Debajo de Opciones solo se ve el video: ni OSD, ni pantalla de error, ni «CONECTANDO».
- Sin ningún dato de la señal, «Información de la señal» es una sola línea.
- Las opciones en línea (calidades) pasan a la línea siguiente cuando no caben; nunca se parten.

## Al implementar

- Generar vistas desde un único bloque/generador por pantalla, como el bloque «Selector moderno
  minimalista» de `MainActivity`.
- Medir sobre fotogramas reales y claros (TVN, Mega) antes de entregar.
- Probar foco y navegación con el control en el emulador `VibeTV`.
