"""Últimas ventanas en el lenguaje aprobado el 21 dic: mejor calidad, GitHub, premium, adultos, actualización.

Textos, contenido y foco inicial del main 5c78b89 (quality_upgrade_overlay, dialog_github_link,
dialog_premium_pair, dialog_adult_unlock, dialog_update, dialog_scene). Solo cambia lo visual.
Códigos, IP, versión y fechas son de muestra.
Uso: python3 escenas_24.py <calidad|github|premium|premium-vencido|adultos|adultos-corto|adultos-bloquear|actualizacion|actualizacion-bajando> [salida]
"""
import sys
import qrcode
from PIL import Image, ImageDraw, ImageFilter
from lib import background, veil, wpx, fpx, text, WHITE

QUE = sys.argv[1]
OUT = sys.argv[2] if len(sys.argv) > 2 else f"24-{QUE}.png"
YEL, AMBAR = (0xFF, 0xD5, 0x4A), (0xFF, 0xC2, 0x66)
STEP, L, R, Y3 = 48, 64, 1920 - 72, 1032
im = background("fondo-espn5.jpg" if QUE == "calidad" else "fondo-cnn.jpg")
if QUE == "calidad":                     # sombra solo a la derecha, tras el texto; sin panel
    m = Image.new("L", (480, 270), 0)
    ImageDraw.Draw(m).ellipse([276, 48, 560, 222], fill=250)
    im.paste((2, 5, 9), (0, 0), m.filter(ImageFilter.GaussianBlur(28)).resize((1920, 1080), Image.BICUBIC))
else:
    veil(im, [(0, .86), (.34, .62), (.62, .24), (1, .12)], [(0, .16), (.30, .20), (.52, .50), (.78, .92), (1, .98)])
d = ImageDraw.Draw(im, "RGBA")


def t(x, y, s, size, weight="Regular", color=WHITE, alpha=1.0, ls=0.0):
    return text(d, x, y, s, fpx(size, weight), color, alpha, ls)


def acciones(y, labels, x=L, foco=0, apagadas=False):
    for k, s in enumerate(labels):
        on = k == foco and not apagadas
        w = "SemiBold" if on else "Regular"
        t(x, y, s, 22, w, YEL if on else WHITE, 1 if on else (.35 if apagadas else .66))
        x += wpx(s, 22, w) + 46


def parrafo(ybase, s, ancho=900, x=L):
    """Párrafo que termina en ybase; devuelve la línea base de la primera."""
    ls, cur = [], ""
    for w in s.split():
        n = (cur + " " + w).strip()
        if wpx(n, 22) > ancho and cur:
            ls.append(cur); cur = w
        else:
            cur = n
    ls.append(cur)
    for k, l in enumerate(ls):
        t(x, ybase - (len(ls) - 1 - k) * 33, l, 22, "Regular", WHITE, .74)
    return ybase - (len(ls) - 1) * 33


def cabeza(y, kicker, titulo, color=WHITE):
    t(L, y, titulo, 56, "Bold", WHITE, 1, -.015)
    t(L, y - 72, kicker.upper(), 15, "Medium", color, .62 if color == WHITE else 1, .2)


