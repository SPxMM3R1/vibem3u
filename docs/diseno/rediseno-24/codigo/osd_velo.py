"""Velo del OSD que se adapta al contenido: se calcula con las cajas reales de cada línea.

El OSD forma una V: el contenido sube a los dos lados y baja al medio. El negro es una sola V que
sigue ese contorno, unida por abajo, sin hueco claro entre las dos columnas.
Uso: python3 osd_velo.py <corto|largo|detalle> [salida]
CLARO=1 aclara el video, para ver si el texto se lee.
"""
import os
import sys
from PIL import Image, ImageDraw, ImageFilter
from lib import background, wpx, fpx, text, logo, CYAN, WHITE

CASO = sys.argv[1]
OUT = sys.argv[2] if len(sys.argv) > 2 else f"osd-velo-{CASO}.png"
OPACIDAD, AIRE, DIFUSO, K = .92, 40, 40, 8      # px a 1080p; K: la sombra se calcula a 1/8
L, R, Y3 = 64, 1920 - 72, 1032
Y2, Y1 = Y3 - 48, Y3 - 96
TITULO = "Noticias" if CASO == "corto" else "Serie A / Milan vs. Como, Fecha 16, San Siro/Giuseppe Meazza"
SIGUE = "El tiempo" if CASO == "corto" else "ATP Masters 1000 París · Semifinal"
EYE = "025 · ESPN 5 · DEPORTES"
FECHA = "LUNES 14 DE DICIEMBRE"
TECH = "1920 × 1080 · 60 FPS · H.264 · 4.1 Mbps · AC-3 5.1 · 384 kbps"
DESC = ["Vive las emociones de los partidos de la 125 edición de la Serie A, la máxima competición",
        "futbolística de Italia, la cual es organizada por la Lega Nazionale Professionisti."]
TW = min(1480, wpx(TITULO, 56, "Bold", -.015))
detalle = CASO == "detalle"
yt = Y1 - 33 if detalle else Y1          # línea base del título: con el detalle sube
yb = Y3 if detalle else Y2               # avance
if detalle:
    yt = Y3 - 48 - 33 - 48
lg = logo("espn-5.png", 223, 42)
ylogo = yt - 72 - 34 - lg.height

izq = [(L, ylogo, L + lg.width, ylogo + lg.height),
       (L, yt - 86, L + wpx(EYE, 15, "Medium", .2), yt - 70),
       (L, yt - 44, L + TW, yt + 12),
       (L, yb - 16, L + 320 + wpx("QUEDAN 8 MIN", 15, "Medium", .14) + 14 + wpx("17:30 – 19:00", 20), yb + 4)]
if detalle:
    izq.append((L, Y3 - 48 - 33 - 20, L + max(wpx(s, 22) for s in DESC), Y3 - 48 + 6))
else:
    izq.append((L, Y3 - 18, L + wpx("DESPUÉS · 19:00", 15, "Medium", .2) + 14 + wpx(SIGUE, 22), Y3 + 6))
der = [(R - wpx("18:52", 76, "Light", -.01), Y1 - 56, R, Y1),
       (R - wpx(FECHA, 15, "Medium", .2), Y2 - 12, R, Y2),
       (R - wpx(TECH, 20), Y3 - 16, R, Y3 + 5)]


def envolvente(puntos):
    puntos = sorted(set(puntos))

    def media(ps):
        out = []
        for p in ps:
            while len(out) > 1 and ((out[-1][0] - out[-2][0]) * (p[1] - out[-2][1])
                                    - (out[-1][1] - out[-2][1]) * (p[0] - out[-2][0])) <= 0:
                out.pop()
            out.append(p)
        return out[:-1]
    return media(puntos) + media(puntos[::-1])


def velo(im):
    """Envolvente de cada columna hasta su esquina, unidas en el vértice de la V, y desenfocadas."""
    M = 40                               # margen fuera de la pantalla, para que el borde no se aclare
    m = Image.new("L", (1920 // K + 2 * M, 1080 // K + 2 * M))
    d = ImageDraw.Draw(m)
    lejos = M * K
    # vértice: a media distancia entre las columnas, a la altura de la última línea
    vx = (max(c[2] for c in izq) + min(c[0] for c in der)) / 2
    vy = max(c[1] for c in izq + der) - AIRE
    for cajas, fuera in ((izq, -lejos), (der, 1920 + lejos)):
        ps = [(vx, vy), (vx, 1080 + lejos)]
        for x0, y0, x1, y1 in cajas:
            dentro = x1 + AIRE if fuera < 0 else x0 - AIRE
            ps += [(x, y) for x in (fuera, dentro) for y in (y0 - AIRE, 1080 + lejos)]
        d.polygon([(x / K + M, y / K + M) for x, y in envolvente(ps)], fill=round(255 * OPACIDAD))
    m = m.filter(ImageFilter.GaussianBlur(DIFUSO / K))
    m = m.crop((M, M, M + 1920 // K, M + 1080 // K)).resize((1920, 1080), Image.BILINEAR)
    im.paste(Image.new("RGB", im.size), (0, 0), m)


im = background("fondo-espn5.jpg")
if os.environ.get("CLARO"):
    im = Image.blend(im, Image.new("RGB", im.size, (255, 255, 255)), .72)
velo(im)
im.paste(lg, (L, ylogo), lg)
d = ImageDraw.Draw(im, "RGBA")


def t(x, y, s, size, weight="Regular", color=WHITE, alpha=1.0, ls=0.0):
    return text(d, x, y, s, fpx(size, weight), color, alpha, ls)


t(L, yt - 72, EYE, 15, "Medium", WHITE, .62, .2)
if TW == 1480:                           # más largo que 740 dp: se desliza, con el borde desvanecido
    base = im.copy()
    t(L, yt, TITULO, 56, "Bold", WHITE, 1, -.015)
    m = Image.new("L", im.size, 255)
    md = ImageDraw.Draw(m)
    for k in range(60):
        md.line([(L + TW - 60 + k, yt - 70), (L + TW - 60 + k, yt + 24)], fill=int(255 * (1 - k / 60)))
    md.rectangle([L + TW, yt - 70, 1920, yt + 24], fill=0)
    im.paste(Image.composite(im, base, m))
    d = ImageDraw.Draw(im, "RGBA")
else:
    t(L, yt, TITULO, 56, "Bold", WHITE, 1, -.015)
d.rectangle([L, yb - 7, L + 300, yb - 6], fill=WHITE + (int(255 * .18),))
d.rectangle([L, yb - 7, L + 273, yb - 6], fill=CYAN + (255,))
x = t(L + 320, yb, "QUEDAN 8 MIN", 15, "Medium", CYAN, 1, .14) + 14
t(x, yb, "17:30 – 19:00", 20, "Regular", WHITE, .62)
if detalle:
    for k, s in enumerate(DESC):
        t(L, Y3 - 48 - 33 + 33 * k, s, 22, "Regular", WHITE, .72)
else:
    x = t(L, Y3, "DESPUÉS · 19:00", 15, "Medium", WHITE, .45, .2) + 14
    t(x, Y3, SIGUE, 22, "Regular", WHITE, .86)
t(R - wpx("18:52", 76, "Light", -.01), Y1, "18:52", 76, "Light", WHITE, 1, -.01)
t(R - wpx(FECHA, 15, "Medium", .2), Y2, FECHA, 15, "Medium", WHITE, .62, .2)
t(R - wpx(TECH, 20), Y3, TECH, 20, "Regular", WHITE, .62)
im.save(OUT)
