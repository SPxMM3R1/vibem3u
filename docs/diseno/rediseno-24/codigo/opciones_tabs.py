"""Las otras 6 pestañas de Opciones en el lenguaje aprobado el 21 dic, con el ritmo de opciones_24.py.

Textos sacados de los layouts reales de vibem3u (res/layout/settings_page_*.xml, strings.xml y
SettingsActivity, main 21 dic). Los valores que la app llena en vivo (versión, estado del servicio,
datos del equipo, URLs) son de ejemplo. Interruptores dibujados como «Activado / Desactivado» con
el valor actual en cian, igual que los botones de Sistema. Foco: primer bloque (título amarillo).
Uso: python3 opciones_tabs.py   → 16-opciones-<pestaña>.png
"""
import re
from PIL import ImageDraw, ImageFont
from lib import background, veil, wpx, fpx, text, CYAN, WHITE

YEL = (0xFF, 0xD5, 0x4A)
ARROWS = "▲▼◀▶"
DEJAVU = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"
L = 64
RX = L + 860 + 54
GAP_BLOCK, T2D, D2V, V2S, LBL, DLH = 56, 30, 40, 24, 44, 26   # 21 dic: líneas de un bloque cada 30
TABS = ["En reproducción", "Video y audio", "Interfaz", "Recordatorios", "Canales", "Proveedores", "Sistema"]


def wrap(s, size, width):
    f = fpx(size)
    out, cur = [], ""
    for w in s.split():
        t = (cur + " " + w).strip()
        if f.getlength(t) > width and cur:
            out.append(cur); cur = w
        else:
            cur = t
    return out + [cur]


