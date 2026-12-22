"""Guía con los tres ajustes pedidos tras ver la 0.7.09 en la tele.

Uso: python3 guia_0710.py <antes|despues> <salida.png> [medias horas visibles]
Medidas en dp de EpgGuideView.java; canales y horarios del 22 dic 2026
y, después de las 15:00, de la guía publicada ese día.
"""
import sys
from PIL import Image, ImageDraw
from lib import (dp as P, font, width, text, ellipsize, wrap, background, veil, vertical_shade,
                 CYAN, WHITE, H)
import lib

NUEVA = sys.argv[1] != "antes"
OUT = sys.argv[2]
SLOTS = int(sys.argv[3]) if len(sys.argv) > 3 else (7 if NUEVA else 5)
CON_TEXTO = len(sys.argv) > 4
lib.VEIL = (0, 0, 0)                     # negro puro desde #210
YEL = (0xFF, 0xD5, 0x4A)
LEFT, RIGHT, GRID_LEFT = 32, 924, 150
ROW_H, PITCH = 30, 34
ROWS_TOP = 540 - 24 - ROW_H - 7 * PITCH
AXIS = ROWS_TOP - 16
START, NOW = 12 * 60, 12 * 60 + 14
END = START + 30 * SLOTS


def m(s):
    h, mi = s.split(":")
    return int(h) * 60 + int(mi)


def hm(v):
    return f"{v // 60 % 24:02d}:{v % 60:02d}"


def x_for(v):
    return P(GRID_LEFT + (min(max(v, START), END) - START) / (END - START) * (RIGHT - GRID_LEFT))


ROWS = [
    ("001", "tvn", [("11:00", "13:00", "El Medio Día"), ("13:00", "15:00", "24 horas al día"), ("15:00", "16:15", "Sucupira")]),
    ("002", "mega", [("08:00", "13:00", "Mucho Gusto"), ("13:00", "15:00", "Meganoticias Actualiza"), ("15:00", "15:45", "La Hora de Jugar"), ("15:45", "16:45", "Carmen Gloria: Fuerte y Claro")]),
    ("003", "chv", [("09:00", "13:00", "Contigo en la mañana"), ("13:00", "15:30", "CHV Noticias tarde"), ("15:30", "17:30", "Contigo en directo")]),
    ("004", "canal13", [("07:50", "13:00", "Tu Día"), ("13:00", "15:30", "Teletrece Tarde"), ("15:30", "15:40", "El Tiempo (Tarde)"), ("15:40", "16:50", "Tres Gracias")]),
    ("005", "la-red", [("12:00", "13:00", "Comisario Rex"), ("13:00", "15:00", "Al fondo hay sitio"), ("15:00", "16:00", "El Hombre Nuclear")]),
    ("006", "24-horas", [("11:00", "12:30", "24 horas a la hora"), ("12:30", "13:00", "Vía pública"), ("13:00", "15:00", "24 horas al día"), ("15:00", "15:15", "Economía DW"), ("15:15", "15:30", "Entrevistas 24"), ("15:30", "15:45", "Conciencia 24-7"), ("15:45", "16:00", "Entrevistas 24")]),
    ("007", "meganoticias", [("08:00", "12:30", "Meganoticias Ahora"), ("12:30", "13:00", "Megatiempo al Día AM"), ("13:00", "15:30", "Meganoticias alerta"), ("15:30", "17:00", "La tarde en vivo")]),
    ("008", "chv-noticias", [("09:35", "13:00", "Alerta CHV Noticias AM"), ("13:00", "15:30", "CHV Noticias tarde"), ("15:30", "16:30", "CHV Futuro")]),
]
FOCO, VIENDO = 0, 1

im = background("fondo-cnn.jpg")
veil(im, [(0, .90), (.26, .76), (.52, .38), (.74, .04), (1, 0)],
     [(0, .94), (.11, .88), (.24, .76), (.37, .66), (.43, .84), (.47, .93), (.54, .96), (.64, 1), (1, 1)])
d = ImageDraw.Draw(im, "RGBA")

x = text(d, P(LEFT), P(36), "Todos", font(10.5, "SemiBold"), YEL)
cx, cy = x + P(9), P(32)
d.line([(cx - P(3), cy - P(1.5)), (cx, cy + P(1.5)), (cx + P(3), cy - P(1.5))], fill=YEL + (255,), width=3)

# Detalle: antes, siempre desde 72 dp; ahora, centrado entre «Todos» y la hora actual del eje.
ALTO_LINEA = 11 * 1.17 * 1.35
desc = wrap("El matinal repasa las noticias de la mañana, con entrevistas en el estudio, móviles en vivo "
            "y el tiempo para todo el país.", font(11), P(450), 2) if CON_TEXTO else []
