#!/bin/bash
# Renders the solid things of the game with Blender (https://www.blender.org, 5.3): clouds, stars, hoops, small solid things, dust, cloud things, fire, Low Orbit and its station.
# Usage: art/blender/render.sh [cloud names, star, bigstar, hoops, bits, puffs, launcher, seesaw, fire, orbit, station]   (all of them without a name)
# One at a time, on purpose: several at once fill the graphics card's memory, and a browser that is open then loses its picture.
# Output: art/raw/render/*.png. Run `node art/build.mjs sky` afterwards. The same script always gives the same picture.
set -euo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"; OUT="$HERE/../raw/render"; mkdir -p "$OUT"
BLENDER="${BLENDER:-/Applications/Blender.app/Contents/MacOS/Blender}"
run() { "$BLENDER" --background --factory-startup --python-exit-code 1 --python "$@" > "$OUT/last.log" 2>&1 || { echo "FAILED: $*"; grep -A6 Traceback "$OUT/last.log"; exit 1; }; }
declare_size() { case $1 in tower|broad) echo 720;; streak_*) echo 560;; heap_*) echo 860;; *) echo 520;; esac; }
[ $# -gt 0 ] || set -- tower broad plump low wave streak_a streak_b heap_a heap_b heap_c heap_d star bigstar hoops bits puffs launcher seesaw fire orbit station
for name in "$@"; do
  case $name in
    star) run "$HERE/star.py" -- "$OUT" star 0 23 24 192;;
    bigstar) run "$HERE/star.py" -- "$OUT" bigstar 0 23 24 256;;
    hoops) run "$HERE/hoop.py" -- "$OUT" all all;;
    bits) run "$HERE/bits.py" -- "$OUT";;
    puffs) run "$HERE/air_puffs.py" -- "$OUT" 40;;
    launcher) run "$HERE/air_launcher.py" -- "$OUT" 48;;
    seesaw) run "$HERE/air_seesaw.py" -- "$OUT" 40;;
    fire) for part in tail_a tail_b jet; do run "$HERE/fire.py" -- "$OUT" $part 32; done;;
    orbit) run "$HERE/orbit_sky.py" -- "$OUT" all; mv "$OUT"/orbit_{sky,earth}.png "$OUT/..";;
    station) run "$HERE/station.py" -- "$OUT" all 72; mv "$OUT"/orbit_{wheel,cabin,wing,truss}.png "$OUT/..";;
    *) run "$HERE/cloud.py" -- "$OUT" "$name" "$(declare_size "$name")" 64;;
  esac
  echo "ok $name"
done
