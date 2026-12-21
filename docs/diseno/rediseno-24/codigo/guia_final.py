"""Guía final aprobada (13) + aviso dentro de la guía + velo más oscuro sobre la primera fila.
Uso: python3 guia_final.py plana salida.png bm2 combo [nada|recordatorio|quitado|empezo|sin-programa]

Guía de la 0.7.07 (la descartada) redibujada con código, tal como la dibujaba la app.

Porta EpgGuideView.java del commit b7d86c3 (main antes de revertir en #156): mismas medidas en dp/sp,
mismos colores con su alfa, sombra suave del texto y el fondo de dos degradados que deja asomar el
video arriba a la derecha. Sin cajas, rieles ni puntos; foco = negrita blanca.
Variante «plana» (mockup del 14 dic): agrega el riel de duración bajo cada programa.
Uso: python3 guia.py [implicita|plana] [salida.png]
"""
import sys
from PIL import Image, ImageDraw
from lib import (W, H, dp, font, width, text, ellipsize, wrap, background, vertical_shade,
                 horizontal_shade, logo, fade, veil, VEIL, CYAN, WHITE)

MODE = sys.argv[1] if len(sys.argv) > 1 else "implicita"
# Idea para la parte de arriba (21 dic): nada | video | imagen | filtro | ahora | fijo
TOP = sys.argv[4] if len(sys.argv) > 4 else "nada"
# Cómo se marca lo que estás viendo (solo plana): barra | texto | relleno | ahora
MARCA = sys.argv[3] if len(sys.argv) > 3 else "bm2"   # elegida 21 dic: «QUEDAN 8 MIN»
OUT = sys.argv[2] if len(sys.argv) > 2 else f"guia-{MODE}.png"
P = dp
AVISO = sys.argv[5] if len(sys.argv) > 5 else "nada"
OSCURO = (sys.argv[6] if len(sys.argv) > 6 else "oscuro") == "oscuro"


def argb(v):
    """0xAARRGGBB de la app a (rgb, alfa 0..1)."""
    return ((v >> 16) & 255, (v >> 8) & 255, v & 255), ((v >> 24) & 255) / 255


TEXT_ON_AIR, TEXT_FUTURE, TEXT_PAST = 0xDBFFFFFF, 0x8CFFFFFF, 0x66FFFFFF
TIME_FOCUSED, TIME_OTHER, TIME_PAST = 0xC7FFFFFF, 0x57FFFFFF, 0x52FFFFFF
LABEL, EYEBROW, TAB = 0x6BFFFFFF, 0x9EFFFFFF, 0x80FFFFFF
DESCRIPTION, META, NEXT_LABEL, NEXT_TITLE = 0xB8FFFFFF, 0x9EFFFFFF, 0x73FFFFFF, 0xD9FFFFFF
TRACK = 0x2EFFFFFF

LEFT, RIGHT = 32, 960 - 36
# Propuesta 21 dic: 7 filas completas y la última termina a 24 dp del borde inferior (sin fila
# asomada); el eje sube junto con las filas.
ROW_H, ROW_PITCH, GRID_LEFT = 30, 34, 150
VISIBLE = 8 if TOP in ("fijo", "combo") else 7
ROWS_TOP = 540 - 24 - ROW_H - (VISIBLE - 1) * ROW_PITCH      # 282
AXIS_BASE = ROWS_TOP - 16
GRID_W = RIGHT - GRID_LEFT
WIN_START, WIN_END, NOW = 18 * 60 + 30, 21 * 60, 18 * 60 + 52


def m(hhmm):
    h, mi = hhmm.split(":")
    return int(h) * 60 + int(mi)


def x_for(minute):
    return P(GRID_LEFT + (min(max(minute, WIN_START), WIN_END) - WIN_START) / (WIN_END - WIN_START) * GRID_W)


def hm(minute):
    return f"{minute // 60 % 24:02d}:{minute % 60:02d}"


def t(d, x, y, s, f, v, tracking=0.0):
    color, al = argb(v)
    return text(d, x, y, s, f, color, al, tracking)