def page(tab_index, left, right, out):
    im = background("fondo-espn5.jpg")
    veil(im, [(0, .96), (.38, .94), (.56, .86), (.74, .64), (1, .22)],
         [(0, .94), (.12, .86), (.34, .72), (.60, .64), (1, .88)])
    d = ImageDraw.Draw(im, "RGBA")

    def T(x, y, s, size, weight="Regular", color=WHITE, alpha=1.0, ls=0.0):
        """Texto; las flechas ▲▼◀▶ (que Roboto no trae) salen de DejaVu Sans, como en Android."""
        if not any(c in ARROWS for c in s):
            return text(d, x, y, s, fpx(size, weight), color, alpha, ls)
        for part in re.split(f"([{ARROWS}])", s):
            if not part:
                continue
            f = ImageFont.truetype(DEJAVU, int(size * .85)) if part in ARROWS else fpx(size, weight)
            x = text(d, x, y, part, f, color, alpha, ls)
        return x

    x = L
    for i, tab in enumerate(TABS):
        on = i == tab_index
        T(x, 84, tab, 21, "SemiBold" if on else "Regular", YEL if on else WHITE, 1 if on else .50)
        x += wpx(tab, 21, "SemiBold" if on else "Regular") + 38

    def column(x0, items, width, focus_first):
        """Cada pieza suma su distancia fija desde la línea anterior; tras un rótulo, siempre LBL."""
        y, prev, first, after_label = 186, None, True, False
        for it in items:
            kind = it[0]
            if kind == "label":
                if prev is not None:
                    y += GAP_BLOCK + 16          # bloque → rótulo: 72
                hot = focus_first and first
                T(x0, y, it[1], 15, "SemiBold" if hot else "Medium", YEL if hot else WHITE, 1 if hot else .42, .2)
                first, after_label, prev = False, True, kind
                continue
            gap = {"block": GAP_BLOCK, "toggle": GAP_BLOCK, "choices": D2V, "value": T2D, "pairs": LBL, "assign": LBL,
                   "cells": LBL, "note": T2D}[kind]
            if prev is None:
                gap = 0
            elif after_label:
                gap = LBL
            y += gap
            after_label = False
            if kind == "block":
                _, title, detail, action = (it + (None,))[:4]
                T(x0, y, title, 26, "Regular", WHITE, .86)
                if action:
                    T(x0 + width - wpx(action, 22), y, action, 22, "Regular", WHITE, .62)
                if detail:
                    for k, line in enumerate(wrap(detail, 18, width - 40)):
                        y += T2D if k == 0 else DLH
                        T(x0, y, line, 18, "Regular", WHITE, .42)
            elif kind == "toggle":           # interruptor: estado a la derecha, en cian si está activado
                _, title, detail, on = it[:4]
                labels = it[4] if len(it) > 4 else ("Activado", "Desactivado")
                T(x0, y, title, 26, "Regular", WHITE, .86)
                st = labels[0] if on else labels[1]
                T(x0 + width - wpx(st, 22), y, st, 22, "Regular", CYAN if on else WHITE, 1 if on else .62)
                if detail:
                    y += T2D
                    T(x0, y, detail, 18, "Regular", WHITE, .42)
            elif kind == "note":             # línea de estado que la app agrega debajo
                for k, line in enumerate(wrap(it[1], 18, width - 40)):
                    y += 0 if k == 0 else DLH
                    T(x0, y, line, 18, "Regular", WHITE, .55)
            elif kind == "choices":
                x = x0
                for val, inuse in it[1]:
                    T(x, y, val, 24, "Regular", CYAN if inuse else WHITE, 1 if inuse else .62)
                    x += wpx(val, 24) + 30
            elif kind == "value":
                T(x0, y, it[1], 22, "Regular", WHITE, .86)
            elif kind == "cells":
                for i, (k, v) in enumerate(it[1]):
                    cx = x0 + (i % 2) * (width // 2)
                    ky = y + (i // 2) * (T2D + GAP_BLOCK)     # mismas distancias que los bloques
                    T(cx, ky, k, 15, "Regular", WHITE, .42)
                    T(cx, ky + T2D, v, 22, "Regular", WHITE, .86)
                y += ((len(it[1]) + 1) // 2 - 1) * (T2D + GAP_BLOCK) + T2D
            elif kind == "assign":
                # Acción a la izquierda, botón asignado a la derecha (se cambia con OK).
                for i, (act, key) in enumerate(it[1]):
                    y += 38 if i else 0
                    T(x0, y, act, 20, "Regular", WHITE, .86)
                    lab = key + "  ›"
                    T(x0 + width - wpx(lab, 20), y, lab, 20, "Regular", WHITE, .62)
            elif kind == "pairs":
                for i, (k, v) in enumerate(it[1]):
                    y += 44 if i else 0
                    T(x0, y, k, 24, "Regular", WHITE, .55)
                    T(x0 + 220, y, v, 24, "Regular", WHITE, .86)
            prev = kind
        return y

    column(L, left, 820, True)
    if right:
        column(RX, right, 760, False)
    im.save(out)
    print(out)


ON = lambda on: [("Activado", on), ("Desactivado", not on)]

# Contenido tal como lo muestra la app hoy (capturas main 5c78b89, capturas-main/*.png).
page(1, [
    ("toggle", "Nivelación de volumen", "Mantiene un volumen uniforme al cambiar de canal.", False),
    ("toggle", "Reconexión automática", "Restablece la señal si se interrumpe.", True),
    ("toggle", "Cambio automático de señal", "Si la señal falla, pasa sola al respaldo. Vale para todos los canales.", True),
], None, "16-opciones-video-audio.png")

page(2, [
    ("label", "BOTONES DE CANAL"),
    ("block", "Botones de canal", "Invertidos: ▲ avanza al canal siguiente y ▼ vuelve al anterior."),
    ("choices", [("Estándar", False), ("Invertidos", True)]),
    ("label", "ATAJOS DEL CONTROL REMOTO"),
    # Tabla de dos columnas: botón a la izquierda (mismo tamaño que la acción), acción a la derecha.
    ("pairs", [("OK", "Información del canal"), ("OK dos veces", "Detalle del programa"),
               ("Mantener OK", "Opciones"), ("◀", "Guía de programación"), ("▶", "Fuentes y calidades"),
               ("▲ ▼", "Cambiar de canal")]),
], None, "16-opciones-interfaz.png")

page(2, [
    ("label", "BOTONES DE CANAL"),
    ("block", "Botones de canal", "Invertidos: ▲ avanza al canal siguiente y ▼ vuelve al anterior."),
    ("choices", [("Estándar", False), ("Invertidos", True)]),
    ("label", "ATAJOS DEL CONTROL REMOTO"),
    ("note", "Control detectado: Hisense SmartRC. Elige un atajo y aprieta el botón que quieras."),
    ("assign", [('Información del canal', 'OK'), ('Detalle del programa', 'OK dos veces'), ('Opciones', 'Mantener OK'), ('Guía de programación', '◀'), ('Fuentes y calidades', 'Play/Pausa'), ('Cambiar de canal', 'CH + / CH −'), ('Volver a los botones de fábrica', 'Restablecer')]),
], None, "16-opciones-interfaz-hisense.png")

page(2, [
    ("label", "BOTONES DE CANAL"),
    ("block", "Botones de canal", "Invertidos: ▲ avanza al canal siguiente y ▼ vuelve al anterior."),
    ("choices", [("Estándar", False), ("Invertidos", True)]),
    ("label", "ATAJOS DEL CONTROL REMOTO"),
    ("note", "Control detectado: Hisense SmartRC. Elige un atajo y aprieta el botón que quieras."),
    ("assign", [('Información del canal', 'OK'), ('Detalle del programa', 'OK dos veces'), ('Opciones', 'Mantener OK'), ('Guía de programación', '◀'), ('Fuentes y calidades', '▶'), ('Cambiar de canal', '▲ ▼'), ('Volver a los atajos originales', 'Restablecer')]),
], None, "16-opciones-interfaz-configurable.png")

page(3, [
    ("label", "PROGRAMADOS"),
    ("block", "No tienes recordatorios.", "Para agregar uno, mantén OK sobre un programa en la Guía."),
    ("label", "AVISOS"),
    ("block", "Avisos sobre otras apps", "Permite que el recordatorio aparezca aunque estés usando otra app.", "Permitir ›"),
    ("block", "Enviar aviso de prueba", "Llega en 1 minuto", "Enviar ›"),
    ("note", "Mostrar sobre otras apps: permitido. Última prueba: llegó a las 04:15:54 y se mostró el aviso."),
], None, "16-opciones-recordatorios.png")

page(4, [
    ("label", "LISTAS DE CANALES"),
    ("toggle", "Lista principal", "Desde el 001", True, ("Encendida", "Apagada")),
    ("value", "https://raw.githubusercontent.com/SPxMM3R1/lista-m3u/main/m3u.m3u"),
    ("toggle", "Lista secundaria", "Sus canales no se cargan", False, ("Encendida", "Apagada")),
    ("value", "https://raw.githubusercontent.com/SPxMM3R1/lista-m3u/main/m3u-externa.m3u"),
    # Sin Guardar/Cancelar: cada lista se guarda sola al encenderla o apagarla (pedido 21 dic).
    # «Volver a la señal principal»: olvida la fuente fijada en todos los canales.
    ("label", "SEÑALES DE LOS CANALES"),
    ("block", "Volver a la señal principal",
     "Olvida la fuente fijada en cada canal y vuelve a su señal principal.", "Restablecer ›"),
    ("label", "CONTENIDO ADICIONAL"),
    ("block", "Contenido adicional", "Bloqueados · no aparecen en ninguna parte", "Desbloquear ›"),
    ("label", "OCULTOS EN ESTA TV"),
    ("block", "1 canal oculto", "Solo en esta TV. Puedes volver a mostrarlos.", "Ver ›"),
], None, "16-opciones-canales-senal-principal.jpg")

page(5, [
    ("label", "PROVEEDORES DE SEÑAL"),
    ("toggle", "TVN", "1 canal", True), ("toggle", "Meganoticias", "1 canal", True),
    ("toggle", "TvVoo", "5 canales", True), ("toggle", "Highfly", "5 canales", True),
    ("note", "Los canales de Highfly y TvVoo se eligen, ordenan y ocultan en el editor web."),
], [
    ("label", "HIGHFLY PREMIUM"),
    ("block", "Vincular cuenta Premium",
     "Escanea un QR con el teléfono y pega tu token. No hay que escribirlo en la TV.", "Vincular ›"),
    ("label", "AVANZADO"),
    ("block", "Catálogo de Highfly", None), ("value", "https://sports.highfly.to/2b4b3dc8-18d2-422f-a9f…"),
], "16-opciones-proveedores.png")

page(6, [
    ("label", "VINCULACIONES"),
    ("block", "Vincular GitHub", "Para enviar canales a la papelera de Lista M3U. Escanea un QR y escribe un código.", "Vincular ›"),
    ("block", "VibeM3U 0.7.08", "Busca versiones nuevas de VibeM3U. Tu configuración se conserva.", "Buscar actualizaciones ›"),
    ("label", "REPRODUCCIÓN"),
    ("block", "Audio MP2 por software", "Para equipos sin decodificador MP2 propio (ESPN, AMC y otros directos). "
     "Si lo desactivas en esos equipos, esos canales quedan sin sonido."), ("choices", ON(True)),
    ("note", "Este equipo no tiene decodificador MP2 propio: usa el de software para esos canales."),
    ("block", "Modo túnel de video", "El video va directo al procesador de imagen de la tele. En muchos equipos así "
     "se desentrelazan los canales 1080i (rayas en movimientos rápidos). Si el audio se desfasa o un canal no abre, "
     "desactívalo."), ("choices", ON(False)),
    ("note", "Este equipo no informa modo túnel para H.264: activarlo no cambiará nada."),
], [
    ("label", "ESTADO DEL SERVICIO"),
    ("cells", [("Catálogo de canales", "100 canales · hoy 17:12"), ("Guía de programación", "Actualizada · hoy 17:13"),
               ("Enlaces de Highfly", "Sin datos todavía"), ("Equipo", "Google sdk_google_atv64 · Android 16")]),
    ("note", "VibeM3U 0.7.08 (compilación 326)"),
], "16-opciones-sistema.png")
