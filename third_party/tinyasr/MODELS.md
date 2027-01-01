# Modelos y atribuciones

Los dos assets de `app/src/main/assets/models/` se copian **byte a byte** desde `models/` de
`dkaraush/tinyasr`, revisión `c2e03f26442ab2e4b9e14c3919a85eede2f86d84` (ver
[`README.md`](README.md)). No se descomprimen ni se recomprimen en el repo; el código Java los
descomprime a `filesDir` antes de `load()`.

| Asset en el repo | Bytes `.gz` | Bytes descomprimido | SHA-256 del `.gz` | Origen en upstream |
|---|---:|---:|---|---|
| `en-es-it-pt.tzf.gz` | 32 201 841 | 36 923 569 | `7f2dcfcf16abd076769291aff538afa48ae08697c1ec69b90c7b9896f28b2e20` | `models/en-es-it-pt.tzf.gz` |
| `silero_vad.onnx.gz` | 1 936 861 | 2 204 103 | `4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13` | `models/silero_vad.onnx.gz` |

El modelo `en-es-it-pt` reconoce inglés, español, italiano y portugués (`languages()` devuelve
`en,es,it,pt`). Formato: TZF (cabecera TinyASR API/modelos 10). La VAD es Silero VAD v5/v6 en
ONNX; TinyASR la usa para segmentar el audio antes del segundo pase.

## Licencias

### TinyASR (código y archivos de modelos)

- Proyecto: <https://github.com/dkaraush/tinyasr>
- Licencia: **Apache License 2.0**; texto completo en [`LICENSE`](LICENSE).
- El README del proyecto upstream declara: *"tinyasr, including the model files in `models/`, is
  licensed under the Apache License 2.0 (LICENSE)."*
- Copyright: ver el aviso del proyecto upstream; el `LICENSE` Apache-2.0 se incluye sin
  modificaciones.

### Datos de entrenamiento: YODAS v3 (CC BY 3.0)

- Los modelos fueron entrenados principalmente con **YODAS v3** (ESPnet):
  <https://huggingface.co/datasets/espnet/yodas3>
- Licencia: **Creative Commons Attribution 3.0 Unported (CC BY 3.0)**,
  <https://creativecommons.org/licenses/by/3.0/>; texto legal en
  [`LICENSE-CC-BY-3.0.txt`](LICENSE-CC-BY-3.0.txt).
- YODAS es un corpus de audio de YouTube con licencias Creative Commons; la atribución por
  fuente está en la *dataset card* del enlace anterior.
- Cambios: no se modificaron ni reentrenaron los modelos; se redistribuyen en la forma
  comprimida publicada por `dkaraush/tinyasr`.

### Silero VAD (MIT)

- Proyecto: <https://github.com/snakers4/silero-vad>
- Licencia: **MIT**, `Copyright (c) 2020-present Silero Team`; texto en
  [`LICENSE-silero-vad-MIT.txt`](LICENSE-silero-vad-MIT.txt).
- `silero_vad.onnx.gz` es la copia que distribuye `dkaraush/tinyasr` en `models/`; TinyASR la
  carga para la detección de actividad de voz.

## Atribución resumida

> TinyASR © dkaraush/tinyasr, Apache-2.0. Modelos entrenados principalmente con YODAS v3
> (ESPnet, CC BY 3.0); VAD de Silero (MIT).

Cualquier redistribución de la app que incluya estos assets debe conservar esta página, los
textos de licencia de esta carpeta y la atribución anterior.
