"""Detalle del programa (OK dos veces) sobre el OSD aprobado (osd_24.py), 21 dic.

En la app de hoy el detalle es el mismo OSD con osd_description entre el título y el avance
(MainGuide.showOsdDescription): 450 dp, 11 sp, máximo 4 líneas, y se esconde «Después».
Roberto (21 dic): solo cambia lo visual, el comportamiento queda como hoy. Por eso: descripción de
450 dp y máximo 4 líneas con «…», título en una línea (si no cabe, se desliza), «Después» escondido
(el avance baja a la última línea) y cierre a los 12 s.
tnt y cnn: mismo contenido que las capturas de la app (capturas-main/d-detalle*.png, hora UTC del
emulador). espn5: guía publicada el 21 dic a las 17:20.
Uso: python3 detalle_24.py <espn5|tnt|cnn> [salida]
"""
import sys
from PIL import Image, ImageDraw
from lib import background, veil, wpx, fpx, text, logo, CYAN, WHITE

CANAL = sys.argv[1] if len(sys.argv) > 1 else "espn5"
OUT = sys.argv[2] if len(sys.argv) > 2 else f"21-detalle-{CANAL}.png"
DATA = {
    "espn5": dict(logo="espn-5.png", eye="027 · ESPN 5 · DEPORTES", ini=16 * 60, fin=18 * 60,
                  title="Serie A / Milan vs. Como, Fecha 16, San Siro/Giuseppe Meazza",
                  desc="Vive las emociones de los partidos de la 125 edición de la Serie A, la máxima competición "
                       "futbolística de Italia, la cual es organizada por la Lega Nazionale Professionisti.",
                  nxt="Road to Australia / Final femenina, Buenos Aires Lawn Tennis Club, Buenos Air..."),
    "tnt": dict(logo="tnt.png", eye="056 · TNT · CINE", ini=18 * 60 + 52, fin=20 * 60 + 39, now=20 * 60 + 22, left=16,
                tech="1920 × 1080 · 59.9 FPS · H.264 · 3.7 Mbps",
                title="Si yo tuviera 30",
                desc="Jenna Rink es una adolescente que sueña con ser parte del grupo de chicas populares del colegio. "
                     "Y en su cumpleaños de 13 años, ella termina despreciando a su mejor amigo, Matt, para impresionar "
                     "a las amigas¿ que acaban haciendo lo mismo con ella. Atormentada por los sinsabores de la "
                     "adolescencia, Jenna desea desde el fondo del corazón saltar de los 13 a los 30 años. Como por arte "
                     "de magia, ella aparece en un moderno apartamento en Manhattan. Jenna es ahora la poderosa editora de "
                     "una revista de moda y tiene todo lo que siempre soñó. Excepto amigos. Ahora deberá enfrentar "
                     "situaciones realmente divertidas, ya que su cabeza continúa siendo la de una joven de 13 años. Sólo "
                     "una persona podrá ayudarla a recuperar lo que dejó atrás: su viejo amigo Matt Mark Ruffalo.",
                nxt="Matilda"),
    "cnn": dict(logo="cnn-esp.png", eye="013 · CNN EN ESPAÑOL · NOTICIAS INTERNACIONALES", ini=20 * 60, fin=21 * 60,
                now=20 * 60 + 23, left=36, tech="1920 × 1080 · 30 FPS · H.264 · 4.0 Mbps · AAC",
                title="Redacción con Nacho Girón",
                desc="Las principales historias de Estados Unidos y el mundo.", nxt=""),
}[CANAL]
NOW = DATA.get("now", 17 * 60 + 20)
hm = lambda m: f"{m // 60:02d}:{m % 60:02d}"

im = background("fondo-cnn.jpg" if CANAL == "cnn" else "fondo-espn5.jpg")
if CANAL == "tnt":            # mismo video sin el logo de ESPN 5 quemado en la imagen
    im = im.crop((0, 200, 1560, 1078)).resize((1920, 1080), Image.LANCZOS)
# velo del OSD aprobado, abierto arriba para dejar ver el video como hoy
veil(im, [(0, .86), (.34, .62), (.62, .14), (1, 0)],
     [(0, .02), (.30, .06), (.52, .50), (.78, .92), (1, .98)])