alto = len(desc) * ALTO_LINEA
EB = 72
if NUEVA:
    arriba, abajo = 36, AXIS - 13 - 5.4          # base de «Todos» y borde superior de «12:14»
    bloque = 5.4 + 79.2 + alto                    # del rótulo a la base de «Después»
    EB = round(arriba + (abajo - arriba - bloque) / 2 + 5.4)
f_lab = font(7.5, "Medium")
text(d, P(LEFT), P(EB), "TVN · 001 · NACIONALES", f_lab, WHITE, .62, .2)
text(d, P(LEFT), P(EB + 32), "El Medio Día", font(30, "Bold"), WHITE, 1, -.015)
y = EB + 42
for i, linea in enumerate(desc):
    text(d, P(LEFT), P(y + 11 * .93 + i * ALTO_LINEA), linea, font(11), WHITE, .72)
lc = y + alto + 13
d.rectangle([P(LEFT), P(lc - .5), P(LEFT + 150) - 1, P(lc + 1) - 1], fill=WHITE + (46,))
d.rectangle([P(LEFT), P(lc - .5), P(LEFT + 150 * 74 / 120) - 1, P(lc + 1) - 1], fill=CYAN + (255,))
text(d, P(LEFT + 160), P(lc + 3.2), "11:00 – 13:00 · quedan 46 min", font(9), WHITE, .62)
x = text(d, P(LEFT), P(lc + 24.2), "DESPUÉS · 13:00", f_lab, WHITE, .45, .2)
text(d, x + P(7), P(lc + 24.2), "24 horas al día", font(9), WHITE, .85)

# Eje y hora actual.
for k in range(SLOTS):
    text(d, x_for(START + 30 * k), P(AXIS), hm(START + 30 * k), font(7.5), WHITE, .42, .06)
nx = x_for(NOW)
text(d, nx - width(hm(NOW), f_lab, .06) / 2, P(AXIS - 13), hm(NOW), f_lab, CYAN, 1, .06)
a, b = int(P(AXIS + 3)), int(P(ROWS_TOP - 1))
for yy in range(a, b + 1):
    d.line([(nx - 1, yy), (nx, yy)], fill=CYAN + (int(255 - (yy - a) / (b - a) * 166),))


def pega_logo(nombre, top):
    src = Image.open(f"assets/logos/{nombre}.png").convert("RGBA")
    src = src.crop(src.split()[3].point(lambda v: 255 if v > 16 else 0).getbbox())
    r = src.width / src.height
    mw, mh, area = P(78), P(22 * 1.3), P(44 * 1.3) * P(15 * 1.3)
    w = min(mw, (area * r) ** .5, mh * r)
    img = src.resize((round(w), round(w / r)), Image.LANCZOS)
    x0 = P(LEFT + 33) + ((mw - img.width) / 2 if NUEVA else 0)
    im.paste(img, (round(x0), int(P(top + ROW_H / 2) - img.height / 2)), img)


for r, (num, lg, progs) in enumerate(ROWS):
    top = ROWS_TOP + r * PITCH
    foco_fila = r == FOCO
    ns = 10 if foco_fila else 9
    text(d, P(LEFT), P(top + ROW_H / 2 + ns * .36), num, font(ns), WHITE, 1 if r in (FOCO, VIENDO) else .42, .04)
    pega_logo(lg, top)
    d = ImageDraw.Draw(im, "RGBA")
    for ini, fin, titulo in progs:
        s, e = m(ini), m(fin)
        bl, br = x_for(s), x_for(e)
        tx, tw = bl + P(2), br - bl - P(14)
        if br - bl < P(6) or tw < P(34):
            continue
        aire = s <= NOW < e
        foco = foco_fila and aire
        f = font(10, "Bold") if foco else font(10)
        text(d, tx, P(top + 11.5), ellipsize(titulo, f, tw), f, WHITE, 1 if foco else .86 if aire else .55)
        if aire and r == VIENDO:
            text(d, tx, P(top + 25), "QUEDAN 46 MIN", font(7, "Medium"), CYAN, 1, .14)
        else:
            text(d, tx, P(top + 25), ellipsize(f"{ini} – {fin}", font(7), tw), font(7), WHITE,
                 .78 if foco else .62 if aire else .34)

vertical_shade(im, [(0, 0), (1 - 48 / H, 0), (1 - 48 * .38 / H, .94), (1, 1)])
im.save(OUT)
