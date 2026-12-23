"""Velo del OSD: el de la 0.7.08 (misma forma y suavidad), menos alto.

La sombra lateral, la de abajo y la de la hora se achican juntas en vertical, para que el velo
empiece 58,5 dp sobre el contenido: con el detalle del programa sube con él.
Uso: python3 osd_velo.py <corto|largo|detalle> [salida]
CLARO=1 aclara el video, para ver si el texto se lee.
"""
import os
import sys
import numpy as np
from PIL import Image, ImageDraw
from lib import background, wpx, fpx, text, logo, CYAN, WHITE

CASO = sys.argv[1]
OUT = sys.argv[2] if len(sys.argv) > 2 else f"osd-velo-{CASO}.png"
AIRE = 117                               # 58,5 dp a 1080p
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
YBLOQUE = ylogo + lg.height - 63         # comienzo de osd_hero, medido en la app

CX, CY = R - wpx("18:52", 76, "Light", -.01) / 2, Y1 - 27      # centro de la hora


def suave(v):
    v = np.clip(v, 0, 1)
    return v * v * (3 - 2 * v)


def velo(im):
    """OsdScrimView: tres sombras negras superpuestas, medidas de la 0.7.08 por la escala k."""
    arriba = max(280, YBLOQUE - AIRE)    # nunca más alto que en la 0.7.08
    k = (1080 - arriba) / 800
    y, x = np.mgrid[0:1080, 0:1920].astype(np.float32)
    lado = np.interp(x / 1920, [0, .34, .64, 1], [.96, .90, .55, .25]) * suave((y - arriba) / 800 / k / .6)
    abajo = .92 * suave((y - 1080 + 380 * k) / 380 / k)
    hora = .78 * suave(1 - np.hypot((x - CX) / 600, (y - CY) / 300 / k))
    a = 1 - (1 - lado) * (1 - abajo) * (1 - hora)
    im.paste(Image.new("RGB", im.size), (0, 0), Image.fromarray((a * 255).round().astype("uint8")))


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
