"""Selector «Fuentes y calidades»: diseño plano de la 0.7.07 reordenado (propuesta 21 dic).

Mismo lenguaje, tamaños y velo #020509 que selector.py (0.7.07). Cambios de orden:
- Todo se apoya en una sola línea base a 24 dp del borde inferior (y = 1032 px): la última línea
  de Calidad (Mbps), de Señales (P / 07), de TvVoo y la línea técnica terminan a la misma altura.
- Ritmo vertical de 24 dp (48 px): 720p, CALIDAD, valores, marcas del pulso, filas de TvVoo,
  acciones y línea técnica. El título va 36 dp sobre el 720p y cada Mbps pegado a su resolución.
- En uso = resolución y bitrate en cian (sin etiqueta «EN USO»). Sin la línea «Respaldo 07 de 11».
- Estado `senales` (foco en la barra 07): el en uso de Calidad pasa a blanco y el 720p grande muestra
  resolución, bitrate y fps del respaldo con foco.
Uso: python3 selector_reordenado.py [calidad|senales] [salida.png]
- Cuatro columnas: Calidad, Señales, TvVoo y, a la derecha, acciones sobre la línea técnica.
- «Cambio automático» sale del selector (está en Opciones › Video y audio, #168).
- Línea técnica única, igual al OSD (#166): sin punto, con bitrate de audio y «AC-3 5.1».
"""
import sys
from PIL import ImageDraw
from lib import background, veil, wpx, fpx, text, CYAN, WHITE, PINK

STATE = sys.argv[1] if len(sys.argv) > 1 else "calidad"      # calidad | senales
OUT = sys.argv[2] if len(sys.argv) > 2 else f"05-selector-{STATE}.png"
ON_SIGNALS = STATE == "senales"
# Lo que muestra el 720p grande: lo que suena (foco en Calidad) o el respaldo con foco (07).
HERO = ("720p", "4.9 Mbps · 60 fps", "PROGRESSIVE") if ON_SIGNALS else ("720p", "3.4 Mbps · 60 fps", "PROGRESSIVE")
STEP = 48                      # 24 dp
L, R = 64, 1920 - 72
Y = [1032 - STEP * k for k in range(6)][::-1]   # líneas base: 792, 840, 888, 936, 984, 1032
_, _, _, Y1, Y2, Y3 = Y

im = background("fondo-espn5.jpg")
veil(im, [(0, .72), (.35, .42), (.65, .10), (1, 0)],
     [(0, .38), (.30, .28), (.50, .58), (.62, .86), (.72, 1), (1, 1)])
d = ImageDraw.Draw(im, "RGBA")


def t(x, y, s, size, weight="Regular", color=WHITE, alpha=1.0, ls=0.0):
    return text(d, x, y, s, fpx(size, weight), color, alpha, ls)


# Todo el bloque se apoya en el borde inferior: subtítulos a 24 dp del borde (Y3), valores pegados
# encima (Y_VAL), encabezados de columna 24 dp más arriba, 720p 24 dp sobre ellos y título 36 dp
# sobre el 720p.
Y_VAL = Y3 - 26
Y_HEAD = Y_VAL - STEP
Y_BIG = Y_HEAD - STEP
Y_KICK = Y_BIG - 72

t(L, Y_KICK, "FUENTES Y CALIDADES · 025 · ESPN 5", 15, "Medium", WHITE, .62, .2)
x = t(L, Y_BIG, HERO[0], 58, "Bold", WHITE, 1, -.015) + 22
x = t(x, Y_BIG, HERO[1], 24, "Regular", WHITE, .62) + 22
t(x, Y_BIG, HERO[2], 13, "Medium", WHITE, .45, .16)


def row(x0, items):
    """Fila de valores (24 px) con su subtítulo (14 px) pegado debajo. Devuelve el x final."""
    x = x0
    for val, sub, col, a_val, a_sub in items:
        t(x, Y_VAL, val, 24, "Regular", col, a_val)
        t(x, Y3, sub, 14, "Regular", col, a_sub)
        x += max(wpx(val, 24), wpx(sub, 14)) + 38
    return x - 38


GAP = 88
A = L
t(A, Y_HEAD, "CALIDAD", 15, "Medium", WHITE, .42, .2)
items = []
for val, sub, inuse in [("Auto", "según la red", False), ("480p", "1.2 Mbps", False),
                        ("720p", "3.4 Mbps", True), ("1080p", "4.9 Mbps", False)]:
    # En uso = cian con foco en Calidad; con foco en las señales pasa a blanco.
    cyan = inuse and not ON_SIGNALS
    items.append((val, sub, CYAN if cyan else WHITE,
                  1 if cyan else .88 if inuse else .62,
                  .80 if cyan else .60 if inuse else .42))
B = row(A, items) + GAP

t(B, Y_HEAD, "SEÑALES · LISTA M3U · 11", 15, "Medium", WHITE, .42, .2)
bars = [(26, "inuse", "P"), (23, "", None), (17, "", None), (12, "", None), (20, "", None), (9, "", None),
        (14, "", None), (46, "focus" if ON_SIGNALS else "", "07" if ON_SIGNALS else None),
        (22, "", None), (12, "", None), (7, "none", None)]
x = B
bottom = Y3 - 22          # marcas P / 07 en la línea base común; los trazos crecen hacia arriba
PULSE_K = 0.8             # cabe entre el encabezado y las marcas (máx. 37 px)
for h, kind, label in bars:
    w = 2 if kind == "none" else 3
    color, a = {"inuse": (CYAN, 1), "focus": (WHITE, 1), "none": (WHITE, .14)}.get(kind, (WHITE, .26))
    d.rectangle([x, bottom - h * PULSE_K, x + w - 1, bottom - 1], fill=color + (int(255 * a),))
    if label:
        lw = wpx(label, 13, "Medium", .04)
        t(x + 1.5 - lw / 2, Y3, label, 13, "Medium", CYAN if kind == "inuse" else WHITE, 1, .04)
    x += 18
C = B + max(18 * (len(bars) - 1) + 3, wpx("SEÑALES · LISTA M3U · 11", 15, "Medium", .2)) + GAP

t(C, Y_HEAD, "TVVOO · 3 VERSIONES", 15, "Medium", WHITE, .42, .2)
END_TVVOO = row(C, [("1080p", "50 fps · Reino Unido", WHITE, .86, .42),
                    ("1080p", "25 fps · Alemania", WHITE, .86, .42),
                    ("720p", "50 fps · Portugal · Sin señal", WHITE, .38, .30)])
print("columnas", A, B, C, "fin tvvoo", END_TVVOO)

# Derecha: acciones sobre la línea técnica.
acts = [("Ocultar en esta TV", WHITE, .62), ("Papelera", PINK, 1)]
x = R
for s, c, a in reversed(acts):
    x -= wpx(s, 22)
    t(x, Y2, s, 22, "Regular", c, a)
    x -= 34
tech = "1280 × 720 · 60 FPS · H.264 · 3.4 Mbps · AC-3 5.1 · 384 kbps"
print("inicio tech", R - wpx(tech, 15))
t(R - wpx(tech, 15), Y3, tech, 15, "Regular", WHITE, .45)

im.save(OUT)
print(OUT)
