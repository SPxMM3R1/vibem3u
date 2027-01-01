# ESTADO.md — VibeM3U hoy

Qué hay **ahora** y qué falta; al cambiar algo se reemplaza lo que dejó de ser cierto. Reglas: `REGLAS.md`.

## Versión publicada

- **0.7.24** (342): última publicada; incluye Labs, memoria, foco y publicación rápida. APK: 40.455.197 bytes, SHA-256 `7a0f6f2b1f17a74a455a50907c2a43e4b198dbc4f46df9e9a8884efe2e27245f`. Sigue en GitHub y no corresponde al código de `main`.
- **`main` (sin publicar)**: base limpia sin Labs de `backup/base-0.7.20-audio-fijo` (`ba56ca5`), versión 0.7.21 (339). Se le restauró el normalizador anterior a 0.7.20: AGC de −22 dB RMS ponderado con seguimiento continuo del nivel, sin adquisición rápida ni ganancia fija. No incluye voz/TinyASR ni imagen experimental, ni los cambios de 0.7.22–0.7.24 (memoria, foco, publicación); esos quedan en los tags y el historial. No hay APK nuevo de este árbol.

## Pendiente de verificar en la TV (Hisense)

- Entrelazados (Chromecast 4K: ~40 de 60) y desentrelazado B2.2.
- Informe de la TV (#217), Opciones sin cortes, título del OSD a 740 dp y Roboto 3 como en los mockups.
- Highfly (Sky/Tennis/Premier/TNT), código Highfly gratuito, logos por volumen y CHV, cortes y segmentos TS incompletos.
- Aviso de mejor calidad, informe de cierre/ANR, vuelta de otra app, catálogo ETag y lista vacía que deje la Lista 2 vieja.

## Ideas abiertas (no empezar sin que el usuario lo pida)

- En pausa por decisión del usuario: mascotas (Pixi y Ghosty) y animación de inicio.
- Seguir separando `MainSelector`, `MainPlayback` y `SettingsActivity` (#111).

## Entorno

- Windows; repos en `D:\Users\SP4MM3R\Documents\Proyectos IA\`; `gh` autenticado. Disco D con poco espacio: si un commit falla por espacio, avisar y no borrar nada del usuario.
- Emulador y SDK en `%LOCALAPPDATA%/Android/Sdk`; AVD VibeTV. APK release local: `assembleRelease` y firmar con `apksigner` y la clave de depuración (desinstalar antes la versión oficial). Tras el emulador usar siempre `-gpu host -feature -Vulkan`.
- Mockups vigentes en `design/` (solo en el PC, ignorados por git); nunca Segoe UI.
- Setup de ambos repos y glosario: `Lista M3U/docs/entorno.md` y `docs/glosario.md`.

## Automatización

- El código lo escribe el agente a cargo; OpenCode ya no se usa (decisión del usuario) y su workflow (`.github/workflows/opencode.yml`) queda sin uso.
