# DISENO.md — Línea oficial de diseño de VibeM3U: «Flotante minimalista»

> Línea oficial (adoptada el 2026-10-13); todo diseño nuevo la sigue. Todo cambio visual se
> muestra primero como mockup (imagen sobre un fotograma real de canal) y se implementa sin
> esperar otro «ok» (`REGLAS.md` §8). Historia: `docs/archivo/DISENO-hasta-2026-11-28.md`.

Referencias aprobadas en `docs/diseno/`:

| Pantalla | Archivo | Estado |
| --- | --- | --- |
| Selector «Fuentes y calidades» | `rediseno-24/07-navegacion-selector.jpg` | rediseño aprobado |
| Guía | `rediseno-24/25-guia-final.jpg` | rediseño aprobado |
| Opciones | `opciones-*.jpg` (mockup) · `opciones-*-app.jpg` (app); pestaña Proveedores: `opciones-canales-app.jpg`, `opciones-proveedores-app.jpg` | implementado (0.5.96); Proveedores en la 0.6.02 |
| OSD | `rediseno-24/14-osd-24.jpg` | rediseño aprobado |
| Escenas (salir, actualización, papelera, Premium, GitHub, adultos) | `rediseno-24/22-*` y `24-*` | rediseño aprobado |
| Papelera de un canal con respaldos | `papelera-respaldos.jpg` (mockup) · `papelera-respaldos-app.jpg` (app) | implementado (0.6.57): tres acciones, foco inicial en Cancelar y una línea tenue debajo que explica la opción marcada |
| Avisos (mejor calidad, recordatorio) | `rediseno-24/24-calidad.jpg`, `22-recordatorio.jpg` | rediseño aprobado |
| Pantalla de error, avisos breves, «CONECTANDO» | `rediseno-24/22-error*`, `22-aviso.jpg`, `23-*` | rediseño aprobado |
| Ajuste del logo | `logo-ajuste-app.jpg` | implementado (0.5.99) |

En la app no hay desenfoque detrás del texto (Android no puede desenfocar el video de un
`SurfaceView`): por eso los degradados de la Guía y de Opciones son algo más oscuros que en los
mockups.

## Principios

1. **El texto flota sobre el video.** Sin paneles, tarjetas, bordes, píldoras ni cajas. Lo
   único detrás del texto es **una sola capa** de oscurecimiento difuminado.
2. **Una capa, no varias.** Un degradado negro (y, donde hay mucho texto, un desenfoque suave
   con máscara) que nace del lado donde está el contenido y se abre hacia el video:
   - selector: dos degradados de pantalla completa `#000000`, horizontal y vertical
     (`applyMinimalSelectorShade`, rediseño aprobado);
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
| En uso / elegido / en vivo | **punto verde** `#5BE9A0` (≈7–8 dp) después del texto (o antes, en etiquetas); en el selector, valor y subtítulo en cian `#00B8D9`, sin punto |
| Sin señal / no disponible | texto al 25 % |
| Peligro (Papelera) | rosa `#FF9A9A`, sin fondo |
| Ahora / activo / interruptor encendido | cian `#00B8D9` (línea de «ahora» de la Guía, barra de avance y «QUEDAN N MIN» del OSD, interruptor) |
| Recordatorio | relojito blanco de 9 dp, trazo de 1 dp |

El foco nunca es un fondo de color, un velo ni un recuadro.

## Movimiento

Mockup interactivo en `design/mockups/animaciones/` (Hoy, A · Sutil, B · Apple TV); app: `animaciones-guia-app.jpg` (bloque levantado), `animaciones-cambio-canal-app.jpg` (velo y OSD entrando). Todo pasa por
`Motion.java`:

- **Resorte**: `PathInterpolator(0.34, 1.42, 0.64, 1)` (arranca rápido, frena con un rebote
  leve). Líneas y marcos que viajan usan uno más suave (`0.34, 1.3, 0.64, 1`).
- **Entrar**: sube (OSD 22 dp, filas 14 dp) con resorte en 620 ms mientras se funde en 350 ms;
  escalonado 55 ms por elemento (Guía: 45 ms por fila).
- **Salir**: baja 8 dp y se funde en 220 ms.
- **Foco**: la línea fina viaja desde la opción anterior (420 ms) en vez de saltar; el texto
  marcado crece 7 % (en las filas de Opciones solo el título). En la Guía el texto con foco aparece
  directo en su lugar: si viajara, pasaría por encima de otros títulos. Las barras finas no se
  ensanchan con el foco.
- **Borde**: si ◀ ▶ ▲ ▼ no tiene a dónde ir, lo marcado rebota 5 dp hacia ese lado (320 ms).
- **Cambio de canal**: velo negro en 140 ms que se abre en 450 ms con el primer cuadro.
- El video nunca se anima (`SurfaceView`). Solo alfa, traslación y escala (GPU). Con las
  animaciones del sistema apagadas, Android las termina al instante.

