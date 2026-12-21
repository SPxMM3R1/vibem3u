"""Selector «Fuentes y calidades»: las tres columnas como pulso de barras (propuesta 21 dic).

Igual que selector_reordenado.py (0.7.07 reordenado, todo apoyado a 24 dp del borde inferior), pero
Señales y TvVoo son la misma pieza (Calidad sigue como fila de texto): una barra por versión, alto = bitrate, sin barra si no
abre. Así caben 15+ versiones de TvVoo sin chocar con la línea técnica.
- En uso = barra y marca en cian (con el foco en otra columna pasa a blanco).
- Bajo las barras solo van las marcas del en uso y del foco; el 720p grande muestra resolución,
  bitrate y fps de la versión con foco.
Uso: python3 selector_pulsos.py [calidad|senales|tvvoo] [salida.png]
"""
import sys
from PIL import ImageDraw
from lib import background, veil, wpx, fpx, text, CYAN, WHITE, PINK

# Navegación (pedido 21 dic): ← → recorre bloques: Calidad, Señales, TvVoo, Ocultar, Papelera.
# Enter entra a un bloque y ← → recorre sus versiones; Atrás sale al bloque, otro Atrás cierra.
# Estados: nav-<bloque> (foco en el bloque) o dentro-<bloque> (foco en una versión del bloque).
STATE = sys.argv[1] if len(sys.argv) > 1 else "nav-senales"
OUT = sys.argv[2] if len(sys.argv) > 2 else f"07-nav-{STATE}.png"
MODE, BLOCK = STATE.split("-")            # nav | dentro ; calidad | senales | tvvoo | ocultar
INSIDE = MODE == "dentro"
HERO = {"senales": ("720p", "4.9 Mbps · 60 fps", "PROGRESSIVE"),
        "tvvoo":   ("1080p", "6.2 Mbps · 50 fps", "PROGRESSIVE")}.get(BLOCK) if INSIDE else None
HERO = HERO or ("720p", "3.4 Mbps · 60 fps", "PROGRESSIVE")      # navegando: lo que suena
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


# Todo el bloque se apoya en el borde inferior: marcas a 24 dp del borde (Y3), pulso encima,
# encabezados 24 dp sobre el pulso, 720p 24 dp más arriba y título 36 dp sobre el 720p.
Y_VAL = Y3 - 26
Y_HEAD = Y_VAL - STEP
Y_BIG = Y_HEAD - STEP
Y_KICK = Y_BIG - 72

t(L, Y_KICK, "FUENTES Y CALIDADES · 025 · ESPN 5", 15, "Medium", WHITE, .62, .2)
x = t(L, Y_BIG, HERO[0], 58, "Bold", WHITE, 1, -.015) + 22
x = t(x, Y_BIG, HERO[1], 24, "Regular", WHITE, .62) + 22
t(x, Y_BIG, HERO[2], 13, "Medium", WHITE, .45, .16)

def header(x0, label, block):
    """Encabezado de bloque. La sección actual va en amarillo (pedido 21 dic): con foco de bloque
    sin subrayado; dentro del bloque se distingue porque una versión tiene el foco."""
    if MODE == "nav" and BLOCK == block:
        t(x0, Y_HEAD, label, 15, "SemiBold", YELLOW, 1, .2)
    elif INSIDE and BLOCK == block:
        t(x0, Y_HEAD, label, 15, "SemiBold", YELLOW, 1, .2)
    else:
        t(x0, Y_HEAD, label, 15, "Medium", WHITE, .42, .2)


def inuse_cyan(block):
    """Navegando, el en uso va en cian en todos los bloques; dentro de uno, solo en ese."""
    return not INSIDE or BLOCK == block


YELLOW = (0xFF, 0xD5, 0x4A)
PITCH = 18
BOTTOM = Y3 - 22          # las barras crecen hacia arriba desde aquí
PULSE_K = 0.8             # máx. 46 → 37 px: cabe entre el encabezado y las marcas
GAP = 88


def pulse(x0, header, bars, column):
    """bars: (alto, tipo, marca). tipo: inuse | focus | inuse+focus | none | ''. Devuelve x final."""
    globals()["header"](x0, header, column)
    focused_here = INSIDE and BLOCK == column
    x = x0
    for h, kind, label in bars:
        inuse = "inuse" in kind
        focus = "focus" in kind and focused_here
        # En uso en cian (blanco si el foco está dentro de otro bloque); foco = barra blanca plena.
        if kind == "none":
            color, a = WHITE, .14
        elif inuse and inuse_cyan(column):
            color, a = CYAN, 1
        elif focus:
            color, a = WHITE, 1
        elif inuse:
            color, a = WHITE, .70
        else:
            color, a = WHITE, .26
        w = 2 if kind == "none" else 3
        d.rectangle([x, BOTTOM - h * PULSE_K, x + w - 1, BOTTOM - 1], fill=color + (int(255 * a),))
        if label and (inuse or focus):
            lw = wpx(label, 13, "Medium", .04)
            t(x + 1.5 - lw / 2, Y3, label, 13, "Medium", color, a, .04)
        x += PITCH
    return x0 + max(PITCH * (len(bars) - 1) + 3, wpx(header, 15, "Medium", .2))


A = L
# Calidad sigue como fila de texto (resolución + Mbps pegado); solo Señales y TvVoo son pulso.
header(A, "CALIDAD", "calidad")
x = A
for val, sub, inuse in [("Auto", "según la red", False), ("480p", "1.2 Mbps", False),
                        ("720p", "3.4 Mbps", True), ("1080p", "4.9 Mbps", False)]:
    cyan = inuse and inuse_cyan("calidad")
    col = CYAN if cyan else WHITE
    t(x, Y_VAL, val, 24, "Regular", col, 1 if cyan else .88 if inuse else .62)
    t(x, Y3, sub, 14, "Regular", col, .80 if cyan else .60 if inuse else .42)
    x += max(wpx(val, 24), wpx(sub, 14)) + 38
B = x - 38 + GAP
C = pulse(B, "SEÑALES · LISTA M3U · 11",
          [(26, "inuse", "P"), (23, "", None), (17, "", None), (12, "", None), (20, "", None),
           (9, "", None), (14, "", None), (46, "focus", "07"), (22, "", None), (12, "", None),
           (7, "none", None)], "senales") + GAP
END = pulse(C, "TVVOO · 8 VERSIONES",
            [(36, "", "UK"), (46, "focus", "UK"), (30, "", "DE"), (18, "", "DE"), (40, "", "ES"),
             (24, "", "IT"), (16, "", "FR"), (7, "none", "PT")], "tvvoo")
print("columnas", A, B, C, "fin", END)

# Derecha: acciones sobre la línea técnica.
acts = [("Ocultar en esta TV", WHITE, .62), ("Papelera", PINK, 1)]
x = R
for s, c, a in reversed(acts):
    focus = MODE == "nav" and (BLOCK == "ocultar" and s.startswith("Ocultar"))
    x -= wpx(s, 22, "Medium" if focus else "Regular")
    t(x, Y2, s, 22, "Medium" if focus else "Regular", YELLOW if focus else c, 1 if focus else a)
    x -= 34
tech = "1280 × 720 · 60 FPS · H.264 · 3.4 Mbps · AC-3 5.1 · 384 kbps"
print("inicio tech", R - wpx(tech, 15))
t(R - wpx(tech, 20), Y3, tech, 20, "Regular", WHITE, .62)   # 10 sp (antes 7,5)

im.save(OUT)
print(OUT)
