"""Opciones › Interfaz: atajos rotulados sobre el control, dibujado con las medidas reales.

Uso: python3 interfaz_control4.py <hisense|chromecast> <guia|ok|aprender|ciudad|ciudad-buscar> [salida]
Hisense: coordenadas medidas sobre la foto de Roberto del 21 dic (px de la foto recortada).
Chromecast: disposición y medidas (122 x 38 mm) de la ayuda oficial de Google
(answer/10116742 y answer/3046409); el tamaño de cada botón es aproximado, sin foto.
Los dos comparten ancho en pantalla y altura del aro, así los rótulos no saltan al cambiar.
"""
import sys, re
from PIL import Image, ImageDraw, ImageFont, ImageFilter
import lib
from lib import background, veil, wpx, fpx, text, CYAN, WHITE

lib.VEIL = (0, 0, 0)                     # negro puro desde #210

YEL = (0xFF, 0xD5, 0x4A)
ARROWS = "▲▼◀▶"
DEJAVU = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
CTRL = sys.argv[1] if len(sys.argv) > 1 else "hisense"
STATE = sys.argv[2] if len(sys.argv) > 2 else "guia"
OUT = sys.argv[3] if len(sys.argv) > 3 else f"20-interfaz-{CTRL}-{STATE}.png"
L = 64
TABS = ["En reproducción", "Video y audio", "Interfaz", "Recordatorios", "Canales", "Proveedores", "Sistema"]

im = background("fondo-espn5.jpg")
veil(im, [(0, .96), (.40, .94), (.58, .92), (.80, .90), (1, .86)],
     [(0, .94), (.12, .90), (.34, .88), (.60, .88), (1, .94)])
d = ImageDraw.Draw(im, "RGBA")


def T(x, y, s, size, weight="Regular", color=WHITE, alpha=1.0, ls=0.0):
    for part in re.split(f"([{ARROWS}])", s):
        if part:
            f = ImageFont.truetype(DEJAVU, int(size * .85)) if part in ARROWS else fpx(size, weight)
            x = text(d, x, y, part, f, color, alpha, ls)
    return x


def W(s, size, weight="Regular"):
    w = 0
    for part in re.split(f"([{ARROWS}])", s):
        if part:
            f = ImageFont.truetype(DEJAVU, int(size * .85)) if part in ARROWS else fpx(size, weight)
            w += f.getlength(part)
    return w


x = L
for i, tab in enumerate(TABS):
    on = i == 2
    T(x, 84, tab, 21, "SemiBold" if on else "Regular", YEL if on else WHITE, 1 if on else .50)
    x += wpx(tab, 21, "SemiBold" if on else "Regular") + 38

COLW = 600
y = 186
T(L, y, "BOTONES DE CANAL", 15, "Medium", WHITE, .42, .2)
y += 44
T(L, y, "Al apretar ▲", 24, "Regular", WHITE, .86)
y += 40
x2 = T(L, y, "Canal siguiente", 22, "Regular", CYAN, 1)
T(x2 + 40, y, "Canal anterior", 22, "Regular", WHITE, .55)
y += 84
T(L, y, "ATAJOS DEL CONTROL REMOTO", 15, "Medium", WHITE, .42, .2)
y += 40
T(L, y, "Elige un botón y aprieta OK", 18, "Regular", WHITE, .50)
T(L, y + 26, "para cambiar lo que hace.", 18, "Regular", WHITE, .50)
y += 26 + 84                            # ciudad del clima de la Guía (después de la 0.7.09)
T(L, y, "CLIMA DE LA GUÍA", 15, "Medium", WHITE, .42, .2)
T(L, y + 44, "Ciudad", 24, "Regular", WHITE, .86)
if STATE == "ciudad-buscar":            # tras «Listo» en el teclado: el foco baja al primer resultado
    T(L, y + 84, "Los Ángeles", 22, "Regular", WHITE, .86)
    T(L, y + 114, "Elige cuál es", 18, "Regular", WHITE, .50)
    for i, (nombre, zona) in enumerate([("Los Ángeles", "Biobío, Chile"), ("Los Ángeles", "California, Estados Unidos")]):
        x = T(L, y + 162 + i * 48, nombre, 22, "Regular" if i else "SemiBold", WHITE if i else YEL, .66 if i else 1)
        T(x + 16, y + 162 + i * 48, zona, 18, "Regular", WHITE, .50)