## Tipografía y jerarquía (Roboto)

- **Etiqueta de sección / eyebrow**: MAYÚSCULAS, espaciado 0,2 em, Roboto Medium
  (`@font/roboto_medium`), blanco al 42 % (secciones) o 60 % (eyebrow «● 001 · TVN · NACIONALES»).
- **Título**: negrita, interletrado −0,015 em (selector 28 sp; detalle de Guía ≈30 sp).
- **Opción / fila**: regular; su detalle (subtítulo, horario, Mbps) más pequeño y al 40–50 %.
- **Datos de solo lectura** (señal, estado del servicio, atajos): rejilla de 3 columnas,
  etiqueta pequeña tenue arriba y valor debajo, sin recuadro.
- **Línea técnica** al final (resolución · fps · códec · bitrate): pequeña y al 36–40 %.
- Sombra de texto suave (≈10 px, negro al 45 %) para leer sobre video claro.

## Componentes

- **Pestañas / filtros**: fila de texto arriba a la izquierda, precedida por el nombre de la
  pantalla en eyebrow («GUÍA», «OPCIONES»); la activa en negrita con línea debajo. Reloj a la
  derecha como texto («Miércoles 14 · **00:20**»), sin caja. **Excepción (rediseño aprobado): la
  Guía ya no lleva «GUÍA», hora ni pestañas**; arriba solo la categoría elegida («Todos ▾») en
  amarillo `#FFD54A`, y a 12 dp de la flecha «Arriba para cambiar de categoría» en blanco al
  45 % salvo con el foco en el filtro (`rediseno-24/25-guia-final.jpg`).
- **Selector «Fuentes y calidades»**: franja abajo sobre dos degradados `#000000`
  (`applyMinimalSelectorShade`; pasos 1-3, `07-navegacion-selector`). Bases desde abajo: subtítulos/marcas/técnica 24 dp; valores 37; acciones 48; encabezados 61; grande
  85; etiqueta 121. A 32 dp de la izquierda y 36 de la derecha. Arriba: etiqueta (7,5 sp al
  62 %, sin punto), calidad grande (29 sp) con «Mbps · fps» (12 sp al 62 %) y, si se sabe,
  «INTERLACED»/«PROGRESSIVE» (6,5 sp al 45 %, sin recuadro) a 11 dp (siempre «1080p»;
  entrelazada: campos/segundo 59.9, 50). Acciones a la derecha a 17 dp (11 sp),
  técnica debajo (10 sp al 62 %) en la base de los subtítulos. En uso = cian `#00B8D9` (subtítulo 80 %), sin «EN USO» ni punto verde.
  - **Calidades = fila de texto**: «Auto» y una por resolución (valor 12 sp al 62 %, bitrate
    debajo 7 sp al 42 %), a 19 dp entre opciones y 44 dp entre columnas.
  - **Señales y TvVoo = barras finas** (paso 2): 1,5 dp por versión (también la principal),
    sin esquinas, cada 9 dp desde el borde izquierdo del encabezado; base 35 dp, máximo
    18,5 dp. Alto por bitrate (Señales) o por resolución (TvVoo sin bitrate: 1080p o más 18,5;
    720p 13; 576p/480p 9; menos 6; sin dato 5). Sin señal 1×3 dp, sin medir 5 dp; sin
    foco, sin señal/«Probando…» al 14 %, resto al 26 %. Marca centrada bajo la barra (base
    24 dp), solo en uso y con foco («P», «07»; país en TvVoo); si se pisan, solo la del foco.
    Columnas a 44 dp, sin cortar el encabezado; directas al centro, TvVoo a la derecha.
  - **El grande sigue al foco**: muestra los datos de la barra con foco («Sin señal»,
    «Probando…» o «Sin datos» si no hay) y al salir vuelve a lo que suena. Si no caben, las
    barras se desplazan sin tapar técnica ni acciones.
  - **Flechas por bloques** (paso 3): Calidad, Señales, TvVoo, «Usar como principal», su
    papelera, «Ocultar en esta TV» y «Papelera», solo los que existen; sin barras, un solo
    bloque de opciones. Al abrir: lo que suena, o Calidad, o la primera
    acción. Entre bloques ◀ ▶ dan la vuelta sin foco en ninguna versión (lo que suena en
    cian en todos; el grande lo muestra); OK entra o ejecuta. Dentro, ◀ ▶ recorre en orden
    visual rebotando en los extremos, OK aplica, Atrás vuelve entre bloques y otro Atrás
    cierra. ▲ ▼ rebota. Bloque actual: encabezado amarillo `#FFD54A` SemiBold y acciones
    enfocadas amarillas Medium; con foco, versión blanca 100 % (Calidad SemiBold, subtítulo 80 %; también sin señal o en prueba, con su marca) y lo que suena en cian solo en su
    bloque (fuera, blanco 70 %/88 %/60 %). Sin línea ni agrandado del 7 %; el grosor no
    mueve vecinos ni bases.
