# Rediseño aprobado (21 dic 2026)

Mockups aprobados por el usuario para pasar a la app. Cada imagen es 1920 × 1080 (1 px = 0,5 dp)
y la dibuja un script de `codigo/` (PIL) con las medidas exactas en dp/sp: **las medidas se leen
del script**, no se estiman sobre la imagen. Los scripts necesitan `assets/` (Roboto, fondos,
logos) que no está en el repo; solo se leen.

## Regla principal

**Solo cambia lo visual.** Tiempos, límites de líneas, textos, qué se muestra u oculta y qué hace
cada tecla quedan como en `main`, salvo estos cambios pedidos expresamente:
- Selector: navegación por bloques (◀ ▶ entre bloques; OK entra; Atrás sale; otro Atrás cierra).
- Opciones › Canales: sin botón «Guardar» (`save_button`); se guarda al activar o desactivar.
- Opciones › Interfaz: atajos configurables (default = atajos de hoy, «Restablecer», aprender
  botón, excluir `TV_INPUT`) y «Al apretar ▲: Canal siguiente | Canal anterior».

## Lenguaje común

- Velo de una capa `#000000` (negro puro, no el `#020509` de las imágenes y scripts: en la tele
  mini-LED el azul encendía las zonas de luz) que deja ver el video donde no hay texto; sin paneles ni cajas.
- Márgenes 32 dp a la izquierda y 36 dp a la derecha. Todo se apoya a **24 dp** del borde
  inferior, con líneas cada 24 dp.
- Foco = amarillo `#FFD54A` y más peso, **sin subrayado ni borde**. Ámbar `#FFC266` solo para
  avisos y «Sin señal». Cian `#00B8D9` = lo que estás viendo / en uso (sin etiqueta «EN USO»).
- Línea técnica: 10 sp, blanco al 62 % (OSD y selector).
- Logos: regla `LogoFit` actual, sin topes nuevos.

## Pantallas

| Pantalla | Imágenes | Script |
|---|---|---|
| OSD | `14-osd-24`, `14-osd-logos-dos-lineas` | `osd_24.py` |
| Detalle del programa | `21-detalle-*` | `detalle_24.py` |
| Guía | `25-guia-final`, `25-guia-aviso-*`, `25-velo-fila-024-comparacion` | `guia_final.py plana out.png bm2 combo <aviso>` |
| Selector | `05-selector-reordenado`, `06-pulsos-*`, `07-*` | `selector_reordenado.py`, `selector_pulsos.py` |
| Opciones › En reproducción | `15-opciones-24` | `opciones_24.py` |
| Opciones (otras pestañas) | `16-opciones-*` | `opciones_tabs.py` |
| Opciones › Interfaz (control) | `20-interfaz-*` | `interfaz_control4.py` |
| Ventanas chicas | `22-*` | `ventanas_24.py` |
| Conectando | `23-conectando-*` | `conectando_24.py` |
| GitHub, premium, adultos, actualización, mejor calidad | `24-*` | `escenas_24.py` |

Guía: sin franja «GUÍA»/hora ni pestañas; arriba «Todos ▾» amarillo y «Arriba para cambiar de
categoría» (las teclas del filtro siguen iguales); 8 filas, la última a 24 dp del borde; sin
bloques ni barras; solo el programa que estás viendo lleva «QUEDAN N MIN» en cian; recordatorio =
relojito del color del título; el velo se oscurece desde el eje de horas; los avisos van en la
línea de «Todos», alineados a la derecha, con su sombra suave (texto y duración como hoy).

Ajustes posteriores a `25-guia-final` (mandan sobre la imagen; `guia-0710.jpg`, hecha con
`guia_0710.py despues out.png`): logos centrados en su celda de 78 dp, detalle centrado entre
«Todos ▾» y la hora actual, y siete medias horas a la vista en vez de cinco.

Hora, fecha y clima arriba a la derecha: `guia-clima.jpg`, hecha con `guia_clima.py despues out.png`
(programas, temperatura y ciudad de ejemplo). Los demás íconos del clima están en `GuideClock`.
Su ciudad se escribe en Opciones › Interfaz: `ciudad-interfaz.jpg` y `ciudad-buscar.jpg`
(`interfaz_control4.py hisense ciudad` y `ciudad-buscar`).

El velo del OSD y del detalle es el de la 0.7.08 menos alto: empieza 58,5 dp sobre la fila del logo
(`osd-velo-corto.jpg`, `osd-velo-largo.jpg`, `osd-velo-detalle.jpg`, con `osd_velo.py`). Manda sobre el
de `14-osd-24` y `21-detalle-*`; la franja de la 0.7.11 (`velo_osd` de `lib.py`) ya no se usa.

Opciones › Canales: sección SEÑALES DE LOS CANALES con «Volver a la señal principal»
(`16-opciones-canales-senal-principal.jpg`, con `opciones_tabs.py`).
