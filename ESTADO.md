# ESTADO.md — VibeM3U hoy

Qué hay **ahora** y qué falta; al cambiar algo se reemplaza lo que dejó de ser cierto. Reglas: `REGLAS.md`.

## Versión publicada

- **0.7.22** (340): Labs con voz local (TinyASR, activación y funciones apagables), imagen experimental SDR en Labs (Escalado Apagado|FSR), guía TVN3/RWND con refresco de EPG y temas reales, categorías EPG. Base: 0.7.21. APK: 40.422.093 bytes, SHA-256 `6056306a05cdcaf8adf78024209c0ddf757546e1b2f0a40c3e5615ca35bca829`.
- **0.7.21** (339): normalizador con ganancia fija por canal, con el modo experimental de imagen SDR.
- Anteriores: 0.7.20 (nivelación más rápida), 0.7.19 (logos por volumen, CHV en la Guía), 0.7.18 (Highfly, Meganoticias, OSD).

## Labs y guía (0.7.22)

- Base de rollback: rama `backup/base-0.7.20-audio-fijo` (`ba56ca5`: 0.7.20 + ganancia fija del normalizador, sin imagen). Si Labs se retira, se vuelve ahí.
- **Labs**: 8.ª pestaña de Opciones, dos columnas, todo apagado por defecto y con la misma clave, intentos y bloqueo que adultos (entrar no desbloquea adultos; estado solo en memoria; «Bloquear Labs»). Voz e imagen tienen maestro e interruptores por separado: voz con «Responder en voz» y tres familias (Canales y zapeo; Reproducción y Guía; Consultas de la guía), imagen con Escalado Apagado|FSR, Detalle, Luz y Deband. «Restablecer Labs» borra solo `labs_*` e `image_quality_*`.
- **Voz**: panel push-to-talk sobre el video; activación En pantalla (Probar búsqueda), Botón de voz o Mantén Play/Pausa (~0,4 s; el toque corto conserva el atajo). TinyASR local (Apache-2.0), modelo español incluido y TTS offline opcional. Comandos: pon/canal siguiente/anterior y filtros; volumen, Guía, subtítulos, fuentes y Opciones; consultas de EPG por canal, ahora y género (ventana de 6 h en preguntas abiertas). Verificado en emulador: hold Play/Pausa abre el panel; «¿Qué películas de acción hay?» lista 5 programas de 3 canales; «¿Qué dan en TVN?» da «Ahora TVN · ¡Ahora Caigo!»; una familia apagada responde «Esa función está apagada en Labs.». Límite conocido: «Pon TVN» puede oírse «Ponte VN»; `transcribeWithContext` no se usa porque el sesgo empeora otras frases.
- **Guía**: la EPG se revalida al abrir la Guía y cada 5 min mientras está abierta (solo EPG, sin recargar listas ni tocar la reproducción). RWND muestra en la fila de la Guía los temas reales más el `Live` residual. Categorías `<category>` en la EPG (caché v4) para consultas por género.
- **Imagen**: el modo experimental SDR salió de «Video y audio» y vive en Labs con sus preferencias; solo SDR y salida ≤1080p. B2.2 (desentrelazado GL) queda pendiente.
- **Golden Edge** (Lista M3U): la guía pasa a mi.tv `cl/golden-edge` con título original de películas y respaldo Claro Colombia 1068913; se retiran UY1 y las fuentes atrasadas ~1 h (publicado en Lista M3U).
- Verificación local: suites debug y experimental en verde, lint y builds OK; smoke test en VibeTV OK (canal directo, OSD, Guía, Fuentes, Opciones); una corrida conjunta marcó un test de tiempos de Vavoo que pasó aislado. Pendiente: prueba en la Hisense (voz, hold Play/Pausa, TTS audible, micrófono del control); la guía con TVN3/RWND se verificó en emulador.

## Pendiente de verificar en la TV (Hisense)

- Labs/voz: hold Play/Pausa y botón de voz; TTS audible; micrófono del control; nombres de canales (TVN/ESPN).
- Entrelazados (Chromecast 4K: HBO 2 a ~40 de 60; rehecho en 0.7.16), desentrelazado B2.2 e imagen experimental; fluidez y nitidez de logos.
- Informe de la TV (#217), Opciones sin cortes, título del OSD a 740 dp, Roboto 3 como en los mockups.
- Highfly (Sky/Tennis/Premier/TNT), código gratuito, logos, cortes y segmentos TS incompletos; arranque/resolución lenta.
- Aviso de mejor calidad, informe de cierre/ANR, vuelta de otra app y catálogo ETag; lista vacía que deje la Lista 2 vieja.
- La Guía con TVN3/RWND se verificó en emulador; falta verla en la Hisense.

## Ideas abiertas (no empezar sin que el usuario lo pida)

- En pausa por decisión del usuario: mascotas (Pixi y Ghosty) y animación de inicio.
- Seguir separando `MainSelector`, `MainPlayback` y `SettingsActivity` (#111).

## Entorno

- Windows; repos en `D:\Users\SP4MM3R\Documents\Proyectos IA\`; `gh` autenticado. Disco D con poco espacio: si un commit falla por espacio, avisar; no borrar nada del usuario.
- Emulador y SDK en `%LOCALAPPDATA%/Android/Sdk`; AVD VibeTV. APK release local: `assembleRelease` y firmar con `apksigner` y la clave de depuración (desinstalar antes la versión oficial).
- Mockups: Roboto del emulador; nunca Segoe UI. Labs y voz en `design/labs-20261231/` y `design/voice-20261231/`.
- Setup de ambos repos y glosario: `Lista M3U/docs/entorno.md` y `docs/glosario.md`.

## Automatización

- El código lo escribe el agente a cargo; OpenCode ya no se usa (decisión del usuario) y su workflow (`.github/workflows/opencode.yml`) queda sin uso.