def qr(url, pie):
    q = qrcode.QRCode(border=0, box_size=1); q.add_data(url); q.make(fit=True)
    n = q.modules_count
    k = 268 // n
    c = q.make_image().convert("RGB").resize((n * k, n * k), Image.NEAREST)
    x0, y0 = R - 300, Y3 - STEP - 300
    d.rounded_rectangle([x0, y0, x0 + 299, y0 + 299], 4, fill=WHITE + (255,))
    im.paste(c, (x0 + (300 - c.width) // 2, y0 + (300 - c.height) // 2))
    t(R - 150 - wpx(pie, 20) / 2, Y3, pie, 20, "Regular", WHITE, .62)


def vincular(kicker, titulo, mensaje, codigo, sep, estado):
    acciones(Y3, ["Cancelar"])
    t(L, Y3 - STEP, estado, 20, "Regular", WHITE, .62)
    x = L
    for c in codigo:
        x = t(x, Y3 - 2 * STEP - 14, c, 76, "Light", WHITE, 1) + sep
    y = parrafo(Y3 - 2 * STEP - 14 - 96, mensaje, 1000)
    cabeza(y - STEP, kicker, titulo)


if QUE == "calidad":
    x0, y = R - 640, 408
    t(x0, y, "MEJOR CALIDAD DISPONIBLE", 15, "Medium", WHITE, .62, .2)
    t(x0, y + 62, "ESPN 5 en 1080p", 44, "Bold", WHITE, 1, -.015)
    parrafo(y + 62 + STEP + 66, "La versión «ESPN 5 HD» entrega 1080p a 60 fps de forma estable. Ahora ves 720p. Si el cambio falla, vuelves solo a la actual.", 640, x0)
    yb = y + 62 + STEP + 66 + STEP + 8
    acciones(yb, ["Cambiar", "Seguir así"], x0)
    d.rectangle([x0, yb + 32, x0 + 219, yb + 33], fill=WHITE + (46,))
    d.rectangle([x0, yb + 32, x0 + 150, yb + 33], fill=WHITE + (190,))      # tiempo que queda (12 s)
elif QUE == "github":
    vincular("Lista M3U · GitHub", "Vincular GitHub",
             "Escanea el código con el teléfono, entra a GitHub y escribe este código. El acceso se guarda cifrado en esta TV; si GitHub entrega tokens renovables, la app los renueva automáticamente.",
             "WDJB-MJHT", 12, "Esperando la autorización en GitHub…")
    qr("https://github.com/login/device", "github.com/login/device")
elif QUE == "premium":
    vincular("Highfly Premium", "Vincula con tu teléfono",
             "Escanea el código, pega tu token o el enlace de premium.highfly.to y escribe este código. El token viaja por tu Wi-Fi, no por internet.",
             "4827", 44, "Esperando el teléfono · se cierra en 4:52")
    qr("http://192.168.1.20:40123/", "o abre 192.168.1.20:40123")
elif QUE == "premium-vencido":
    acciones(Y3, ["Vincular de nuevo", "Ver señal gratuita"])
    y = parrafo(Y3 - STEP - 8, "Venció el 20 dic 2026. Renuévalo en premium.highfly.to; el token nuevo llega a tu correo y lo vinculas en un minuto.")
    cabeza(y - STEP, "Highfly Premium · CNN", "Tu token venció", AMBAR)
elif QUE == "adultos-bloquear":
    acciones(Y3, ["Bloquear", "Cancelar"], foco=1)
    y = parrafo(Y3 - STEP - 8, "Se ocultan de inmediato. Para volver a verlos tendrás que escribir tu clave.")
    cabeza(y - STEP, "Contenido adicional", "¿Bloquear contenido adicional?")
elif QUE.startswith("adultos"):
    corto = QUE == "adultos-corto"
    foco = "OK" if corto else "5"        # el foco parte en el 5, como hoy
    acciones(Y3, ["Cancelar"], foco=-1)
    if corto:
        t(L, Y3 - STEP, "Escribe al menos 4 dígitos", 20, "Regular", AMBAR, 1)
    yl = Y3 - 2 * STEP
    d.rectangle([L, yl, L + 659, yl + 1], fill=WHITE + (70,))
    for k in range(2 if corto else 0):
        d.ellipse([L + k * 34, yl - 32, L + k * 34 + 14, yl - 18], fill=WHITE + (255,))
    y = parrafo(yl - 78, "Escribe tu clave. Los canales de adultos quedan visibles en esta tele hasta que los bloquees.", 660)
    cabeza(y - STEP, "Contenido adicional", "Desbloquear")
    for k, s in enumerate(["1", "2", "3", "4", "5", "6", "7", "8", "9", "Borrar", "0", "OK"]):
        on = s == foco
        z = 22 if len(s) > 1 else 34
        w = "SemiBold" if on else "Regular"
        cx, cy = 900 + (k % 3) * 124, Y3 - (3 - k // 3) * 84
        t(cx - wpx(s, z, w) / 2, cy, s, z, w, YEL if on else WHITE, 1 if on else .72)
elif QUE.startswith("actualizacion"):
    baja = QUE.endswith("bajando")
    acciones(Y3, ["Actualizar", "Más tarde"], apagadas=baja)
    if baja:
        yb = Y3 - STEP - 8
        d.rectangle([L, yb, L + 599, yb + 1], fill=WHITE + (46,))
        d.rectangle([L, yb, L + 600 * .42, yb + 1], fill=WHITE + (255,))
        t(L, yb - 28, "Descargando · 42 %", 22, "Regular", WHITE, .74)
        y = yb - 28
    else:
        y = parrafo(Y3 - STEP - 8, "Hay una versión nueva lista para instalar. La descarga pesa 2,9 MB y el canal sigue mientras tanto.")
    cabeza(y - STEP, "Actualización", "VibeM3U 0.7.08")

im.convert("RGB").save(OUT); print(OUT)
