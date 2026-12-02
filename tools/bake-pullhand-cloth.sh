#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
scratch="$(mktemp -d "${TMPDIR:-/tmp}/pullhand-cloth.XXXXXXXX")"
trap 'rm -f "$scratch/baker" "$scratch/light.pam" "$scratch/height.pgm"; rmdir "$scratch"' EXIT
"${CXX:-c++}" -O3 -std=c++17 tools/bake-pullhand-cloth.cpp -o "$scratch/baker"
"$scratch/baker" "$scratch/light.pam" "$scratch/height.pgm"
assets=pullhand/src/main/res/drawable-nodpi
ffmpeg -v error -y -i "$scratch/light.pam" -frames:v 1 "$assets/pullhand_cloth_light.png"
ffmpeg -v error -y -i "$scratch/height.pgm" -frames:v 1 -pix_fmt gray "$assets/pullhand_cloth_height.png"
