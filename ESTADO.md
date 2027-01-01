# ESTADO.md — VibeM3U hoy

Qué hay **ahora** y qué falta; al cambiar algo se reemplaza lo que dejó de ser cierto. Reglas: `REGLAS.md`.

## Versión publicada

- **0.7.24** (342): memoria, foco y publicación. Abrir Labs ya no carga `.so` ni deja enlazado el TTS; el modelo se libera al cerrar voz y la EPG no se relee si está en RAM. Soft reboot interno al volver y publicación más rápida. APK: 40.455.197 bytes, SHA-256 `7a0f6f2b1f17a74a455a50907c2a43e4b198dbc4f46df9e9a8884efe2e27245f`.
- **0.7.23** (341): Labs corregido (foco/columnas, imagen solo en Labs, interruptores en cascada, FSR/Detalle independientes) y TTS con respaldo en línea si la TV no tiene voz española. APK: 40.438.825 bytes, SHA-256 `47078ca9450f3bb75b000a72c8616f3fd744f8adabf708ee589b5b8c4a0714f4`.
- Anteriores: 0.7.22 (Labs con voz local, imagen experimental y categorías EPG), 0.7.21 (ganancia fija del normalizador), 0.7.20 (nivelación más rápida), 0.7.19 (logos por volumen, CHV en la Guía), 0.7.18 (Highfly, Meganoticias, OSD). Rollback de Labs: `backup/base-0.7.20-audio-fijo` (`ba56ca5`).

## Memoria, foco y publicación (0.7.24)

- **Memoria**: la EPG no relee ni reconstruye el snapshot si ya está en RAM y la Guía solo revalida; al cargar snapshot comparte listas de categorías inmutables y sinopsis repetidas, y no renormaliza ni reordena; `EpgCategories` ya no se inicializa al parsear XMLTV; `merge` ignora guías vacías. Los logos y la caché de Vavoo se sueltan al perder foco/presión. `VoiceTts` usa un motor temporal para la sonda y cierra el motor al terminar; `VoiceEngine` con leases libera el modelo aunque la sesión se cierre durante la carga; `libtinyasr_jni.so` se carga recién al abrir voz. Los modelos `.gz` ya no se comprimen dos veces en el APK.
- **Foco y soft reboot**: `AppForegroundTracker` detecta cuándo no queda ninguna Activity propia (abrir Opciones no cuenta) y se suman pantalla off/on. Al perder foco se libera el reproductor aunque Opciones esté arriba; al volver, sin `recreate()`, se reabre el mismo canal (también de Lista 2) y se revalidan catálogo, M3U, EPG forzada (como máximo una vez por minuto), APK y logos. Logs: `VibeM3U-Focus`, `VibeM3U-Update`.
- **Publicación más rápida**: «Publicar APK» corre solo `testReleaseUnitTest lintRelease assembleRelease` y verifica la firma release; Android CI mantiene tests, lint y ensambles de las tres variantes, con caché de tareas y cancelación de corridas viejas en PR.
- **Verificación**: suite debug completa y tests focalizados EPG/voz/foco en verde. En VibeTV: Home→volver y pantalla off/on registran foco perdido y soft reboot, reabren el mismo canal y piden EPG; con Labs desbloqueado no se cargó `libtinyasr_jni.so` ni quedó motor TTS enlazado; el respaldo TTS en línea sonó. Release local: PSS ~53 MB en reposo (0.7.23 medía ~56 MB) y ~49 MB en segundo plano. Falta probar el soft reboot en la Hisense.

## Pendiente de verificar en la TV (Hisense)

- Congelamientos tras abrir Labs en 0.7.23 (TVN/AAC a pantalla completa, sin Guía): confirmar en 0.7.24 que no vuelven; comparar con un reinicio real sin Labs.
- Foco/soft reboot: Home, entrada de TV y pantalla apagada; que reabra el mismo canal, actualice guía y avise APK; probar con Opciones abierta y un canal de Lista 2.
- Labs/voz: maestro, hold Play/Pausa, TTS audible (sistema o en línea), micrófono del control, nombres de canales; TinyASR en 32 bits.
- Entrelazados (Chromecast 4K: ~40 de 60; con túnel activo falla, con túnel desactivado funciona), desentrelazado B2.2 e imagen experimental; fluidez y nitidez de logos.
- Informe de la TV (#217), Opciones sin cortes, título del OSD a 740 dp, Roboto 3 como en los mockups.
- Highfly (Sky/Tennis/Premier/TNT), código gratuito, logos, cortes y segmentos TS incompletos.
- Aviso de mejor calidad, informe de cierre/ANR, vuelta de otra app y catálogo ETag; lista vacía que deje la Lista 2 vieja.

## Ideas abiertas (no empezar sin que el usuario lo pida)

- En pausa por decisión del usuario: mascotas (Pixi y Ghosty) y animación de inicio.
- Seguir separando `MainSelector`, `MainPlayback` y `SettingsActivity` (#111).

## Entorno

- Windows; repos en `D:\Users\SP4MM3R\Documents\Proyectos IA\`; `gh` autenticado. Disco D con poco espacio: si un commit falla por espacio, avisar y no borrar nada del usuario.
- Emulador y SDK en `%LOCALAPPDATA%/Android/Sdk`; AVD VibeTV. APK release local: `assembleRelease` y firmar con `apksigner` y la clave de depuración (desinstalar antes la versión oficial). Tras el emulador usar siempre `-gpu host -feature -Vulkan`.
- Mockups: Roboto del emulador; nunca Segoe UI. Labs y voz en `design/labs-20261231/`, `design/labs-fix-20261231/` y `design/voice-20261231/`.
- Setup de ambos repos y glosario: `Lista M3U/docs/entorno.md` y `docs/glosario.md`.

## Automatización

- El código lo escribe el agente a cargo; OpenCode ya no se usa (decisión del usuario) y su workflow (`.github/workflows/opencode.yml`) queda sin uso.