ROWS = [
    ("024", "espn-4.png", None, [("18:30", "18:45", "Previa LaLiga"),
                                ("18:45", "19:45", "LaLiga · Elche vs. Sevilla, Fecha 16"),
                                ("19:45", "20:15", "PGA Tour Highlights"),
                                ("20:15", "21:00", "ESPN Compact · Premier Padel")]),
    ("025", "espn-5.png", None, [("17:30", "19:00", "ATP 250 de Belgrado · Final"),
                                ("19:00", "20:00", "ATP Masters 1000 · Semifinal"),
                                ("20:00", "20:30", "SportsCenter"),
                                ("20:30", "21:00", "ATP Uncovered")]),
    ("026", "espn-6.png", None, [("18:00", "19:15", "UEFA Champions League Weekly"),
                                ("19:15", "20:00", "Liga Profesional · Resumen"),
                                ("20:00", "20:45", "ESPN Knockout"),
                                ("20:45", "21:00", "Boxeo")]),
    ("027", "espn-7.png", None, [("17:00", "19:00", "Liga Profesional 2026 / Vélez Sarsfield vs. Independiente, Cuartos de final"),
                                ("19:00", "20:30", "Liga Profesional 2026 / Boca Jrs. vs. Ind. Rivadavia, Octavos de final"),
                                ("20:30", "21:00", "SportsCenter")]),
    ("028", "espn-8.png", "espn-8-abajo.png", [("18:30", "19:00", "World Sign Spinning Championship"),
                                              ("19:00", "19:30", "Electronic Sports"),
                                              ("19:30", "20:15", "Slippery Stairs", True),
                                              ("20:15", "21:00", "Cherry Pit Spitting Championship")]),
    ("029", "espn-premium.png", "espn-premium-abajo.png", [("17:30", "18:45", "PGA Tour Highlights"),
                                                          ("18:45", "20:00", "ESPN Premium Chile"),
                                                          ("20:00", "21:00", "Fútbol total")]),
    ("030", "espn-premium.png", "espn-premium-abajo.png", [("17:30", "19:15", "Liga Profesional 2026 / Rosario Central vs. Boca Jrs., Semifinal"),
                                                          ("19:15", "20:15", "Copa Argentina · Resumen"),
                                                          ("20:15", "21:00", "ESPN Premium Argentina")]),
    ("031", "tnt-sports-premium.png", None, [("18:00", "19:30", "Copa UC Sub 17 · Fase de grupos"),
                                            ("19:30", "20:15", "Uruguay vs. Universidad Católica"),
                                            ("20:15", "21:00", "Perú vs. Spartak de Moscú")]),
]
FOCUS_ROW = PLAYING_ROW = 1

# Fondo: una sola capa de #020509 (negro azulado) que deja asomar el video arriba a la derecha
# y deja la grilla sobre fondo pleno (veil-guide del mockup; la app usaba la misma forma en negro).
im = background("fondo-espn5.jpg")
veil(im, [(0, .90), (.26, .76), (.52, .38), (.74, .04), (1, 0)],
     # Velo 21 dic: más oscuro desde el eje para que la primera fila (024) no quede sobre el video.
     [(0, .94), (.11, .88), (.24, .76), (.37, .66), (.43, .84), (.47, .93), (.54, .96), (.64, 1), (1, 1)]
     if OSCURO else
     [(0, .94), (.11, .88), (.24, .76), (.37, .66), (.46, .76), (.54, .93), (.64, 1), (1, 1)])
d = ImageDraw.Draw(im, "RGBA")

f_lab = font(7.5, "Medium")
f_tab, f_tab_b, f_tab_m = font(10.5), font(10.5, "Bold"), font(10.5, "Medium")

# Encabezado (drawHeader).
HB = 36
# Sin franja superior (pedido 21 dic): ni «GUÍA» ni fecha/hora.
# Sin pestañas de categorías (pedido 21 dic): arriba solo «GUÍA» y la hora.

