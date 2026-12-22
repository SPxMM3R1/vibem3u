"""Guía con hora, fecha y clima arriba a la derecha (sobre guia_0710.py despues).

Uso: python3 guia_clima.py despues <salida.png>
Medidas en dp de EpgGuideView.java; canales y horarios del 22 dic 2026
y, después de las 15:00, de la guía publicada ese día.
"""
import math
import sys
from PIL import Image, ImageDraw, ImageFilter
from lib import (dp as P, font, width, text, ellipsize, wrap, background, veil, vertical_shade, fpx, wpx,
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


def nube(q, x0, y0, s, crece, relleno):
    for cx, cy, r in ((.28, .66, .20), (.50, .55, .27), (.74, .68, .18)):
        q.ellipse([x0 + (cx - r) * s - crece, y0 + (cy - r) * s - crece,
                   x0 + (cx + r) * s + crece, y0 + (cy + r) * s + crece], fill=relleno)
    q.rectangle([x0 + .28 * s, y0 + .6 * s - crece, x0 + .74 * s, y0 + .86 * s + crece], fill=relleno)


def sol_y_nube(x0, y0, s, k=4):
    """Contorno de nube sobre un sol; la nube es transparente y recorta al sol. Dibujado a 4x."""
    n = int(s * 1.4)
    amarillo, blanco, dentro = (Image.new("L", (n * k, n * k)) for _ in range(3))
    q, o, z = ImageDraw.Draw(amarillo), .2 * s * k, s * k
    cx, cy, r, g = o + .64 * z, o + .32 * z, .19 * z, 4 * k
    q.ellipse([cx - r, cy - r, cx + r, cy + r], outline=255, width=g)
    for i in range(8):
        c, e = math.cos(math.pi / 4 * i), math.sin(math.pi / 4 * i)
        q.line([cx + c * r * 1.5, cy + e * r * 1.5, cx + c * r * 1.95, cy + e * r * 1.95], fill=255, width=g)
    nube(ImageDraw.Draw(blanco), o, o, z, 4 * k, 240)
    nube(ImageDraw.Draw(dentro), o, o, z, 0, 255)
    amarillo.paste(0, (0, 0), dentro)
    blanco.paste(0, (0, 0), dentro)
    for color, capa in ((YEL, amarillo), (WHITE, blanco)):
        im.paste(color, (round(x0 - .2 * s), round(y0 - .2 * s)), capa.resize((n, n), Image.LANCZOS))


# Hora, fecha y clima (px): margen derecho 1856, sobre una sombra ovalada.
R = 1856
sombra = Image.new("L", (480, 270))
ImageDraw.Draw(sombra).ellipse([(R - 190 - 340) / 4, -20 / 4, (R - 190 + 340) / 4, 360 / 4], fill=166)
im.paste((0, 0, 0), (0, 0), sombra.filter(ImageFilter.GaussianBlur(104.5 / 4)).resize((1920, 1080), Image.BICUBIC))
d = ImageDraw.Draw(im, "RGBA")
for s, base, px, peso, alfa, sep in (("12:14", 128, 76, "Light", 1, -.01),
                                     ("MARTES 22 DE DICIEMBRE", 176, 15, "Medium", .62, .2),
                                     ("25°", 262, 44, "Light", 1, 0),
                                     ("Parcialmente nublado · Santiago", 300, 18, "Regular", .62, 0),
                                     ("MÁX 28°  ·  MÍN 16°", 330, 14, "Medium", .45, .2)):
    text(d, R - wpx(s, px, peso, sep), base, s, fpx(px, peso), WHITE, alfa, sep)
sol_y_nube(R - wpx("25°", 44, "Light") - 72, 216, 56)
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