elif STATE == "ciudad":                 # elegida, con foco en el campo
    ciudad, zona = (sys.argv[4] if len(sys.argv) > 4 else "Temuco|Araucanía, Chile").split("|")
    T(L, y + 84, ciudad, 22, "Regular", YEL)
    T(L, y + 114, zona, 18, "Regular", WHITE, .50)
    T(L, y + 140, "Borra el nombre para usar tu conexión.", 18, "Regular", WHITE, .50)
else:                                   # automática, sin foco
    T(L, y + 84, "Santiago (automática)", 22, "Regular", CYAN)
    T(L, y + 114, "Aprieta OK para escribir otra ciudad.", 18, "Regular", WHITE, .50)
T(L, 1032, "Restablecer atajos originales", 20, "Regular", WHITE, .55)

# ---------------- control ----------------
S = 4                                   # se dibuja a 4x y se reduce
VW, RING_Y, CXc = 184, 400, 1390        # ancho común, altura común del aro, centro
HIS = CTRL == "hisense"
if HIS:                                 # unidades = px de la foto
    q = VW / 470; ox, oy = 277, 533
else:                                   # unidades = mm
    q = VW / 38; ox, oy = 19, 19.5
PW, PH = 260, 900                       # lienzo
PX, PY = CXc - PW // 2, RING_Y - 240


def P(x, y):
    """unidades del control → px del lienzo grande"""
    return ((x - ox) * q + PW / 2) * S, ((y - oy) * q + 240) * S


def scr(x, y):
    return CXc + (x - ox) * q, RING_Y + (y - oy) * q


base = Image.new("RGBA", (PW * S, PH * S), (0, 0, 0, 0))
lit = base.copy()
db, dg = ImageDraw.Draw(base), ImageDraw.Draw(lit)


def wh(al):
    return (255, 255, 255, int(255 * al))


CY, SOFT = CYAN + (255,), CYAN + (215,)
LW = round(1.5 * S)
ON, OFF = .72, .24                      # sirve para atajos / se lo guarda la tele


def circ(g, x, y, r, col, fill=None, w=LW):
    X, Y = P(x, y); R = r * q * S
    g.ellipse((X - R, Y - R, X + R, Y + R), outline=col, width=w, fill=fill)


def box(g, x0, y0, x1, y1, r, col, fill=None, w=LW):
    g.rounded_rectangle((*P(x0, y0), *P(x1, y1)), radius=r * q * S, outline=col, width=w, fill=fill)


def path(g, pts, col, w=1.4):
    g.line([P(*p) for p in pts], fill=col, width=round(w * S), joint="curve")


def word(x, y, t, px, al, weight="Medium"):
    db.text(P(x, y), t, font=fpx(px * S, weight), fill=wh(al), anchor="mm")