# Detalle (drawHero).
hero_w = min(P(500), P(RIGHT - LEFT) * 0.56)
EB = {"fijo": 41, "combo": 72}.get(TOP, 89)
t(d, P(LEFT), P(EB), "ESPN 5 · 025 · DEPORTES", f_lab, EYEBROW, .2)
TB = EB + 32
text(d, P(LEFT), P(TB), "ATP 250 de Belgrado · Final", font(30, "Bold"), WHITE, 1, -0.015)
f_desc = font(11)
desc = ("Taylor Fritz y Thiago Tirante definen el título en una final que ya entregó un primer set "
        "ajustado y promete definirse en el tercero.")
y = TB + 10
line_h = 11 * 1.17 * 1.35
for i, line in enumerate(wrap(desc, f_desc, hero_w * 0.9, 2)):
    t(d, P(LEFT), P(y + 11 * 0.93 + i * line_h), line, f_desc, DESCRIPTION)
y += 2 * line_h
lc = y + 13
frac = (NOW - m("17:30")) / (m("19:00") - m("17:30"))
c, al = argb(TRACK)
d.rectangle([P(LEFT), P(lc - .5), P(LEFT + 150), P(lc + .5)], fill=c + (int(255 * al),))
d.rectangle([P(LEFT), P(lc - .5), P(LEFT + 150 * frac), P(lc + .5)], fill=CYAN + (255,))
f9 = font(9)
lb = lc + 3.2
t(d, P(LEFT + 160), P(lb), "17:30 – 19:00 · quedan 8 min", f9, META)
nb = lb + 21
x = t(d, P(LEFT), P(nb), "DESPUÉS · 19:00", f_lab, NEXT_LABEL, .2)
t(d, x + P(7), P(nb), "ATP Masters 1000 París · Semifinal", f9, NEXT_TITLE)

# Eje (drawAxis) y línea de «ahora».
f_axis = font(7.5)
for k in range(5):
    tm = WIN_START + 30 * k
    t(d, x_for(tm), P(AXIS_BASE), hm(tm), f_axis, LABEL, .06)
now_x = x_for(NOW)
fnow = font(7.5, "Medium")
nw = width(hm(NOW), fnow, .06)
text(d, now_x - nw / 2, P(AXIS_BASE - 13), hm(NOW), fnow, CYAN, 1, .06)
top_l, bot_l = P(AXIS_BASE + 3), P(ROWS_TOP - 1)
for yy in range(int(top_l), int(bot_l) + 1):
    k = (yy - top_l) / max(1, bot_l - top_l)
    d.line([(now_x - 1, yy), (now_x, yy)], fill=CYAN + (int(255 - k * (255 - 0x59)),))


def paste_logo(name_a, name_b, row_top, alpha):
    max_w, max_h = P(60 * 1.3), P(22 * 1.3)
    area = P(44 * 1.3) * P(15 * 1.3)
    src = Image.open(f"assets/logos/{name_a}")
    ratio = src.width / src.height
    w = min(max_w, (area * ratio) ** 0.5, max_h * ratio)
    h = w / ratio
    a_img = logo(name_a, w, h)
    cy = P(row_top + ROW_H / 2)
    x0 = int(P(LEFT + 33))
    if name_b:
        b_img = logo(name_b, w * 0.6, h * 0.5)
        total = a_img.height + 2 + b_img.height
        y0 = int(cy - total / 2)
        im.paste(fade(a_img, alpha), (x0, y0), fade(a_img, alpha))
        xb = x0 + (a_img.width - b_img.width) // 2
        im.paste(fade(b_img, alpha), (xb, y0 + a_img.height + 2), fade(b_img, alpha))
    else:
        im.paste(fade(a_img, alpha), (x0, int(cy - a_img.height / 2)), fade(a_img, alpha))


