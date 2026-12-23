"""Utilidades comunes para dibujar mockups de VibeM3U con código (PIL).

Pantalla 1920 x 1080, densidad 320 (xhdpi de TV): 1 dp = 1 sp = 2 px.
Las medidas se escriben en dp/sp como en la app y se pasan a px con dp().
"""
import os
from PIL import Image, ImageChops, ImageDraw, ImageFont, ImageFilter

W, H = 1920, 1080
D = 2.0  # px por dp
ASSETS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "assets")

CYAN = (0x00, 0xB8, 0xD9)
WHITE = (255, 255, 255)
PINK = (0xFF, 0x9A, 0x9A)


def dp(v):
    return v * D


def a(alpha):
    """Alfa 0..1 a 0..255."""
    return int(round(alpha * 255))


_fonts = {}


def font(size_sp, weight="Regular"):
    key = (size_sp, weight)
    if key not in _fonts:
        f = ImageFont.truetype(os.path.join(ASSETS, "roboto.ttf"), int(round(dp(size_sp))))
        f.set_variation_by_name(weight)
        _fonts[key] = f
    return _fonts[key]


def width(text, f, tracking=0.0):
    if not tracking:
        return f.getlength(text)
    return sum(f.getlength(c) for c in text) + tracking * f.size * max(0, len(text) - 1)


SHADOW = True  # la app pone sombra 0x73000000, radio 5 dp, dy 0,5 dp a todo el texto de la Guía


def _glyphs(im, x, baseline, s, f, color, alpha, anchor="ls"):
    """Pinta el texto con alfa real: máscara L multiplicada por alfa y pegada con paste."""
    l, t, r, b = f.getbbox(s, anchor=anchor)
    pad = 14
    w, h = int(r - l) + 2 * pad, int(b - t) + 2 * pad
    if r - l <= 0 or b - t <= 0:
        return
    mask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(mask).text((pad - l, pad - t), s, font=f, fill=255, anchor=anchor)
    pos = (int(round(x + l - pad)), int(round(baseline + t - pad)))
    if SHADOW:
        sh = mask.filter(ImageFilter.GaussianBlur(dp(5) / 2)).point(lambda v: int(v * 0x73 / 255 * alpha))
        im.paste((0, 0, 0), (pos[0], pos[1] + int(dp(0.5))), sh)
    if alpha < 1:
        mask = mask.point(lambda v: int(v * alpha))
    im.paste(color, pos, mask)


def text(draw, x, baseline, s, f, color, alpha=1.0, tracking=0.0, anchor="ls"):
    """Texto con su línea base en `baseline` (px), como canvas.drawText de Android."""
    im = draw._image
    if not tracking:
        _glyphs(im, x, baseline, s, f, color, alpha, anchor)
        return x + f.getlength(s)
    for c in s:
        if c != " ":
            _glyphs(im, x, baseline, c, f, color, alpha)
        x += f.getlength(c) + tracking * f.size
    return x - tracking * f.size


def ellipsize(s, f, max_w):
    if f.getlength(s) <= max_w:
        return s
    while s and f.getlength(s + "…") > max_w:
        s = s[:-1]
    return (s.rstrip() + "…") if s else ""


def wrap(s, f, max_w, max_lines):
    words, lines, cur = s.split(), [], ""
    for w in words:
        t = (cur + " " + w).strip()
        if f.getlength(t) <= max_w:
            cur = t
        else:
            lines.append(cur)
            cur = w
    if cur:
        lines.append(cur)
    if len(lines) > max_lines:
        lines = lines[:max_lines]
        lines[-1] = ellipsize(lines[-1] + " …", f, max_w)
    return lines


def background(name):
    im = Image.open(os.path.join(ASSETS, name)).convert("RGB")
    return im.resize((W, H), Image.LANCZOS)


def vertical_shade(im, stops, color=(0, 0, 0)):
    """stops: lista de (posición 0..1, alfa 0..1) de negro, interpolada en vertical."""
    col = Image.new("L", (1, H))
    px = col.load()
    for y in range(H):
        t = y / (H - 1)
        for (p0, a0), (p1, a1) in zip(stops, stops[1:]):
            if p0 <= t <= p1:
                k = 0 if p1 == p0 else (t - p0) / (p1 - p0)
                px[0, y] = a(a0 + (a1 - a0) * k)
                break
        else:
            px[0, y] = a(stops[-1][1])
    mask = col.resize((W, H))
    im.paste(Image.new("RGB", (W, H), color), (0, 0), mask)


