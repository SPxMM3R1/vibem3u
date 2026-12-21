"""«Conectando» en el lenguaje aprobado el 21 dic.

Contenido y comportamiento del main 5c78b89 (loading_panel, WavyProgressView y MainOverlays):
onda de 230 x 14 dp al centro, «CONECTANDO» y el paso actual; sobre negro todo va al 70 %.
Solo cambia lo visual: el paso se lee como texto normal (11 sp) en vez de mayúsculas de 7,5 sp,
cian único #00B8D9 y OSD aprobado abajo.
Uso: python3 conectando_24.py <red|senal|lista|inestable> [salida]
"""
import math, sys
from PIL import Image, ImageDraw, ImageFilter
from lib import background, wpx, fpx, text, logo, CYAN, WHITE

QUE = sys.argv[1]
OUT = sys.argv[2] if len(sys.argv) > 2 else f"23-conectando-{QUE}.png"
AMBAR = (0xFF, 0xC2, 0x66)
PASO = {"red": "Esperando la conexión a internet", "senal": "Validando playlist HLS",
        "lista": "Descargando lista de canales",
        "inestable": "Buffer insuficiente · esperando segmentos"}[QUE]
STEP, L, R, Y3 = 48, 64, 1920 - 72, 1032
sobre_video = QUE == "inestable"
im = background("fondo-espn5.jpg") if sobre_video else Image.new("RGB", (1920, 1080))
if sobre_video:                          # sombra suave solo tras la onda y el texto
    m = Image.new("L", (480, 270), 0)
    ImageDraw.Draw(m).ellipse([240 - 130, 135 - 34, 240 + 130, 135 + 38], fill=205)
    im.paste((2, 5, 9), (0, 0), m.filter(ImageFilter.GaussianBlur(18)).resize((1920, 1080), Image.BICUBIC))
d = ImageDraw.Draw(im, "RGBA")


def t(x, y, s, size, weight="Regular", color=WHITE, alpha=1.0, ls=0.0):
    return text(d, x, y, s, fpx(size, weight), color, alpha, ls)


def onda(cx, cy, w=460, desde=0.0, hasta=.86):
    """Onda real: 6 ondas por ancho, 3 dp de amplitud, trazo 2,5 dp y bordes difuminados."""
    S = 4
    m = Image.new("L", (w * S, 28 * S), 0)
    dm = ImageDraw.Draw(m)
    r = 2.5 * S
    for i in range(int(w * desde * S), int(w * hasta * S)):
        x = i / S
        y = 14 + 6 * math.sin(x / w * math.pi * 12)
        p = x / w
        a = min(1, p / .22, (1 - p) / .22)
        dm.ellipse([i - r, y * S - r, i + r, y * S + r], fill=int(255 * max(0, a)))
    m = m.resize((w, 28), Image.LANCZOS)
    im.paste(CYAN, (int(cx - w / 2), int(cy - 14)), m)


def centro(y, s, *a, ls=0.0, **k):
    t(960 - wpx(s, a[0], a[1], ls) / 2, y, s, *a, ls=ls, **k)


onda(960, 502)
if sobre_video:
    centro(502 + STEP, "SEÑAL INESTABLE", 15, "Medium", AMBAR, 1, ls=.2)
else:
    centro(502 + STEP, "CONECTANDO", 15, "Medium", WHITE, .62, ls=.2)
centro(502 + STEP + 38, PASO, 22, "Regular", WHITE, .86)

if QUE in ("red", "senal"):              # OSD aprobado, mismo programa que la captura
    lg = logo("star-tve.png", 167, 71)
    im.paste(lg, (L, 864 - 34 - lg.height), lg)
    d = ImageDraw.Draw(im, "RGBA")
    t(L, 864, "022 · STAR TVE · INTERNACIONAL", 15, "Medium", WHITE, .62, .2)
    t(L, 936, "Operación África", 56, "Bold", WHITE, 1, -.015)
    by = Y3 - STEP - 7
    d.rectangle([L, by, L + 300, by + 1], fill=WHITE + (46,))
    d.rectangle([L, by, L + 240, by + 1], fill=CYAN + (255,))
    x = t(L + 320, Y3 - STEP, "QUEDAN 16 MIN", 15, "Medium", CYAN, 1, .14) + 14
    t(x, Y3 - STEP, "19:35 – 20:55", 20, "Regular", WHITE, .62)
    x = t(L, Y3, "DESPUÉS · 20:55", 15, "Medium", WHITE, .45, .2) + 14
    t(x, Y3, "Órbita Laika", 22, "Regular", WHITE, .86)
    # Columna derecha como hoy: sin datos técnicos el reloj baja una fila; con un mensaje, sube.
    baja = 0 if QUE == "red" else STEP
    t(R - wpx("20:39", 76, "Light", -.01), 936 + baja, "20:39", 76, "Light", WHITE, 1, -.01)
    f_ = "LUNES 21 DE DICIEMBRE"
    t(R - wpx(f_, 15, "Medium", .2), Y3 - STEP + baja, f_, 15, "Medium", WHITE, .62, .2)
    if QUE == "red":
        t(R - wpx("Source error", 20), Y3, "Source error", 20, "Regular", WHITE, .62)   # texto de hoy (falla)
if not sobre_video:                      # sobre negro, todo al 70 % como hoy
    im = im.point(lambda v: int(v * .7))
im.save(OUT); print(OUT)
