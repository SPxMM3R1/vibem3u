"""Ventanas chicas en el lenguaje aprobado el 21 dic: salir, error, recordatorio y aviso.

Textos, posiciones relativas y comportamiento salen del main 5c78b89 (dialog_exit,
playback_error_overlay, reminder_overlay, notice_overlay y su código). Solo cambia lo visual:
márgenes del OSD (32/36 dp y 24 dp abajo), filas cada 24 dp y foco en amarillo sin subrayado.
Uso: python3 ventanas_24.py <salir|error|error-todas|recordatorio|aviso|sincronia|papelera> [salida]
"""
import sys
from PIL import Image, ImageDraw, ImageFilter
from lib import background, veil, wpx, fpx, text, logo, CYAN, WHITE

QUE = sys.argv[1]
OUT = sys.argv[2] if len(sys.argv) > 2 else f"22-{QUE}.png"
YEL, AMBAR, ROSA = (0xFF, 0xD5, 0x4A), (0xFF, 0xC2, 0x66), (0xFF, 0x9A, 0x9A)
# Datos de muestra (los textos fijos son los de la app)
CAUSA, DONDE, LOGO = "La señal ya no está en esa dirección.", "056 · TNT", ("tnt.png", 56, 56)   # máx. 28 dp, como hoy
CODIGO, HORA, TRIED = "Código 3001404", "17:30", ["Directo", "Respaldo 1", "Respaldo 2"]
STEP, L, R, Y3 = 48, 64, 1920 - 72, 1032
im = Image.new("RGB", (1920, 1080)) if QUE.startswith("error") else background("fondo-espn5.jpg" if QUE == "papelera" else "fondo-cnn.jpg")
if QUE in ("salir", "papelera"):
    veil(im, [(0, .86), (.34, .62), (.62, .24), (1, .12)], [(0, .16), (.30, .20), (.52, .50), (.78, .92), (1, .98)])


def shade(cx, cy, rx, ry, al):
    """Sombra ovalada suave bajo el texto, sin panel (como hoy)."""
    global im
    m = Image.new("L", (480, 270), 0)
    ImageDraw.Draw(m).ellipse([(cx - rx) / 4, (cy - ry) / 4, (cx + rx) / 4, (cy + ry) / 4], fill=int(255 * al))
    m = m.filter(ImageFilter.GaussianBlur(min(rx, ry) / 4 * .34)).resize((1920, 1080), Image.BICUBIC)
    im.paste((2, 5, 9), (0, 0), m)


if QUE == "recordatorio":
    shade(1560, 90, 800, 330, 1)
if QUE == "sincronia":
    shade(240, 1100, 1250, 330, 1)
if QUE == "aviso":
    shade(960, 1100, 1150, 270, 1)
d = ImageDraw.Draw(im, "RGBA")


def t(x, y, s, size, weight="Regular", color=WHITE, alpha=1.0, ls=0.0):
    return text(d, x, y, s, fpx(size, weight), color, alpha, ls)


def acciones(y, labels, x=L, foco=0, color=None):
    """La primera tiene el foco: amarillo y más peso. Sin subrayado."""
    for k, s in enumerate(labels):
        on = k == foco
        w = "SemiBold" if on else "Regular"
        c = YEL if on else (color or {}).get(k, WHITE)
        t(x, y, s, 22, w, c, 1 if on else (.85 if c != WHITE else .66))
        x += wpx(s, 22, w) + 46


def wrap(s, size, width):
    out, cur = [], ""
    for w in s.split():
        n = (cur + " " + w).strip()
        if wpx(n, size) > width and cur:
            out.append(cur); cur = w
        else:
            cur = n
    return out + [cur]


def parrafo(ybase, s):
    """Párrafo que termina en ybase; devuelve la línea base de la primera línea."""
    ls = wrap(s, 22, 900)
    for k, l in enumerate(ls):
        t(L, ybase - (len(ls) - 1 - k) * 33, l, 22, "Regular", WHITE, .74)
    return ybase - (len(ls) - 1) * 33


if QUE == "salir":
    acciones(Y3, ["Salir", "Seguir viendo"])
    y = parrafo(Y3 - STEP - 8, "El canal se detendrá y la app se cerrará.")
    t(L, y - STEP, "¿Salir de la app?", 56, "Bold", WHITE, 1, -.015)

elif QUE == "papelera":
    acciones(Y3, ["Pasar el respaldo a principal", "Borrar todo", "Cancelar"], foco=2, color={1: ROSA})
    y = parrafo(Y3 - STEP - 8, "Tiene 14 respaldos. El primero es ESPN 4 190.60.46.228 · 720p · 1.1 Mbps.")
    t(L, y - STEP, "¿Enviar ESPN 4 a la papelera?", 56, "Bold", WHITE, 1, -.015)
    t(L, y - STEP - 72, "LISTA M3U · GITHUB", 15, "Medium", WHITE, .62, .2)

