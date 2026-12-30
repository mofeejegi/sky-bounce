#!/bin/bash
# Draws a sky as the game shows it, from the ground of its zone to the next one, upright and wide: art/review/sky_<name>.png
# Usage: art/preview.sh canopy ...    or: art/preview.sh her [zones, such as 0,2,3] [frames between]    (her, close up: art/review/her_strip.png)
#    or: art/preview.sh piece hoops gate:3 ...    (what she meets on the way, in every world, or in one over time: art/review/piece_<name>.png)
# Run `node art/sky.mjs canopy` first. Needs `./gradlew :desktopApp:previewKit` once, and
# again when the game's own code has changed. PREVIEW_KIT can point to a copy of that folder.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"; KIT="${PREVIEW_KIT:-$ROOT/desktopApp/build/preview}"
JAVA="${JAVA:-$(/usr/libexec/java_home -v 21 2>/dev/null || true)/bin/java}"; [ -x "$JAVA" ] || JAVA=java   # (Java 21, as the build uses)
CP="$(sed "s|^|$KIT/|" "$KIT/classpath" | paste -sd: -)"; SKIES="$ROOT/shared/src/commonMain/composeResources/files/skies"
if [ "${1:-}" = her ]; then shift; exec "$JAVA" -Xmx2g -Djava.awt.headless=true -cp "$CP" app.skybounce.HerPreviewKt "$SKIES" "$ROOT/art/review/her_strip.png" "$@"; fi
if [ "${1:-}" = piece ]; then shift; exec "$JAVA" -Xmx2g -Djava.awt.headless=true -cp "$CP" app.skybounce.PiecePreviewKt "$SKIES" "$ROOT/art/review" "$@"; fi
for name in "$@"; do
  "$JAVA" -Xmx1500m -Djava.awt.headless=true -cp "$CP" app.skybounce.SkyPreviewKt "$SKIES" "$name" "$ROOT/art/review/sky_$name.png"
done
