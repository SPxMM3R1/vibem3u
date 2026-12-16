# DISENO.md — Línea oficial de diseño de VibeM3U: «Flotante minimalista»

> Línea oficial (adoptada el 2026-10-13); todo diseño nuevo la sigue. Todo cambio visual se
> muestra primero como mockup (imagen sobre un fotograma real de canal) y se implementa solo con
> «aplícalo» del usuario. Historia de cada decisión: `docs/archivo/DISENO-hasta-2026-11-28.md`.

Referencias y mockups (en `docs/diseno/`, `Codex/mockups/app-actualizada/` y
`Codex/mockups/rediseno-pendiente/`):

| Pantalla | Mockup / referencia | Estado |
| --- | --- | --- |
| Selector «Fuentes y calidades» | `app-actualizada/selector.html` · `selector-escenario.jpg`, `selector-pulso.jpg` | implementado en main tras 0.7.06: calidades en texto con «EN USO», acciones arriba y pulso de trazos finos |
| Selector con proveedores | `app-actualizada/selector.html`, `rediseno-pendiente/01-selector-directo.png` | implementado en main: acciones en fila propia, columnas alineadas y versiones TvVoo en texto |
| Guía | `guia-implicita.jpg` · `guia-implicita-app.jpg` | implementado (0.7.06): texto alineado al eje, sin cajas, rieles ni puntos |
| Opciones | `app-actualizada/options.html` (7 pestañas), `rediseno-pendiente/opciones-premium.html` | implementado en main tras 0.7.06: encabezado, ancho completo, columnas y «EN USO» |
| OSD | `osd.jpg` | implementado (0.5.96) |
| Escenas (salir, actualización, papelera, mejor calidad, error, recordatorio) | `app-actualizada/scenes.html`, `pair.html` | implementado en main tras 0.7.06: bloque inferior de 760 dp y acciones de texto |
| Vincular GitHub y Highfly Premium | `rediseno-pendiente/vincular-github.html`, `app-actualizada/pair.html` | implementado en main: bloque de 610 dp a la izquierda y QR blanco de 150 dp a la derecha |
| Papelera de un canal con respaldos | `papelera-respaldos.jpg`, `app-actualizada/11-escena-papelera.png` | implementado en main: tres acciones, foco inicial en Cancelar y nota de la opción marcada |
| Aviso de recordatorio | `app-actualizada/15-aviso-recordatorio.png` | implementado en main: bloque de 290 dp arriba a la derecha con anillo cian |

No hay desenfoque tras el texto (el video va en `SurfaceView`): los degradados son algo más
oscuros que en los mockups.

## Principios

1. **El texto flota sobre el video.** Sin paneles, tarjetas, bordes, píldoras ni cajas; detrás
   del texto va **una sola capa** de oscurecimiento.
2. **Una capa, no varias.** Un degradado negro que nace del lado del contenido y se abre hacia
   el video:
   - selector: desde el borde inferior (`applyMinimalSelectorShade`);
   - Guía: desde abajo (grilla) y desde la izquierda (detalle);
   - Opciones: velo oscuro uniforme con el contenido a todo el ancho;
   - escenas: bloque inferior izquierdo sobre video oscurecido; vinculación: velo lateral con QR.
   El video siempre asoma del otro lado; nunca una banda casi opaca (incidente 0.5.94).
3. **Sin relleno.** Cada elemento mide lo que su contenido necesita; no se agregan adornos ni se
   duplica lo que ya dice la pestaña.
4. **Mismo código visual en toda la app** (ver «Estados»). Quien aprende el selector ya sabe
   usar la Guía, Opciones y las escenas.