elif QUE == "sincronia":
    from PIL import ImageFont
    dj = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 17)
    x = text(d, L, Y3 - 4, "◀", dj, WHITE, .6) + 14
    x = t(x, Y3, "0 ms", 48, "Light", YEL, 1) + 14
    x = text(d, x, Y3 - 4, "▶", dj, WHITE, .6) + 44
    t(x, Y3 - 32, "SINCRONÍA DEL AUDIO · SOLO ESTE CANAL", 15, "Medium", WHITE, .62, .2)
    for a, b in (("OK", "guarda"), ("▼", "original"), ("Atrás", "cancela")):
        x = (text(d, x, Y3, a, dj, WHITE, .92) if a == "▼" else t(x, Y3, a, 18, "SemiBold", WHITE, .92)) + 8
        x = t(x, Y3, b, 18, "Regular", WHITE, .66) + 24

elif QUE.startswith("error"):
    todas = QUE == "error-todas"
    from PIL import ImageFont
    dj = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 15)
    x = text(d, L, Y3, "▲ ▼ ", dj, WHITE, .5)
    t(x, Y3, "cambia de canal", 18, "Regular", WHITE, .5)
    acciones(Y3 - STEP, ["Reintentar", "Otra fuente"])
    y = Y3 - 2 * STEP - 8
    if todas:
        x = L
        for s in TRIED:
            x = t(x, y, s, 20, "Regular", WHITE, .55) + 12
            d.ellipse([x, y - 11, x + 8, y - 3], fill=ROSA + (217,)); x += 32
        y -= STEP
        y = parrafo(y, "Se probaron todas las fuentes de este canal. La transmisión podría estar caída en este momento.")
        titulo = "Ninguna señal respondió"
    else:
        y = parrafo(y, CAUSA + " Puede ser algo pasajero: vuelve a intentarlo o prueba otra fuente.")
        titulo = "No se pudo abrir el canal"
    y -= STEP
    t(L, y, titulo, 56, "Bold", WHITE, 1, -.015)
    y -= 72
    x = t(L, y, "SIN SEÑAL", 15, "Medium", AMBAR, 1, .2)
    t(x, y, " · " + DONDE, 15, "Medium", WHITE, .62, .2)
    lg = logo(*LOGO); im.paste(lg, (L, y - 34 - lg.height), lg)
    d = ImageDraw.Draw(im, "RGBA")
    t(R - wpx(HORA, 76, "Light", -.01), Y3 - 2 * STEP, HORA, 76, "Light", WHITE, 1, -.01)
    f_ = "LUNES 21 DE DICIEMBRE"
    t(R - wpx(f_, 15, "Medium", .2), Y3 - STEP, f_, 15, "Medium", WHITE, .62, .2)
    t(R - wpx(CODIGO, 20), Y3, CODIGO, 20, "Regular", WHITE, .5)

elif QUE in ("recordatorio", "aviso"):
    def reloj(cx, cy, rr):
        d.ellipse([cx - rr, cy - rr, cx + rr, cy + rr], outline=WHITE + (235,), width=2)
        d.line([(cx, cy - rr * .55), (cx, cy), (cx + rr * .45, cy + rr * .15)], fill=WHITE + (235,), width=2)
    if QUE == "recordatorio":           # arriba a la derecha, 280 dp, como hoy
        x0 = R - 560
        reloj(x0 + 9, 92, 9)
        x = t(x0 + 32, 98, "RECORDATORIO", 15, "Medium", WHITE, .92, .2)
        t(x, 98, " · VIBEM3U", 15, "Medium", WHITE, .62, .2)
        t(x0, 98 + STEP + 4, "Prueba de aviso", 44, "Bold", WHITE, 1, -.015)
        acciones(98 + 2 * STEP + 8, ["Ver"], x0)
    else:                               # una línea abajo al centro, como hoy
        k, tx = "RECORDATORIO", "Matilda · Lun 21 · 17:39"
        w = 32 + wpx(k, 15, "Medium", .2) + 18 + wpx(tx, 22)
        x0 = 960 - w / 2
        reloj(x0 + 9, Y3 - 7, 9)
        x = t(x0 + 32, Y3, k, 15, "Medium", WHITE, .55, .2)
        t(x + 18, Y3, tx, 22, "Regular", WHITE, .92)

im.convert("RGB").save(OUT); print(OUT)