def icon(kind, x, y, k, al):
    """Iconos impresos en el control; k = media altura en unidades."""
    c = wh(al)
    def L_(*pts, w=1.4): path(db, [(x + a * k, y + b * k) for a, b in pts], c, w)
    def A_(r, a0, a1, cx=0, cy=0, w=1.4):
        X, Y = P(x + cx * k, y + cy * k); R = r * k * q * S
        db.arc((X - R, Y - R, X + R, Y + R), a0, a1, fill=c, width=round(w * S))
    def F_(*pts): db.polygon([P(x + a * k, y + b * k) for a, b in pts], fill=c)
    if kind == "power": A_(.9, -55, 235); L_((0, -1), (0, -.1))
    elif kind == "input":
        L_((-.5, -.45), (-.5, -.9), (.95, -.9), (.95, .9), (-.5, .9), (-.5, .45))
        L_((-1.05, 0), (.4, 0)); L_((0, -.4), (.4, 0), (0, .4))
    elif kind == "mic":
        X0, Y0 = P(x - .32 * k, y - 1 * k); X1, Y1 = P(x + .32 * k, y + .3 * k)
        db.rounded_rectangle((X0, Y0, X1, Y1), radius=.32 * k * q * S, fill=c)
        A_(.65, 0, 180, 0, -.05); L_((0, .6), (0, 1))
    elif kind == "user":
        X, Y = P(x, y - .45 * k); R = .45 * k * q * S
        db.ellipse((X - R, Y - R, X + R, Y + R), fill=c)
        X0, Y0 = P(x - .9 * k, y + .15 * k); X1, Y1 = P(x + .9 * k, y + .9 * k)
        db.rounded_rectangle((X0, Y0, X1, Y1), radius=.36 * k * q * S, fill=c)
    elif kind == "gear":
        import math
        A_(.62, 0, 360, w=2)
        for i in range(8):
            t = math.pi / 4 * i
            L_((.62 * math.cos(t), .62 * math.sin(t)), (1 * math.cos(t), 1 * math.sin(t)), w=1.8)
    elif kind == "back": L_((1, 0), (-.9, 0)); L_((-.15, -.75), (-.9, 0), (-.15, .75))
    elif kind == "tv": L_((-1, -.35), (1, -.35), (1, .85), (-1, .85), (-1, -.35)); L_((-.5, -.95), (0, -.4), (.5, -.95))
    elif kind == "home": F_((0, -1), (.95, -.1), (.95, .9), (.3, .9), (.3, .25), (-.3, .25), (-.3, .9), (-.95, .9), (-.95, -.1))
    elif kind == "mute":
        F_((-1.05, -.35), (-.6, -.35), (0, -.85), (0, .85), (-.6, .35), (-1.05, .35))
        L_((.35, -.35), (1.05, .35)); L_((1.05, -.35), (.35, .35))
    elif kind == "menu":
        for j in (-.7, 0, .7): L_((-1, j), (1, j))
    elif kind == "play": F_((-1.1, -.8), (.1, 0), (-1.1, .8)); L_((.45, -.8), (.45, .8)); L_((.95, -.8), (.95, .8))
    elif kind == "grid":
        for a_ in (-.8, 0, .8):
            for b_ in (-.8, 0, .8):
                X, Y = P(x + a_ * k, y + b_ * k); R = 1.1 * S
                db.ellipse((X - R, Y - R, X + R, Y + R), fill=c)
    elif kind == "folder": L_((-1.1, .8), (-1.1, -.8), (-.3, -.8), (-.05, -.5), (1.1, -.5), (1.1, .8), (-1.1, .8)); F_((-.25, -.2), (.4, .15), (-.25, .5))
    elif kind == "assistant":
        for a_, b_, r_ in ((-.35, -.2, .55), (.6, -.05, .3), (.45, .7, .36), (.95, -.55, .16)):
            X, Y = P(x + a_ * k, y + b_ * k); R = r_ * k * q * S
            db.ellipse((X - R, Y - R, X + R, Y + R), fill=c)
    elif kind == "up": L_((-1, .5), (0, -.5), (1, .5))
    elif kind == "down": L_((-1, -.5), (0, .5), (1, -.5))


def btn(kind, x, y, r, k, on=False):
    al = ON if on else OFF
    circ(db, x, y, r, wh(al), wh(.05 if on else .025)); icon(kind, x, y, k, al + .08)