# Filas (drawRow / drawProgram).
visible = VISIBLE
for r, (num, la, lb_, progs) in enumerate(ROWS[:visible]):
    top = ROWS_TOP + r * ROW_PITCH
    peek = r >= visible
    alpha = 89 / 255 if peek else 1.0
    focused_row = r == FOCUS_ROW
    ns = 10 if focused_row else 9
    fn = font(ns)
    col, a0 = argb(0xFFFFFFFF if (focused_row or r == PLAYING_ROW) else LABEL)
    text(d, P(LEFT), P(top + ROW_H / 2 + ns * 0.36), num, fn, col, a0 * alpha, .04)
    paste_logo(la, lb_, top, alpha)
    d = ImageDraw.Draw(im, "RGBA")
    for p in progs:
        s, e, title = m(p[0]), m(p[1]), p[2]
        reminded = len(p) > 3 and p[3]
        bl, br = max(P(GRID_LEFT), x_for(s)), min(P(RIGHT), x_for(e))
        if br - bl < P(6):
            continue
        past, on_air = e <= NOW, s <= NOW < e
        focused = focused_row and on_air
        tile_l, tile_r = bl + P(1), br - P(1)
        # Solo el programa que estás viendo lleva barra (pedido 21 dic); los demás, sin línea.
        watching = on_air and r == PLAYING_ROW
        left_min = e - NOW
        if MODE == "plana" and watching and MARCA in ("c1", "c2", "c3"):
            # Variantes planas de C (21 dic): relleno sin bordes de lo transcurrido.
            fx = min(max(now_x, tile_l), tile_r)
            if MARCA == "c1":     # blanco muy tenue, del alto del texto
                d.rectangle([tile_l, P(top), fx, P(top + ROW_H)], fill=WHITE + (int(255 * .07),))
            elif MARCA == "c2":   # cian muy tenue, del alto del texto
                d.rectangle([tile_l, P(top), fx, P(top + ROW_H)], fill=CYAN + (int(255 * .10),))
            else:                 # c3: cian tenue que llena la fila entera, pegado al borde de la grilla
                d.rectangle([P(GRID_LEFT), P(top - 2), fx, P(top + ROW_PITCH - 2)], fill=CYAN + (int(255 * .08),))
        if MODE == "plana" and watching and MARCA == "relleno":
            # Lo transcurrido del programa se tiñe de cian muy suave detrás del texto.
            d.rectangle([tile_l, P(top), min(max(now_x, tile_l), tile_r), P(top + ROW_H)],
                        fill=CYAN + (int(255 * .16),))
        if MODE == "plana" and watching and MARCA == "ahora":
            # La línea de «ahora» del eje baja solo por la fila que estás viendo.
            d.rectangle([now_x - 1, P(top), now_x, P(top + ROW_H)], fill=CYAN + (255,))
        if MODE == "plana" and watching and MARCA == "barra":
            rl, rr = bl + P(1), br - P(1)
            thick = 1 if (on_air or focused) else 0.5
            ry = P(top + 28)
            if on_air:
                sp_x = min(max(now_x, rl), rr)
                # Cian solo para el programa que estás viendo; en los demás canales el avance va
                # en blanco (pedido 21 dic).
                done_c, done_a = (CYAN, 1) if r == PLAYING_ROW else (WHITE, .62)
                d.rectangle([rl, ry, sp_x, ry + P(thick) - 1], fill=done_c + (int(255 * done_a * alpha),))
                rest = 255 if focused else int(255 * .34)
                d.rectangle([sp_x, ry, rr, ry + P(thick) - 1], fill=WHITE + (int(rest * alpha),))
            else:
                ra = .13 if past else .24
                d.rectangle([rl, ry, rr, ry + P(thick) - 1], fill=WHITE + (int(255 * ra * alpha),))
        tx = tile_l + P(1)
        tw = tile_r - tx - P(11)
        if tw < P(34):
            continue
        ft = font(10, "Bold") if focused else font(10)
        room = tw - P(10) if reminded else tw
        v = 0xFFFFFFFF if focused else TEXT_ON_AIR if on_air else TEXT_PAST if past else TEXT_FUTURE
        col, a1 = argb(v)
        shown = ellipsize(title, ft, room)
        end = text(d, tx, P(top + 11.5), shown, ft, col, a1 * alpha)
        if reminded and room > P(14):
            # Recordatorio = reloj (pedido 21 dic): esfera de 3,6 dp con agujas a las 3 y a las 12,
            # del mismo color que el título.
            cx, cy, rr_ = end + P(7.5), P(top + 11.5 - 3.6), P(3.6)
            ink = col + (int(255 * a1 * alpha),)
            wl = max(2, int(P(.8)))
            d.ellipse([cx - rr_, cy - rr_, cx + rr_, cy + rr_], outline=ink, width=wl)
            d.line([(cx, cy), (cx, cy - rr_ * .62)], fill=ink, width=wl)
            d.line([(cx, cy), (cx + rr_ * .5, cy)], fill=ink, width=wl)
        tv = None if on_air else TIME_FOCUSED if focused else TIME_PAST if past else TIME_OTHER
        fs = font(7)
        rng = ellipsize(f"{p[0]} – {p[1]}", fs, tw)
        if MODE == "plana" and watching and MARCA in ("c1", "c2", "c3"):
            # Solo cuánto falta; sin repetir el horario (ya está en el detalle de arriba).
            text(d, tx, P(top + 25), f"quedan {left_min} min", fs,
                 WHITE if MARCA == "c1" else CYAN, (.70 if MARCA == "c1" else 1) * alpha)
        elif MODE == "plana" and watching and MARCA in ("bm", "bm2"):
            # B en mayúsculas, con el espaciado de los rótulos de la app (tracking .14).
            x2 = text(d, tx, P(top + 25), f"QUEDAN {left_min} MIN", font(7, "Medium"), CYAN, alpha, .14)
            if MARCA == "bm":
                text(d, x2 + P(4), P(top + 25), f"· {p[0]} – {p[1]}", fs, WHITE, .55 * alpha)
        elif MODE == "plana" and watching and MARCA != "barra":
            # Cuánto falta, en cian, en lugar del horario.
            x2 = text(d, tx, P(top + 25), f"quedan {left_min} min", font(7, "Medium"), CYAN, alpha)
            text(d, x2 + P(4), P(top + 25), f"· {p[0]} – {p[1]}", fs, WHITE, .55 * alpha)
        elif on_air and MODE == "plana":  # mockup plano: el cian lo lleva el riel, el horario va en blanco
            col, a2 = argb(TIME_FOCUSED if focused else 0x8CFFFFFF)
            text(d, tx, P(top + 25), rng, fs, col, a2 * alpha)
        elif on_air and r == PLAYING_ROW:   # implícita: horario cian solo en lo que estás viendo
            text(d, tx, P(top + 25), rng, fs, CYAN, alpha)
        elif on_air:
            text(d, tx, P(top + 25), rng, fs, WHITE, .62 * alpha)
        else:
            col, a2 = argb(tv)
            text(d, tx, P(top + 25), rng, fs, col, a2 * alpha)