Colores de texto: blancos con transparencia (`minimal_muted` = #9EFFFFFF para lo secundario).

## Estados (iguales en todas las pantallas)

| Estado | Cómo se ve |
| --- | --- |
| Normal | texto blanco al 55–62 % |
| Foco | texto **blanco 100 % en negrita**, sin subrayado ni línea (la pestaña activa del encabezado conserva su línea fina) |
| En uso / elegido / en vivo | el dato o su etiqueta «EN USO» en **cian** `#00B8D9`, sin puntos |
| Sin señal / no disponible | texto al 25 % |
| Peligro (Papelera / Borrar todo) | rosa `#FF9A9A`, sin fondo |
| Ahora / activo / interruptor encendido | cian `#00B8D9` (horario al aire de la Guía, barra de avance, interruptor) |
| Recordatorio | anillo cian (borde de 1,5 dp, sin relleno) junto al título |

El foco nunca es un fondo de color, un velo, un recuadro ni una línea. Sin puntos verdes ni
subrayados en el contenido.

## Movimiento

Todo pasa por `Motion.java` (mockup interactivo en `Codex/mockups/animaciones/`):

- **Resorte**: `PathInterpolator(0.34, 1.42, 0.64, 1)`; líneas y marcos, `(0.34, 1.3, 0.64, 1)`.
- **Entrar**: sube (OSD 22 dp, filas 14 dp) con resorte en 620 ms y fundido en 350 ms;
  escalonado 55 ms (Guía 45 ms por fila). **Salir**: baja 8 dp y se funde en 220 ms.
- **Foco**: solo texto blanco en negrita (número de canal 9→10 sp), sin marcos ni líneas
  viajeras. En el Pulso la barra marcada se ensancha y se pone blanca. Si una flecha no tiene
  destino, lo marcado rebota 5 dp (320 ms).
- **Cambio de canal**: velo negro en 140 ms que se abre en 450 ms con el primer cuadro.
- El video nunca se anima: solo alfa, traslación y escala; con animaciones apagadas termina al
  instante.

## Tipografía y jerarquía (Roboto)

- **Etiqueta de sección / eyebrow**: MAYÚSCULAS, espaciado 0,2 em, Roboto Medium
  (`@font/roboto_medium`), blanco al 42 % (secciones) o 60–62 % (eyebrow «001 · TVN · NACIONALES»).
- **Título**: negrita, interletrado −0,015 em (selector 30 sp; escenas 28 sp; detalle de Guía ≈30 sp).
- **Opción / fila**: regular; su detalle (subtítulo, horario, Mbps) más pequeño y al 40–50 %.
- **Datos de solo lectura** (señal, estado del servicio, atajos): rejilla sin recuadro, etiqueta
  pequeña tenue arriba y valor debajo.
- **Línea técnica** al final (resolución · fps · códec · bitrate): pequeña y al 36–40 %.
- Sombra de texto suave (≈10 px, negro al 45 %) para leer sobre video claro.

## Componentes

- **Pestañas / filtros**: fila de texto arriba a la izquierda, precedida por el nombre de la
  pantalla en eyebrow («GUÍA», «OPCIONES»); la activa en negrita con línea debajo. Reloj a la
  derecha como texto («Miércoles 14 · **00:20**»), sin caja.
- **Selector «Fuentes y calidades»**: franja inferior sobre un difuminado que sube del borde,
  sin cajas ni píldoras. Arriba la etiqueta («FUENTES Y CALIDADES · 036 · ESPN 2»), la calidad en
  uso grande (30 sp) con «Mbps · fps» al lado y la etiqueta «INTERLACED»/«PROGRESSIVE»; a la
  derecha, las acciones de texto («Cambio automático» con interruptor, «Ocultar en esta TV»,
  «Papelera» en rosa). Debajo, columnas alineadas arriba:
  - **Calidad**: opciones de texto (Auto, 1080p, 720p…) con su subvalor (Mbps o «según la red»);
    la elegida lleva «EN USO» cian bajo el título; el foco es negrita blanca. Nunca pantallas en
    cajas anidadas ni puntos.
  - **Señales = «Pulso»**: trazos verticales finos (1,5 dp) con alto según bitrate (máx. 25 dp);
    cian el que suena, blanco el enfocado y blanco tenue el resto; número debajo solo con foco o
    en uso. Máximo 10 a la vista; con más se desplazan lateralmente sin flechas, base ni pistas.
    Debajo, una línea de detalle («RESPALDO 07 DE 11  720p · 4.9 Mbps · 60 fps»). Sin divisores.
  - **Proveedores**: las señales directas van al centro bajo «LISTA M3U» (o «HIGHFLY») y las
    versiones TvVoo a la derecha como filas de texto (calidad, fps y país; sin bitrate; «Sin
    señal» tenue, «Probando…» al consultar), tres a la vista; con más se desplazan.
  - **Navegación**: al abrir, el foco está en lo que suena. ◀ ▶ recorre y da la vuelta entre grupos
    (señales → versiones → calidades → acciones); ▲ ▼ dentro del grupo. La línea técnica
    (resolución · fps · códec · bitrate) va al final, sin punto de estado. Se cierra con Atrás.
- **Opciones elegibles** (calidades, versiones, regiones, Estándar|Invertidos, MP2, túnel):
  título 12 sp, subvalor 7 sp y «EN USO» 6,2 sp cian si está elegida; pasan a otra línea si no
  caben. Foco solo en negrita blanca; ◀ ▶ recorre la fila y ▲ ▼ salta a la línea vecina.
- **Filas de ajuste**: título 13 sp + detalle 9 sp; la acción o el valor (11 sp) a la derecha o
  debajo como texto («Elegir otra ›», «100 % ›», «Vincular ›»). Los botones también son texto.
- **Interruptor**: pastilla pequeña, cian encendida y gris apagada; es el único elemento
  «sólido» permitido. En Canales los interruptores de las listas llevan «ENCENDIDA»/«APAGADA» a
  su izquierda (cian/gris) en filas de 830 dp; con foco solo cambia la **negrita**, sin línea.
- **Aviso breve**: línea centrada abajo a 23 dp, etiqueta 6,5 sp espaciada (55 %) y mensaje 12 sp
  (94 %) sobre sombra radial de 280 × 60 dp; sin panel.
- **Carga «Conectando»**: velo oscuro; centro a 239 dp con kicker cian 7,5 sp, paso 7,5 sp al
  45 % y línea de 80 × 1 dp con tramo cian; abajo izquierda canal 7,5 sp y programa 25 sp; abajo
  derecha reloj 34 sp light y fecha 7,5 sp; el OSD se oculta mientras carga.
- **Barra de avance**: línea de 1 dp, fondo blanco al 18 % y avance cian. Toda barra usa el estilo
  `Widget.VibeM3U.LineProgress` (`drawable/line_progress.xml`, 0.6.78); sin avance conocido es la
  misma línea en cian tenue, quieta.
- **Título del programa**: una sola línea; se desplaza solo si no cabe.
- **Datos técnicos del OSD** (0.6.78–0.6.80): dos filas abajo a la derecha, solo los datos
  («1920 × 1080 · 30 FPS · H.264 · 4.4 Mbps» y «AC-3 · 5.1 · 48 kHz · 384 kbps · Español»), sin
  punto de estado; lo que la señal no informa no se muestra. Sin datos el bloque no reserva
  espacio: el reloj y la fecha quedan abajo y suben animados al aparecer las filas.
- **Guía** (0.7.06, «implícita»): sin bloques, rieles, puntos ni subrayados. Cada título y su
  horario empiezan donde empieza su tramo en el eje; la duración se lee en el horario y en el
  ancho. Horarios `HH:mm – HH:mm`; los que están al aire van en **cian** y el resto en blanco
  tenue. Títulos: futuro 55 %, pasado 40 % y al aire 86 %; **foco** = título blanco en negrita
  (el horario sigue cian si está al aire) y número de canal de 10 sp (el resto, 9 sp). Filas
  cada 34 dp. Hora actual cian sobre el eje con su marca corta. Recordatorio con anillo cian.
  Referencia: `docs/diseno/guia-implicita-app.jpg`.

## Opciones (mockups `options.html` y `rediseno-pendiente/opciones-premium.html`)

- Siete pestañas con el encabezado de la Guía (eyebrow, pestaña activa en negrita con línea fina y
  reloj) y contenido a todo el ancho con márgenes de 32/36 dp, sin tarjetas. Tipografía: títulos
  13 sp, detalle 9 sp, acciones/valores 11 sp, secciones 7,5 sp en mayúsculas; opciones elegibles
  con título 12 sp, subvalor 7 sp y «EN USO» cian; foco solo negrita blanca, sin líneas.
- **En reproducción**: dos columnas; izquierda con canal, programa (28 sp), calidad en texto,
  subtítulos, audio, sincronía, fuente y logo; derecha con Información de la señal en rejilla de
  dos columnas (decodificadores lado a lado).
- **Video y audio**: sección Reproducción y dos interruptores en filas de 590 dp.
- **Interfaz**: Botones de canal como opciones de texto y atajos en grilla 3×2 de 780 dp.
- **Recordatorios**: programados en texto (título 13 sp y canal · hora con hora cian;
  «Hoy»/«Mañana») y avisos en filas de 740 dp.
- **Canales**: listas en filas de 830 dp (rótulo 155, dirección 490, estado e interruptor a la
  derecha), Guardar/Cancelar bajo la dirección; contenido adicional y ocultos en filas de 740 dp
  (la sección de ocultos siempre visible, aunque sean 0).
- **Proveedores**: dos columnas (410/400 dp); proveedores con interruptor; derecha con Highfly
  Premium (vincular o plan con detalles, Gestionar y Región con «EN USO») y Avanzado.
- **Sistema**: dos columnas; izquierda con Vinculaciones (GitHub apilado), Actualización y
  Reproducción (MP2 y túnel como opciones de texto con «EN USO»); derecha con Estado del servicio
  en tres celdas (valor y hora) y Aplicación.
- Highfly Premium aparece solo en Proveedores; Sistema › Vinculaciones solo GitHub. Debajo de
  Opciones solo se ve el video.

## Escenas (mockups `app-actualizada/` y `rediseno-pendiente/`)

- Salir, papelera, actualización, mejor calidad, error y confirmaciones: bloque de 760 dp abajo a
  la izquierda a 32/74 dp; kicker 7,5 sp, título 28 sp, mensaje 11 sp (ancho 590 dp), acciones de
  texto 12 sp (foco negrita blanca), peligro rosa y nota 9 sp al 45 %. La papelera con respaldos
  conserva foco inicial en Cancelar.
- Error: sin logo; «SIN SEÑAL» en rosa, título 28 sp, mensaje 11 sp, acciones y pista; reloj
  38 sp light, fecha en mayúsculas y código abajo a la derecha; fuentes probadas sin puntos.
- Mejor calidad: «Seguir así» y «Cambiar» (foco inicial) y barra fina de tiempo.
- Vincular GitHub y Highfly Premium: velo oscuro lateral, bloque de 610 dp a 32/241 dp con
  título 28 sp, mensaje, código grande en light (39 sp GitHub; 44 sp los dígitos Premium con
  cuenta regresiva cian), estado 10 sp y Cancelar; QR blanco de 150 dp a la derecha a 36/265 dp.
- Recordatorio: bloque de 290 dp arriba a la derecha a 39/36 dp sobre sombra radial; anillo cian
  y «RECORDATORIO · VIBEM3U» cian, título 21 sp, canal · hora con la hora en cian y «Ver» en
  negrita.

## Al implementar

- Un bloque generador por pantalla; medir sobre fotogramas reales y claros (TVN, Mega) y probar
  foco y navegación en el emulador `VibeTV` antes de entregar.