d = ImageDraw.Draw(im, "RGBA")

STEP, L, R = 48, 64, 1920 - 72
Y3 = 1032; Y2 = Y3 - STEP
DW, LH = 900, 33                      # ancho del texto; interlínea de 11 sp × 1,3 (la de hoy)


def t(x, y, s, size, weight="Regular", color=WHITE, alpha=1.0, ls=0.0):
    return text(d, x, y, s, fpx(size, weight), color, alpha, ls)


def wrap(s, size, weight, width, ls=0.0):
    out, cur = [], ""
    for w in s.split():
        n = (cur + " " + w).strip()
        if wpx(n, size, weight, ls) > width and cur:
            out.append(cur); cur = w
        else:
            cur = n
    return out + [cur]


# Abajo: igual que en el OSD aprobado, no se mueve
YB = Y3                                 # sin «Después», el avance es la última línea
prog = (NOW - DATA["ini"]) / (DATA["fin"] - DATA["ini"])
by = YB - 7
d.rectangle([L, by, L + 300, by + 1], fill=WHITE + (int(255 * .18),))
d.rectangle([L, by, L + 300 * prog, by + 1], fill=CYAN + (255,))
x = t(L + 320, YB, f"QUEDAN {DATA.get('left', DATA['fin'] - NOW)} MIN", 15, "Medium", CYAN, 1, .14) + 14
t(x, YB, f"{hm(DATA['ini'])} – {hm(DATA['fin'])}", 20, "Regular", WHITE, .62)

# Sube desde ahí: descripción entera, título completo, rótulo y logo
lines = wrap(DATA["desc"], 22, "Regular", DW)
if len(lines) > 4:                      # maxLines=4, ellipsize=end
    last = " ".join(lines[3:])
    while wpx(last + "…", 22) > DW:
        last = last[:-1]
    lines = lines[:3] + [last.rstrip() + "…"]
y = YB - STEP - (len(lines) - 1) * LH
top = y
for k, s in enumerate(lines):
    t(L, y + k * LH, s, 22, "Regular", WHITE, .72)
y = top - STEP
TW = 1480                               # content_title: 740 dp, una línea; si no cabe, se desliza
if wpx(DATA["title"], 56, "Bold", -.015) > TW:
    base_im = im.copy()
    t(L, y, DATA["title"], 56, "Bold", WHITE, 1, -.015)
    m = Image.new("L", im.size, 255)     # borde derecho desvanecido, como el texto que se desliza
    md = ImageDraw.Draw(m)
    for q in range(60):
        md.line([(L + TW - 60 + q, y - 70), (L + TW - 60 + q, y + 24)], fill=int(255 * (1 - q / 60)))
    md.rectangle([L + TW, y - 70, 1920, y + 24], fill=0)
    im.paste(Image.composite(im, base_im, m))
    d = ImageDraw.Draw(im, "RGBA")
else:
    t(L, y, DATA["title"], 56, "Bold", WHITE, 1, -.015)
eye = y - 72
t(L, eye, DATA["eye"], 15, "Medium", WHITE, .62, .2)
# tamaño aprobado el 21 dic: hojas logos-osd (regla LogoFit sin ajustes a mano)
LW, LH_ = {"espn5": (223, 42), "cnn": (140, 65), "tnt": (88, 88)}[CANAL]
lg = logo(DATA["logo"], LW, LH_)
im.paste(lg, (L, eye - 34 - lg.height), lg)

# Derecha: reloj y línea técnica, igual que en el OSD
d = ImageDraw.Draw(im, "RGBA")
t(R - wpx(hm(NOW), 76, "Light", -.01), Y2 - STEP, hm(NOW), 76, "Light", WHITE, 1, -.01)
date = "LUNES 21 DE DICIEMBRE"
t(R - wpx(date, 15, "Medium", .2), Y2, date, 15, "Medium", WHITE, .62, .2)
tech = DATA.get("tech") or "1920 × 1080 · 60 FPS · H.264 · 4.1 Mbps · AC-3 5.1 · 384 kbps"
t(R - wpx(tech, 20), Y3, tech, 20, "Regular", WHITE, .62)
im.save(OUT); print(OUT, len(lines), "líneas")