# Ideas para la parte de arriba.
from PIL import Image as _I
from lib import fade as _fade
YEL = (0xFF, 0xD5, 0x4A)
if TOP == "video":
    # Mini TV con el canal con foco (como Sky Q / TiviMate), arriba a la derecha.
    bw, bh = int(P(256)), int(P(144))
    bx, by = int(P(RIGHT) - bw), int(P(28))
    src = _I.open("assets/fondo-cnn.jpg").convert("RGB").resize((bw, bh))
    im.paste(src, (bx, by))
    d = ImageDraw.Draw(im, "RGBA")
    lb_ = f_lab
    x = text(d, bx, by + bh + P(14), "VISTA PREVIA", lb_, WHITE, .62, .2)
    text(d, x + P(7), by + bh + P(14), "027 · ESPN 7 · Liga Profesional 2026", font(9), WHITE, .85)
elif TOP == "imagen":
    # Imagen del programa con foco, a la derecha del detalle, fundida con el velo.
    bw, bh = int(P(300)), int(P(169))
    bx, by = int(P(RIGHT) - bw), int(P(40))
    src = _I.open("assets/fondo-espn5.jpg").convert("RGB")
    sw, sh = src.size
    crop = src.crop((int(sw * .40), int(sh * .22), int(sw * .40) + int(sh * .5 * 16 / 9), int(sh * .72))).resize((bw, bh))
    import numpy as _np
    gx = _np.clip(_np.minimum(_np.arange(bw) / (bw * .45), (bw - 1 - _np.arange(bw)) / (bw * .08)), 0, 1)
    gy = _np.clip(_np.minimum(_np.arange(bh) / (bh * .15), (bh - 1 - _np.arange(bh)) / (bh * .35)), 0, 1)
    mask = _I.fromarray((_np.outer(gy, gx) * 235).astype("uint8"), "L")
    im.paste(crop, (bx, by), mask)
    d = ImageDraw.Draw(im, "RGBA")