FILL = wh(.045)
if HIS:
    # cuerpo: borde superior apenas curvo, costados que se abren hacia abajo, base redondeada
    pts = []
    def bez(p0, p1, p2, n=24):
        for i in range(n + 1):
            t = i / n
            pts.append(tuple((1-t)**2*p0[j] + 2*t*(1-t)*p1[j] + t*t*p2[j] for j in (0, 1)))
    bez((50, 95), (50, 54), (88, 48)); bez((88, 48), (277, 18), (466, 48)); bez((466, 48), (504, 54), (504, 95))
    bez((504, 95), (506, 1000), (512, 1750)); bez((512, 1750), (512, 1840), (510, 1870))
    bez((510, 1870), (277, 1962), (44, 1870)); bez((44, 1870), (42, 1840), (42, 1750)); bez((42, 1750), (48, 1000), (50, 95))
    db.polygon([P(*p) for p in pts], fill=FILL); path(db, pts, wh(.42), 1.5)
    lip = [(42 + 470 * i / 40, 1752 + 58 * (1 - (2 * i / 40 - 1) ** 2)) for i in range(41)]
    path(db, lip, wh(.30), 1.4)
    circ(db, 277, 99, 7, None, wh(.35))
    XL, XR = 144, 410
    btn("power", XL, 170, 45, 20); btn("input", XR, 170, 45, 20)
    btn("mic", 277, 237, 56, 26); btn("user", XL, 310, 45, 21); btn("gear", XR, 310, 45, 21)
    RR, RK, CH_ = 167, 77, 126
    BACK = (XL, 760, 45)
    btn("back", *BACK, 20, True); btn("tv", XR, 760, 45, 21); btn("home", 277, 831, 46, 20)
    for x0, x1, t, on in ((92, 188, "VOL", 0), (366, 462, "CH", 1)):
        al = ON if on else OFF; xm = (x0 + x1) / 2
        box(db, x0, 850, x1, 1115, 48, wh(al), wh(.05 if on else .025))
        word(xm, 982, t, 13, al + .08); icon("up", xm, 882, 14, al); icon("down", xm, 1084, 14, al)
    btn("mute", 277, 1020, 47, 21)
    PLAY = (222, 1119, 332, 1197)
    for b, k, on in (((86, 1119, 192, 1197), "menu", 0), (PLAY, "play", 1), ((362, 1119, 468, 1197), "123", 0)):
        al = ON if on else OFF
        box(db, *b, 14, wh(al), wh(.05 if on else .025))
        xm, ym = (b[0] + b[2]) / 2, (b[1] + b[3]) / 2
        word(xm, ym, "123", 11, al + .08) if k == "123" else icon(k, xm, ym, 18, al + .08)
    for i, (l_, r_) in enumerate((("NETFLIX", "prime video"), ("YouTube", "Disney+"), ("grid", "folder"))):
        y0 = 1218 + 99 * i
        for x0, x1, t in ((80, 263, l_), (291, 474, r_)):
            box(db, x0, y0, x1, y0 + 80, 20, wh(OFF), wh(.025))
            icon(t, (x0 + x1) / 2, y0 + 40, 20, OFF + .08) if t in ("grid", "folder") else word((x0 + x1) / 2, y0 + 40, t, 11, OFF + .10)
    word(277, 1672, "Hisense", 15, .45, "Bold")
    NAME, BOTTOM = "Hisense Smart Remote Control", 1920
else:
    # volumen: tecla larga en el costado derecho, cerca de arriba
    box(db, 36.5, 18, 39.3, 42, 1.4, wh(OFF), wh(.04))
    X0, Y0 = P(0, 0); X1, Y1 = P(38, 122)
    db.rounded_rectangle((X0, Y0, X1, Y1), radius=19 * q * S, fill=(3, 6, 10, 255))
    db.rounded_rectangle((X0, Y0, X1, Y1), radius=19 * q * S, fill=FILL, outline=wh(.42), width=LW)
    RR, RK, CH_ = 14.2, 6.3, 10.4
    XL, XR = 10.6, 27.4
    BACK = (XL, 45, 5.1)
    btn("back", *BACK, 2.1, True); btn("assistant", XR, 45, 5.1, 2.2)
    btn("home", XL, 58.5, 5.1, 2.1); btn("mute", XR, 58.5, 5.1, 2.2)
    for xm, t in ((XL, "YouTube"), (XR, "NETFLIX")):
        box(db, xm - 7, 67.6, xm + 7, 76.4, 4.4, wh(OFF), wh(.025)); word(xm, 72, t, 11, OFF + .10)
    btn("power", XL, 85, 3.3, 1.5); btn("input", XR, 85, 3.3, 1.4)
    NAME, BOTTOM = "Chromecast con Google TV", 122

# aro: claro como en el control real, OK oscuro al centro
circ(db, ox, oy, RR, wh(ON), wh(.10)); circ(db, ox, oy, RK, wh(ON), (6, 10, 15, 255))
if HIS:
    word(ox, oy, "OK", 15, .85)


def chev(g, dx, dy, col, w=1.6):
    k = RR * .075; cx, cy = ox + dx * CH_, oy + dy * CH_
    if dx: p = [(cx - dx * k, cy - 2 * k), (cx + dx * k, cy), (cx - dx * k, cy + 2 * k)]
    else: p = [(cx - 2 * k, cy - dy * k), (cx, cy + dy * k), (cx + 2 * k, cy - dy * k)]
    path(g, p, col, w)


for v in ((0, -1), (0, 1), (-1, 0), (1, 0)):
    chev(db, *v, wh(.8))