def horizontal_shade(im, stops, color=(0, 0, 0)):
    row = Image.new("L", (W, 1))
    px = row.load()
    for x in range(W):
        t = x / (W - 1)
        for (p0, a0), (p1, a1) in zip(stops, stops[1:]):
            if p0 <= t <= p1:
                k = 0 if p1 == p0 else (t - p0) / (p1 - p0)
                px[x, 0] = a(a0 + (a1 - a0) * k)
                break
        else:
            px[x, 0] = a(stops[-1][1])
    mask = row.resize((W, H))
    im.paste(Image.new("RGB", (W, H), color), (0, 0), mask)


def logo(name, max_w, max_h):
    im = Image.open(os.path.join(ASSETS, "logos", name)).convert("RGBA")
    k = min(max_w / im.width, max_h / im.height)
    return im.resize((max(1, int(im.width * k)), max(1, int(im.height * k))), Image.LANCZOS)


def fade(img, alpha):
    r, g, b, al = img.split()
    al = al.point(lambda v: int(v * alpha))
    return Image.merge("RGBA", (r, g, b, al))


# --- Mockups HTML de app-actualizada (px a 1080p, = dp x 2 de la 0.7.07) ---
VEIL = (2, 5, 9)  # #020509: el negro azulado de los velos


def veil(im, horizontal, vertical):
    """Dos capas linear-gradient de CSS (90deg y 180deg) en #020509; stops (posición 0..1, alfa)."""
    horizontal_shade(im, horizontal, VEIL)
    vertical_shade(im, vertical, VEIL)


# Velo del OSD de la 0.7.11, reemplazado por osd_velo.py, negro puro: una franja pegada abajo, sin sombra a los
# lados. El detalle suma otra más alta solo detrás de la descripción (vertical x horizontal).
OSD_BANDA = [(0, 0), (.56, 0), (.66, .24), (.75, .60), (.84, .86), (.92, .94), (1, .97)]
DETALLE_Y = [(0, 0), (.44, 0), (.58, .36), (.72, .62), (.84, .50), (1, 0)]
DETALLE_X = [(0, 1), (.46, .92), (.74, 0), (1, 0)]


def _rampa(n, stops):
    out = []
    for i in range(n):
        t = i / (n - 1)
        for (p0, a0), (p1, a1) in zip(stops, stops[1:]):
            if p0 <= t <= p1:
                out.append(a0 + (a1 - a0) * (t - p0) / (p1 - p0))
                break
    return out


def velo_osd(im, detalle=False):
    vertical_shade(im, OSD_BANDA)
    if detalle:
        col, row = Image.new("L", (1, H)), Image.new("L", (W, 1))
        col.putdata([a(v) for v in _rampa(H, DETALLE_Y)])
        row.putdata([a(v) for v in _rampa(W, DETALLE_X)])
        mask = ImageChops.multiply(col.resize((W, H)), row.resize((W, H)))
        im.paste(Image.new("RGB", (W, H)), (0, 0), mask)


_pxfonts = {}


def fpx(size_px, weight="Regular"):
    key = (size_px, weight)
    if key not in _pxfonts:
        f = ImageFont.truetype(os.path.join(ASSETS, "roboto.ttf"), int(round(size_px)))
        f.set_variation_by_name(weight)
        _pxfonts[key] = f
    return _pxfonts[key]


def base(top, line_h, size_px):
    """Línea base de un texto CSS con line-height `line_h` cuya caja empieza en `top`."""
    return top + (line_h - size_px * 1.172) / 2 + size_px * 0.928


def tb(draw, x, top, line_h, s, size_px, weight="Regular", color=WHITE, alpha=1.0, ls=0.0):
    """Texto como un <span> CSS: caja desde `top`, tamaño en px, letter-spacing en em."""
    f = fpx(size_px, weight)
    return text(draw, x, base(top, line_h, size_px), s, f, color, alpha, ls)


def wpx(s, size_px, weight="Regular", ls=0.0):
    return width(s, fpx(size_px, weight), ls)
