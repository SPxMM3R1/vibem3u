#!/usr/bin/env bash
# Genera app/src/main/res/font/roboto_variable.ttf: Roboto 3.015 de Google Fonts (OFL),
# ancho fijo 100, eje de peso 300-700, solo latín (los demás caracteres caen a la fuente del sistema).
set -euo pipefail
work="$(mktemp -d)"
python3 -m pip install --quiet --user "fonttools==4.69.1"
curl -sSfL -o "$work/src.ttf" "https://raw.githubusercontent.com/google/fonts/main/ofl/roboto/Roboto%5Bwdth,wght%5D.ttf"
echo "d7598e12c5dbef095ff8272cfc55da0250bd07fbdecbac8a530b9b277872a134  $work/src.ttf" | sha256sum -c -
mkdir -p third_party/roboto
curl -sSfL -o third_party/roboto/OFL.txt "https://raw.githubusercontent.com/google/fonts/main/ofl/roboto/OFL.txt"
python3 -m fontTools.varLib.instancer "$work/src.ttf" wdth=100 wght=300:700 -q -o "$work/inst.ttf"
python3 -m fontTools.subset "$work/inst.ttf" \
  --unicodes="U+0000-024F,U+0259,U+02BB-02BC,U+02C6,U+02DA,U+02DC,U+0300-036F,U+1E00-1EFF,U+2000-206F,U+20A0-20CF,U+2113,U+2122,U+2190-2199,U+2212,U+2215,U+25A0-25FF,U+2600-26FF,U+FEFF,U+FFFD" \
  --layout-features='*' --output-file=app/src/main/res/font/roboto_variable.ttf
rm -rf "$work"
ls -l app/src/main/res/font/roboto_variable.ttf
