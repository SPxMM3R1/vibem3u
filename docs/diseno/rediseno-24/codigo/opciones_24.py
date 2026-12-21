"""Opciones › En reproducción en el lenguaje aprobado el 21 dic (guía, selector y OSD).

Cambios sobre opciones.py (0.7.07): sin «OPCIONES» ni fecha/hora; pestaña actual en amarillo sin
subrayado; título del bloque con foco en amarillo; en uso = texto cian (sin «EN USO»); sin
«Tamaño del logo» (los logos usan el tamaño por defecto, sin ajustes a mano); audio AC-3 5.1.

Base:

Medidas, colores y velo del mockup que se aplicó a la app (app-actualizada/options.html + app.css,
15 dic), en px a 1080p (= dp x 2): encabezado de la Guía (pestañas 21 px), título 56 px, filas 26 px
con detalle 18 px, opciones 24 px con subvalor 14 px y «EN USO» cian, grilla de la señal a la derecha.
Uso: python3 opciones.py [salida.png]
"""
import sys
from PIL import ImageDraw
from lib import background, veil, tb, wpx, fpx, CYAN, WHITE

OUT = sys.argv[1] if len(sys.argv) > 1 else "15-opciones-24.png"
YEL = (0xFF, 0xD5, 0x4A)
im = background("fondo-espn5.jpg")
veil(im, [(0, .96), (.38, .94), (.56, .86), (.74, .64), (1, .22)],
     [(0, .94), (.12, .86), (.34, .72), (.60, .64), (1, .88)])
d = ImageDraw.Draw(im, "RGBA")
L, R = 64, 1920 - 72

# Pestañas, sin «OPCIONES» ni hora (como la guía aprobada): la actual en amarillo, sin subrayado.
x = L
for i, tab in enumerate(["En reproducción", "Video y audio", "Interfaz", "Recordatorios", "Canales",
                         "Proveedores", "Sistema"]):
    on = i == 0
    w = wpx(tab, 21, "SemiBold" if on else "Regular")
    tb(d, x, 50, 34, tab, 21, "SemiBold" if on else "Regular", YEL if on else WHITE, 1 if on else .50)
    x += w + 38

from lib import text

# Ritmo fijo por jerarquía (líneas base, px a 1080p; 24 dp = 48 px):
#   rótulo → primera línea 40 · título → detalle 30 · detalle → valores 40 · valor → subvalor 24
#   fin de un bloque → título del siguiente 56 (siempre igual).
def T(x, y, s, size, weight="Regular", color=WHITE, alpha=1.0, ls=0.0):
    return text(d, x, y, s, fpx(size, weight), color, alpha, ls)


T(L, 186, "TVN · 001 · EN REPRODUCCIÓN", 15, "Medium", WHITE, .62, .2)
T(L, 246, "24 Horas al Día", 56, "Bold", WHITE, 1, -.015)

GAP_BLOCK, T2D, D2V, V2S, LBL = 56, 30, 40, 24, 40


def row(y, items, gap):
    x = L
    for val, sub, state in items:
        bold, inuse = "focus" in state, "inuse" in state
        col = CYAN if inuse else WHITE
        w = max(wpx(val, 24, "Bold" if bold else "Regular"), wpx(sub or "", 14))
        T(x, y, val, 24, "Bold" if bold else "Regular", col, 1 if (bold or inuse) else .62)
        if sub:
            T(x, y + V2S, sub, 14, "Regular", col, .80 if inuse else .55 if bold else .34)
        x += w + gap
    return y + (V2S if any(i[1] for i in items) else 0)


def block(y, title, detail, action=None):
    T(L, y, title, 26, "Regular", WHITE, .86)
    if action:
        T(L + 820 - wpx(action, 22), y, action, 22, "Regular", WHITE, .62)
    T(L, y + T2D, detail, 18, "Regular", WHITE, .42)
    return y + T2D


y = 330                                   # rótulos de las dos columnas, misma línea base
T(L, y, "CALIDAD DE VIDEO · SE RECUERDA PARA ESTE CANAL", 15, "SemiBold", YEL, 1, .2)
y = row(y + LBL, [("Automático", "según la red", ""), ("480p", "1.2 Mbps", ""), ("720p", "2.9 Mbps", ""),
                  ("1080p", "5.1 Mbps", "focus inuse")], 38)
y = block(y + GAP_BLOCK, "Subtítulos", "No se han detectado subtítulos de texto en este stream.")
# «Audio» solo aparece si el canal trae más de una pista (en este canal, no).
y = block(y + GAP_BLOCK, "Sincronía del audio", "Se recuerda para este canal · se ajusta en vivo sobre el video.", "0 ms ›")
y = block(y + GAP_BLOCK, "Fuente de la señal", "Elige otra fuente para este canal.", "Elegir otra ›")
print("fin izquierda", y)

RX = L + 860 + 54
T(RX, 330, "INFORMACIÓN DE LA SEÑAL", 15, "Medium", WHITE, .42, .2)
cells = [("Resolución", "1920 × 1080"), ("Cuadros", "4.9 FPS"), ("Tasa de bits", "5.1 Mbps"),
         ("Video", "H.264"), ("Audio", "AAC"), ("Formato", "HLS"),
         ("Resolutor", "TVN"), ("Respaldo", "3 directos"),
         ("Decodificador de video", "Hardware · Emulador"), ("Decodificador de audio", "Software · Android")]
for i, (k, v) in enumerate(cells):
    cx = RX + (i % 2) * 380
    ky = 330 + LBL + (i // 2) * 80          # filas cada 40 dp
    T(cx, ky, k, 15, "Regular", WHITE, .42)
    T(cx, ky + 28, v, 24, "Regular", WHITE, .86)
    if i >= 8:
        T(cx, ky + 52, ["c2.goldfish.h264.decoder", "c2.android.aac.decoder"][i - 8], 15, "Regular", WHITE, .42)

im.save(OUT)
print(OUT)