- **Opciones elegibles** (calidades, versiones, Estándar|Invertidos): texto en
  línea con su detalle debajo; pasan a otra línea si no caben (`minimalRow`). ◀ ▶ recorre la
  fila; ▲ ▼ salta a la opción más cercana de la línea vecina.
- **Filas de ajuste**: título + descripción; la acción o el valor a la derecha como texto
  («Elegir otra ›», «100 % ›», «Vincular ›»). Los botones también son texto.
- **Interruptor**: pastilla pequeña (≈40×22 dp), cian encendida y gris al 22 % apagada; es el
  único elemento «sólido» permitido. En Opciones ›
  Canales llevan «Encendida»/«Apagada» a su izquierda y con foco van en negrita, sin línea.
- **Barra de avance**: línea de 1 dp, fondo blanco al 18 % y avance cian. Toda barra usa el estilo
  `Widget.VibeM3U.LineProgress` (`drawable/line_progress.xml`, 0.6.78): la barra estándar de
  Android se veía gorda en la Hisense. Sin avance conocido es la misma línea en cian tenue, quieta.
- **Título del programa**: usa hasta 740 dp en una sola línea; se desplaza solo si no cabe.
- **OSD y detalle** (rediseño): líneas base a 24, 48 y 72 dp del borde inferior en las dos
  columnas; márgenes 32 y 36 dp. A la derecha, hora, fecha y una sola línea técnica (sin datos no
  reserva espacio y la hora baja). El logo termina a 10 dp de la etiqueta «036 · ESPN 2 · …», que
  no lleva punto. Velo `#000000` (`OsdScrimView`): el de la 0.7.08, menos alto: empieza 58,5 dp sobre el logo.
- **Guía** (rediseño aprobado, `rediseno-24/25-guia-final.jpg`): sin bloques ni bordes; 8 filas a 24 dp del borde inferior, foco = título en negrita blanca y solo lo que se está viendo lleva «QUEDAN N MIN» en cian. Logos centrados en su celda de 78 dp, los de dos filas completos, sin la corrección por tinta del OSD. Se ven 3 h 30; el detalle va centrado entre «Todos ▾» y la hora.
  Recordatorio = relojito del color del título; el número va en blanco en la fila con foco o en curso.
  Velo `#000000`. Arriba a la derecha, hora, fecha y clima (`GuideClock`, `guia-clima.jpg`);
  un aviso ocupa ese lugar mientras se ve.

## Opciones (0.6.02, opción A aprobada)

- 8 pestañas: En reproducción · Video y audio · Interfaz · Recordatorios · Canales ·
  **Proveedores** · Sistema · Labs. Canales: listas y ocultos; Proveedores: sus interruptores y
  Highfly Premium. Labs, en dos columnas con candado propio: «Funciones de voz ›» y activación
  En pantalla/Botón de voz/Mantén Play/Pausa. Cada página cabe sin cortarse.
- Highfly Premium aparece una sola vez (en Proveedores); Sistema › Vinculaciones solo tiene GitHub.
- Debajo de Opciones solo se ve el video: ni OSD, ni pantalla de error, ni «CONECTANDO».
- Sin ningún dato de la señal, «Información de la señal» es una sola línea.
- Las opciones en línea (calidades) pasan a la línea siguiente cuando no caben; nunca se parten.
- Interfaz: `RemoteControlView` dibuja el control y rotula sus botones; `RemoteShortcutsEditor`
  aprende el botón nuevo (OK, luego el botón; Atrás cancela). CH y ▶‖, solo en Hisense.
- Rediseño: velo `SettingsScrimView` en `#000000`;
  pestañas sin «OPCIONES» ni hora, a 42 dp, la actual amarilla SemiBold con ancho fijo; foco de
  fila = título amarillo en negrita, sin línea ni escala. Encabezado a 93 dp, título 28 sp a
  123 dp, rótulos a 165 dp; columna de 430 dp y señal a x = 489 dp. Interruptores con el estado
  como texto, sin bolita. Segunda columna de Proveedores y Sistema, también a 489 dp.

## Rediseño aprobado (21 dic 2026)

En curso: `docs/diseno/rediseno-24/LEEME.md` manda sobre lo anterior de este archivo en cada
pantalla que se vaya pasando. Solo cambia lo visual, salvo lo que ahí se indica. Todas las
ventanas comparten el velo `#000000` (negro puro: el azulado de los mockups enciende las zonas de luz), el foco amarillo
SemiBold sin subrayado y las líneas base a 24 dp del borde inferior.

## Al implementar

- Generar vistas desde un único bloque/generador por pantalla, como el generador del selector
  moderno minimalista en `MainSelector`.
- Medir sobre fotogramas reales y claros (TVN, Mega) antes de entregar.
- Probar foco y navegación con el control en el emulador `VibeTV`.