elif TOP in ("filtro", "combo"):
    # Un solo control en vez de pestañas: la categoría actual en amarillo con flecha.
    f_ = font(10.5, "SemiBold")
    x = text(d, P(LEFT), P(HB), "Todos", f_, YEL, 1)
    cx, cy = x + P(9), P(HB - 4)
    d.line([(cx - P(3), cy - P(1.5)), (cx, cy + P(1.5)), (cx + P(3), cy - P(1.5))], fill=YEL + (255,), width=3)
    text(d, cx + P(12), P(HB), "Arriba para cambiar de categoría", font(9), WHITE, .45)
elif TOP == "ahora":
    # Aparece solo cuando avanzaste en el tiempo: vuelve de un salto a la hora actual.
    f_ = font(10.5, "SemiBold")
    w_ = width("Volver a ahora · 18:52", f_)
    text(d, P(RIGHT) - w_, P(HB), "Volver a ahora · 18:52", f_, CYAN, 1)
    w2 = width("Atrás", font(9))
    text(d, P(RIGHT) - w_ - P(10) - w2, P(HB), "Atrás", font(9), WHITE, .45)

# Aviso dentro de la guía (21 dic): misma línea que el filtro, alineado a la derecha (36 dp del
# borde). Hoy sube al hueco entre el detalle y la grilla, que en la guía aprobada ya no existe.
# Textos, colores y duración (2,6 s) como hoy (MainOverlays.showNotice); solo cambia el lugar.
AVISOS = {"recordatorio": ("reloj", "RECORDATORIO", "Slippery Stairs · Lun 21 · 19:30"),
          "quitado": ("reloj", "RECORDATORIO", "Eliminado"),
          "empezo": ((0xFF, 0xC2, 0x66), "GUÍA", "Ese programa ya empezó"),
          "sin-programa": ((0xFF, 0xC2, 0x66), "GUÍA", "No hay programa en ese horario")}
if AVISO in AVISOS:
    mark, kick, msg = AVISOS[AVISO]
    fk, fm = font(7.5, "Medium"), font(11)
    wk, wm = width(kick, fk, .2), width(msg, fm)
    x0 = P(RIGHT) - (P(13) + wk + P(9) + wm)
    # Sombra suave detrás (como notice_shade de hoy), para que el logo del canal no se cruce.
    from PIL import ImageFilter
    sm = Image.new("L", (480, 270), 0)
    cxs, cys, rx, ry = (x0 + P(RIGHT)) / 2, P(HB - 4), (P(RIGHT) - x0) / 2 + P(60), P(48)
    ImageDraw.Draw(sm).ellipse([(cxs - rx) / 4, (cys - ry) / 4, (cxs + rx) / 4, (cys + ry) / 4], fill=235)
    sm = sm.filter(ImageFilter.GaussianBlur(ry / 4 * .45)).resize(im.size, Image.BICUBIC)
    im.paste((2, 5, 9), (0, 0), sm)
    d = ImageDraw.Draw(im, "RGBA")
    cy = P(HB - 3.9)
    if mark == "reloj":
        rr_ = P(4.5)
        cx = x0 + rr_
        ink = WHITE + (235,)
        d.ellipse([cx - rr_, cy - rr_, cx + rr_, cy + rr_], outline=ink, width=2)
        d.line([(cx, cy - rr_ * .55), (cx, cy), (cx + rr_ * .45, cy + rr_ * .15)], fill=ink, width=2)
    else:
        rr_ = P(2.5)
        cx = x0 + P(4.5)
        d.ellipse([cx - rr_, cy - rr_, cx + rr_, cy + rr_], fill=mark + (255,))
    x = text(d, x0 + P(13), P(HB), kick, fk, WHITE, .55, .2)
    text(d, x + P(9), P(HB), msg, fm, WHITE, .92)

# Pie: la última fila se funde (footerShade, 24 dp).
vertical_shade(im, [(0, 0), (1 - 48 / H, 0), (1 - 48 * .38 / H, .94), (1, 1)], VEIL)
im.save(OUT)
print(OUT)