if STATE == "aprender":                 # Atrás no: cancela
    circ(dg, ox, oy, RR, SOFT, CYAN + (28,)); circ(dg, ox, oy, RK, SOFT, (6, 10, 15, 255))
    for v in ((0, -1), (0, 1), (-1, 0), (1, 0)):
        chev(dg, *v, SOFT)
    if HIS:
        dg.text(P(ox, oy), "OK", font=fpx(15 * S, "Medium"), fill=SOFT, anchor="mm")
        box(dg, 366, 850, 462, 1115, 48, SOFT, CYAN + (28,)); box(dg, *PLAY, 14, SOFT, CYAN + (28,))
elif STATE == "guia":                   # gajo izquierdo del aro
    X, Y = P(ox, oy); R = RR * q * S
    dg.pieslice((X - R, Y - R, X + R, Y + R), 135, 225, fill=CYAN + (110,))
    dg.arc((X - R, Y - R, X + R, Y + R), 135, 225, fill=CY, width=round(2.6 * S))
    r = RK * q * S + LW
    dg.ellipse((X - r, Y - r, X + r, Y + r), fill=(0, 0, 0, 0))
    chev(dg, -1, 0, wh(1), 2)
elif STATE == "ok":
    circ(dg, ox, oy, RK, CY, CYAN + (120,), round(2.4 * S))
    if HIS:
        dg.text(P(ox, oy), "OK", font=fpx(15 * S, "Medium"), fill=wh(1), anchor="mm")

lo = lit.resize((PW, PH), Image.LANCZOS)
glow = lo.filter(ImageFilter.GaussianBlur(9))
remote = Image.alpha_composite(Image.alpha_composite(base.resize((PW, PH), Image.LANCZOS), glow), lo)
im.paste(remote, (PX, PY), remote)
d = ImageDraw.Draw(im, "RGBA")
CX0 = CXc - VW // 2

# ---------------- rótulos ----------------
LINE = (255, 255, 255, 70)
GAP = 56


def callout(x, y, side, ly, title, subs=(), on=False, muted=False):
    """Punto en el borde del botón (unidades del control) → codo → rótulo; ly = línea base o None."""
    px, py = scr(x, y)
    ly = py + 8 if ly is None else ly
    ex = CX0 - GAP + 24 if side < 0 else CX0 + VW + GAP - 24
    lx = CX0 - GAP if side < 0 else CX0 + VW + GAP
    yy = ly - 8
    col = CYAN + (235,) if on else LINE
    d.line([(px, py), (ex, yy), (lx, yy)], fill=col, width=2, joint="curve")
    d.ellipse((px - 3, py - 3, px + 3, py + 3), fill=CYAN + (255,) if on else (170, 172, 175, 255))
    wgt = "Medium" if on else "Regular"
    tc, ta = (YEL, 1) if on else (WHITE, .45 if muted else .86)
    T(lx + 14 if side > 0 else lx - 14 - W(title, 24, wgt), ly, title, 24, wgt, tc, ta)
    for k, sub in enumerate(subs):
        sc_, sa = (YEL, .9) if (on and STATE == "aprender") else (WHITE, .45)
        T(lx + 14 if side > 0 else lx - 14 - W(sub, 18), ly + 30 + 26 * k, sub, 18, "Regular", sc_, sa)


callout(ox - RR * .5, oy - RR * .866, -1, RING_Y - 72, "▲ ▼  Cambiar de canal")
callout(ox - RR, oy, -1, None, "◀  Guía de programación", ("Aprieta un botón…",) if STATE == "aprender" else (), STATE in ("guia", "aprender"))
callout(BACK[0] - BACK[2], BACK[1], -1, None, "Atrás", ("Vuelve o cierra",), False, True)
callout(ox + RR, oy, 1, None, "▶  Fuentes y calidades")
callout(ox + RK * .707, oy + RK * .707, 1, RING_Y + 82, "OK  Información del canal",
        ("Dos veces: detalle del programa", "Mantener: Opciones"), STATE == "ok")
if HIS:
    callout(462, 982, 1, None, "CH + / CH −", ("Sin asignar",), False, True)
    callout(277, 1207, 1, None, "Play / Pausa", ("Sin asignar",), False, True)

learn = STATE == "aprender"
cap = "Atrás para cancelar" if learn else NAME
T(CXc - W(cap, 18) / 2, scr(0, BOTTOM)[1] + 44, cap, 18, "Regular", YEL if learn else WHITE, .9 if learn else .5)

im.convert("RGB").save(OUT)
print(OUT)
