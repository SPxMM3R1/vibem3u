"""OSD en el lenguaje aprobado el 21 dic (selector y guía).

Mismas letras, velo y logo que osd.py (0.7.07), pero:
- Todo apoyado en la línea base a 24 dp del borde inferior (y = 1032 px) y líneas cada 24 dp
  (48 px): a la izquierda DESPUÉS / avance / título; a la derecha línea técnica / fecha / hora.
- Una sola línea técnica, igual a la del selector (#166): sin punto, con bitrate de audio, «AC-3 5.1».
- Cian solo en lo que estás viendo: barra de avance y «QUEDAN 8 MIN» en mayúscula, como la guía.
Uso: python3 osd_24.py [salida.png]
"""
import sys
from PIL import ImageDraw
from lib import background, veil, wpx, fpx, text, logo, CYAN, WHITE

OUT = sys.argv[1] if len(sys.argv) > 1 else "14-osd-24.png"
CANAL = sys.argv[2] if len(sys.argv) > 2 else "espn5"      # espn5 | espn8 | hbofamily | hboxtreme
im = background("fondo-espn5.jpg")
veil(im, [(0, .88), (.36, .64), (.68, .14), (1, 0)],
     [(0, .26), (.34, .24), (.58, .62), (.84, .95), (1, 1)])

STEP = 48
L, R = 64, 1920 - 72
Y3 = 1032                    # 24 dp del borde
Y2 = Y3 - STEP               # 984
Y1 = Y2 - STEP               # 936
Y_EYE = Y1 - 72              # 864

from PIL import Image
from lib import ASSETS
import os


def stacked(top, bottom, gap, width=None, letters_h=None):
    """Logo en dos líneas, como LogoFit: letras + hueco + texto de abajo, mismo ancho de archivo."""
    a = Image.open(os.path.join(ASSETS, "logos", top)).convert("RGBA")
    b = Image.open(os.path.join(ASSETS, "logos", bottom)).convert("RGBA") if bottom else None
    if b is not None and b.width == a.width:
        c = Image.new("RGBA", (a.width, a.height + gap + b.height))
        c.paste(a, (0, 0)); c.paste(b, (0, a.height + gap))
    else:
        c = a
    k = width / c.width if width else letters_h / letters_px
    return c.resize((int(c.width * k), int(c.height * k)), Image.LANCZOS)


if CANAL == "espn8":
    lg = stacked("espn-8.png", "espn-8-abajo.png", 28, width=160)
elif CANAL.startswith("hbo"):
    letters_px = 110                          # alto de las letras HBO en los archivos de la familia
    lg = stacked({"hbofamily": "hbo-family.png", "hboxtreme": "hbo-xtreme.png"}[CANAL], None, 0, letters_h=40)
else:
    lg = logo("espn-5.png", 160, 200)
im.paste(lg, (L, Y_EYE - 34 - lg.height), lg)
d = ImageDraw.Draw(im, "RGBA")


def t(x, y, s, size, weight="Regular", color=WHITE, alpha=1.0, ls=0.0):
    return text(d, x, y, s, fpx(size, weight), color, alpha, ls)


# Izquierda.
t(L, Y_EYE, {"espn8": "028 · ESPN 8 · DEPORTES", "hbofamily": "112 · HBO FAMILY · CINE", "hboxtreme": "114 · HBO XTREME · CINE"}.get(CANAL, "025 · ESPN 5 · DEPORTES"), 15, "Medium", WHITE, .62, .2)
t(L, Y1, "ATP 250 de Belgrado · Final", 56, "Bold", WHITE, 1, -.015)
by = Y2 - 7
d.rectangle([L, by, L + 300, by + 1], fill=WHITE + (int(255 * .18),))
d.rectangle([L, by, L + 300 * .911, by + 1], fill=CYAN + (255,))
x = t(L + 320, Y2, "QUEDAN 8 MIN", 15, "Medium", CYAN, 1, .14) + 14
t(x, Y2, "17:30 – 19:00", 20, "Regular", WHITE, .62)
x = t(L, Y3, "DESPUÉS · 19:00", 15, "Medium", WHITE, .45, .2) + 14
t(x, Y3, "ATP Masters 1000 París · Semifinal", 22, "Regular", WHITE, .86)

# Derecha.
t(R - wpx("18:52", 76, "Light", -.01), Y1, "18:52", 76, "Light", WHITE, 1, -.01)
date = "LUNES 14 DE DICIEMBRE"
t(R - wpx(date, 15, "Medium", .2), Y2, date, 15, "Medium", WHITE, .62, .2)
tech = "1920 × 1080 · 60 FPS · H.264 · 4.1 Mbps · AC-3 5.1 · 384 kbps"
t(R - wpx(tech, 20), Y3, tech, 20, "Regular", WHITE, .62)   # 10 sp (antes 7,5)

im.save(OUT)
print(OUT)
