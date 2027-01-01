# ESTADO.md — VibeM3U hoy

Qué hay **ahora** y qué falta; al cambiar algo se reemplaza lo que dejó de ser cierto. Reglas: `REGLAS.md`.

## Versión publicada

- **0.7.23** (341): corrige Labs (foco y columnas, imagen solo en Labs, interruptores en cascada, FSR/Detalle independientes) y TTS con respaldo en línea si la TV no tiene voz española. APK: 40.438.825 bytes, SHA-256 `47078ca9450f3bb75b000a72c8616f3fd744f8adabf708ee589b5b8c4a0714f4`.
- **0.7.22** (340): Labs con voz local, imagen experimental en Labs, guía TVN3/RWND y categorías EPG.
- **0.7.21** (339): normalizador con ganancia fija por canal y modo experimental de imagen SDR.
- Anteriores: 0.7.20 (nivelación más rápida), 0.7.19 (logos por volumen, CHV en la Guía), 0.7.18 (Highfly, Meganoticias, OSD).

## Labs y guía (0.7.23)

- **Labs (interfaz)**: 8.ª pestaña en dos columnas, con VOZ e IMAGEN alineadas. El bloque de imagen vive solo en Labs y ya no en Video y audio. Sus controles están enlazados (antes el foco no pasaba a la columna derecha y los botones se superponían). Mockups: `design/labs-fix-20261231/`.
- **Lógica de interruptores**: maestro de voz apagado deshabilita «Responder en voz», «Probar búsqueda», «Tecla de activación» y «Funciones de voz»; maestro de imagen apagado deshabilita sus efectos. FSR y Detalle son independientes: FSR Apagado + Detalle Normal + Luz Suave + Deband Auto se aplica (emulador: «sin FSR (no amplía) · efectos=3»).
- **Voz/TTS**: `VoiceTts` usa voz española del sistema (offline preferida; también una de red). Si no hay motor o voz española, usa respaldo en línea de Google Translate TTS; al respaldo solo va el texto de la respuesta, nunca audio. Emulador: con Google TTS sonó la respuesta; con Google TTS deshabilitado Labs mostró «Voz TTS: Disponible (en línea)» y el respaldo reprodujo con MediaPlayer. El endpoint en línea no es oficial y puede fallar según red; si falla, la respuesta queda en pantalla.
- **Guía 0.7.22** (publicada): refresco de EPG al abrir y cada 5 min; RWND con temas reales + Live residual; categorías EPG; Golden Edge en Lista M3U con mi.tv (Dante's Peak 17:05–18:57; World War Z 18:57–20:58).
- **Base de rollback Labs**: rama `backup/base-0.7.20-audio-fijo` (`ba56ca5`).
- **Verificación**: suite debug completa en verde, CI del PR y de `main` en verde, release `v0.7.23` verificado. En emulador: release con R8 cargó `libtinyasr_jni` y el modelo, columnas y foco, cascada de maestros, FSR/Detalle y TTS del sistema y respaldo en línea. Falta la prueba física en la Hisense.

## Pendiente de verificar en la TV (Hisense)

- Labs/voz: que el maestro de voz funcione en la Hisense; hold Play/Pausa y botón de voz; TTS audible (sistema o en línea); micrófono del control; nombres de canales (TVN/ESPN).
- Entrelazados (Chromecast 4K: HBO 2 a ~40 de 60; rehecho en 0.7.16), desentrelazado B2.2 e imagen experimental; fluidez y nitidez de logos.
- Informe de la TV (#217), Opciones sin cortes, título del OSD a 740 dp, Roboto 3 como en los mockups.
- Highfly (Sky/Tennis/Premier/TNT), código gratuito, logos, cortes y segmentos TS incompletos; arranque/resolución lenta.
- Aviso de mejor calidad, informe de cierre/ANR, vuelta de otra app y catálogo ETag; lista vacía que deje la Lista 2 vieja.

## Ideas abiertas (no empezar sin que el usuario lo pida)

- En pausa por decisión del usuario: mascotas (Pixi y Ghosty) y animación de inicio.
- Seguir separando `MainSelector`, `MainPlayback` y `SettingsActivity` (#111).

## Entorno

- Windows; repos en `D:\Users\SP4MM3R\Documents\Proyectos IA\`; `gh` autenticado. Disco D con poco espacio: si un commit falla por espacio, avisar; no borrar nada del usuario.
- Emulador y SDK en `%LOCALAPPDATA%/Android/Sdk`; AVD VibeTV. APK release local: `assembleRelease` y firmar con `apksigner` y la clave de depuración (desinstalar antes la versión oficial).
- Mockups: Roboto del emulador; nunca Segoe UI. Labs y voz en `design/labs-20261231/`, `design/labs-fix-20261231/` y `design/voice-20261231/`.
- Setup de ambos repos y glosario: `Lista M3U/docs/entorno.md` y `docs/glosario.md`.

## Automatización

- El código lo escribe el agente a cargo; OpenCode ya no se usa (decisión del usuario) y su workflow (`.github/workflows/opencode.yml`) queda sin uso.
