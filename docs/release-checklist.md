# Checklist de release (VibeM3U)

Para el PR que sube `versionName`/`versionCode`. Un cambio solo de documentación no requiere
bump ni esta checklist (ver `REGLAS.md` §7). El último número siempre va con
dos dígitos y el `versionCode` sube en 1.

## Requisitos duros (bloquean la publicación)

- [ ] El PR sube solo el último número de versión y el `versionCode` en +1
      (`app/build.gradle.kts`), con el formato de dos dígitos (0.7.01, nunca 0.7.1).
- [ ] CI en verde en el PR con la corrida completa de `AGENTS.md` (tests de unidad en sus tres
      sabores, lint en los tres, ensambles debug/experimental/release y `local-catalog`).
- [ ] Al unir a `main`, «Publicar APK» vuelve a correr solo `testReleaseUnitTest`, `lintRelease`
      y `assembleRelease`; las otras dos variantes ya quedaron cubiertas por CI.
- [ ] Smoke test en emulador `VibeTV` sin ventana: abrir un canal directo de Lista 1 que abra
      (verificado dos veces), recorrer OSD, Guía, «Fuentes y calidades» y Opciones con el
      control, revisar logs `VibeM3U-Startup`, `VibeM3U-Quality` y `VibeM3U-Playback`, y cerrar
      el emulador. Si el emulador se cae al decodificar, se reporta el crash: no se salta el
      smoke test en silencio.
- [ ] Aprobación explícita del usuario para publicar. Un «sí» no es un «publica».
- [ ] Tras unir el PR a `main`: el workflow «Publicar APK» crea tag y release solo si no
      existían; verificar con `gh release view` (asset presente, tamaño y SHA-256 registrados
      en el commit de cierre o en el PR). Nunca force-push ni tags a mano para forzar una
      segunda publicación.

## Pendientes en la Hisense (no los corre el CI)

Cada ítem de `ESTADO.md` § «Pendiente de verificar en la TV» se anota acá con su resultado:
✅ verificado (fecha y cómo) o ⏭️ sigue pendiente aceptado por el usuario para esta versión.
Ningún ítem se da por bueno sin evidencia, y ninguno bloquea por sí solo salvo decisión
expresa del usuario en el PR de la release.

- [ ] Opciones sin cortes de texto (puntos 1 a 5) y título del OSD a 740 dp.
- [ ] Roboto 3 igual que en mockups.
- [ ] Logos por volumen en Guía y OSD (caja 78×28 / 117×42 dp; 1.000 / 2.250 dp²), CHV horizontal
      solo en la Guía y ESPN 8/Premium y HBO con sus segundas filas completas; nitidez del achicado en CPU.
- [ ] Highfly (Sky/Tennis/Premier/TNT) con el addon nuevo.
- [ ] Selector de la versión en la TV (foco, pantallas, Pulso, promover a principal).
- [ ] Topes de Roberto (#107/#109) sin disparar en uso normal; logs buscados limpios.
- [ ] Fluidez de Guía/animaciones y del zapeo en la TV real.
- [ ] Que 028 y 029 no aparezcan duplicados.
- [ ] Segmentos TS cortados: sin «segmento TS incompleto aceptado» en `VibeM3U-Playback`.
- [ ] Aviso de mejor calidad aceptado una vez en la TV (y reversión si falla).
- [ ] ANR/cierre nativo enviado como issue en el arranque siguiente, con la TV vinculada.
- [ ] RWND en vivo: tema real en OSD y Guía mientras suena (si la versión lo incluye).

Al cerrar la release: actualizar `ESTADO.md` en el mismo commit de cierre (nueva versión
publicada y pendientes que quedaron) y anotar en el PR el SHA-256 del APK publicado.
