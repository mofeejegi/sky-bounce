#!/bin/bash
# Makes one flat picture of each sky, for where no layers can move: behind the Dash's end scenes, and on the scoreboard's
# own page (webApp's board.html). The game itself draws them, so run this when a sky has changed.
# Usage: art/flat.sh [lowlands ...]     (needs `./gradlew :desktopApp:previewKit` once, as art/preview.sh does)
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"; KIT="${PREVIEW_KIT:-$ROOT/desktopApp/build/preview}"; GAME="$ROOT/shared/src/commonMain/composeResources"
JAVA="${JAVA:-$(/usr/libexec/java_home -v 21 2>/dev/null || true)/bin/java}"; [ -x "$JAVA" ] || JAVA=java
OUT="$ROOT/art/review/flat"; rm -rf "$OUT"; mkdir -p "$OUT"
"$JAVA" -Xmx2g -Djava.awt.headless=true -cp "$(sed "s|^|$KIT/|" "$KIT/classpath" | paste -sd: -)" app.skybounce.FlatSkies "$GAME/files/skies" "$OUT" "$@"
for f in "$OUT"/*.png; do cwebp -quiet -m 6 -sharp_yuv -q 88 "$f" -o "$GAME/drawable/bg_$(basename "$f" .png).webp"; done
