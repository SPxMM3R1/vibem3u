# ESTADO.md — VibeM3U hoy

Cómo está todo **ahora** y qué falta. No es un diario: al cambiar algo se reemplaza lo que dejó de
ser cierto (la historia queda en los commits y en `docs/archivo/`). Reglas: `AGENTS.md`.

## Versión publicada

- **0.6.88** (`versionCode` 297), tag `v0.6.88` al unir: ESPN 8 no mueve nada del OSD (se revirtió el desplazamiento de la 0.6.87). Su logo se mide con el lienzo de ESPN 7 (`LogoFit.STACKED`) y THE OCHO se dibuja debajo fuera de la medida (sin `clipChildren`), achicado si no cabe. Emulador: ESPN y el OSD en las mismas filas en 027 y 028 (Δ < 0,1 px). Sin prueba en la Hisense.
- **0.6.86–0.6.87**: logo de ESPN 8 con texto debajo (PR #26–#28).
- **0.6.85** (`versionCode` 294), tag `v0.6.85` (2026-12-01, tag pedido por el usuario; CI en verde, sin prueba en el emulador).
- Contenido reciente que conviene conocer:
  - 0.6.85 (publicada sin prueba en el emulador): perfil de arranque
    (`baseline-prof.txt` + `profileinstaller`); Vavoo no vuelve a pedir la lista que la prueba
    liviana acaba de bajar (`RecentPlaylists`, 3 s, un uso); logos del OSD recortados en memoria
    y los de los vecinos preparados antes (salen en el primer cuadro); Guía con una `RenderNode`
    por fila (al bajar solo se graba la que entra) y sin el título doble del bloque con foco
    (la escena traía el título normal bajo el destacado translúcido; ahora se recorta ese hueco). Buffer de inicio sin cambios (sigue en 1 s).
  - 0.6.84: el logo publicado del layout (`logoPath`/`logoOverride`) manda sobre el `tvg-logo`
    de la M3U; los wordmarks monocromáticos oscuros se dibujan en blanco (Discovery ya con su
    wordmark). Pendiente en Lista M3U: publicar el logo actualizado de Golden; su fila 58 sigue
    apuntando al `GOLDEN HD` viejo (`logos/lista2/765f1257f5fd.png`) y el nuevo
    `logos/catalogue/golden-mx.png` ya existe.
  - 0.6.83: Vavoo abre rápido en frío. Guarda en disco el id live2 de cada versión (abre sin
    índice) y el índice reducido ya normalizado; las expresiones se compilan una vez; si un
    dominio de `/live/resolve` no contesta en 0,8 s se pregunta al siguiente a la vez. Emulador,
    DAZN F1 tras abrir la app: de 15 s a 3,1 s para resolver (18 → 5,9 s hasta la imagen); solo
    con índice en disco 5,0 s; id guardado muerto 5,6 s; primera vez tras instalar 9,2 s. Con la
    app abierta sigue en ~3 s (pedir enlace + lista + 32 KB, en serie).
  - 0.6.82: al zapear, el cuadro con el canal nuevo en el OSD se dibuja antes de guardar el
    canal y armar la fuente; los logos quedan subidos a la GPU desde el hilo de fondo. Se quitó
    la sombra difusa que aparecía arriba a la izquierda del OSD (la sombra del reloj se ubicaba
    con coordenadas de su columna desde la 0.6.80).
  - 0.6.72–0.6.81: Guía con `RenderNode`, Vavoo solo por `live2`, catálogo liviano, capa de
    hardware en animaciones chicas, OSD técnico en dos filas sin rótulos.

## Fluidez medida en la Hisense (2026-11-28, ADB autorizado por el usuario)

- Hisense «SmartTV 4K FFM», Android 12, MediaTek mt5896 (4 núcleos, 2,4 GB), pantalla 4K a
  60 Hz; las apps dibujan a 1920 × 1080. El cuello de botella es la GPU y el trabajo puntual al
  abrir un canal, no la CPU de la UI.
- Guía: casi siempre en tiempo (GPU p50 ~5 ms); los tirones son al rehacer la escena al bajar.
- Zapeo: cuadros tarde por el hilo principal ocupado al abrir el canal (p90 48 ms), por la subida
  de imágenes nuevas (logo) y por la GPU (~10 ms). 0.6.82 y 0.6.85 sin medir en la TV: el
  usuario prefirió no medirlas por ahora.
- Con el OSD quieto la app no dibuja (0 cuadros): no hay redibujos innecesarios.

## Pendiente de verificar en la TV del usuario (Hisense)

- Fluidez de la Guía y de las animaciones con la 0.6.80 (en el emulador mejoró: hilo de interfaz
  p99 de 83 a 13 ms al mover el foco).
- Que las barras de avance se vean finas (aviso de actualización).
- Que 028 y 029 no aparezcan duplicados (no se reprodujo en el emulador).
- Si los segmentos TS llegan cortados también en la TV (`adb logcat -s VibeM3U-Playback`, línea
  «segmento TS incompleto aceptado»); en el emulador pasa siempre. Pedirle al usuario que lo
  mire; no conectarse a la TV.

## Ideas abiertas (no empezar sin que el usuario lo pida)

- En pausa por decisión del usuario: mascotas (Pixi y Ghosty) y animación de inicio.

## Entorno

- Windows; repos en `D:\Users\SP4MM3R\Documents\Codex\`; `gh` autenticado. El disco D tiene poco
  espacio: si un commit falla por espacio, avisar; no borrar nada del usuario.
- Emulador y SDK en `%LOCALAPPDATA%/Android/Sdk`. Para APK release local: `assembleRelease` y
  firmar con `apksigner` y la clave de depuración (desinstalar antes la versión oficial).
- Mockups: imagen con la Roboto del emulador; nunca Segoe UI.

## Automatización con OpenCode Go

- Workflow `.github/workflows/opencode.yml`: comentar `/opencode` o `/oc` en un issue o PR lo
  ejecuta en GitHub Actions. Modelo en `model:` (`opencode-go/<id>`); clave en el secreto
  `OPENCODE_API_KEY`.
- Pendiente de activar (lo hace el usuario): instalar la GitHub App de OpenCode en el repo y
  guardar la clave como secreto. Sin eso el workflow no puede correr.
- Modelo: `opencode-go/deepseek-v4.1-flash` (id verificado en el endpoint de OpenCode Go). Exige
  que la privacidad del espacio de trabajo esté en «Global» (Regions) en la consola.
- Pendiente de verificar: el nombre de la variable de la clave para OpenCode Go (`OPENCODE_API_KEY`);
  la documentación consultada no lo confirma.
