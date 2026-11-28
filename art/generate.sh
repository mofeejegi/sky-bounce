#!/bin/bash
# Generates raw art with the Codex CLI image tool (model gpt-6.1-sol, low reasoning effort).
# Usage: art/generate.sh character trampolines ...   (names match art/prompts/<name>.txt)
# Output: art/raw/<name>.png. Run `node art/build.mjs` afterwards to cut sprites into the app resources.
set -euo pipefail
ART="$(cd "$(dirname "$0")" && pwd)"
CODEX="${CODEX:-/Applications/ChatGPT.app/Contents/Resources/codex-cli/bin/codex}"
MODEL="${MODEL:-gpt-6.1-sol}"
EFFORT="${EFFORT:-low}"
mkdir -p "$ART/raw"
cd "$ART/raw"

for name in "$@"; do
  prompt_file="$ART/prompts/$name.txt"
  [ -f "$prompt_file" ] || { echo "no prompt: $prompt_file" >&2; exit 1; }
  rm -f "$name.png"
  # Optional reference images: art/prompts/<name>.ref lists paths relative to art/, one per line.
  ref=()
  if [ -f "$ART/prompts/$name.ref" ]; then while IFS= read -r line; do [ -n "$line" ] && ref+=(-i "$ART/$line"); done < "$ART/prompts/$name.ref"; fi
  "$CODEX" exec ${ref[@]+"${ref[@]}"} -m "$MODEL" -c "model_reasoning_effort=\"$EFFORT\"" --skip-git-repo-check -s workspace-write --ephemeral --color never \
    -o "$name.log" "Use your image generation tool to generate exactly ONE image from the description below. Then copy the resulting PNG into the current working directory as ./$name.png. Do not create, edit or delete any other files, and do not post-process the image. Reply with only the saved file path.

$( [ -f "$ART/prompts/$name.nostyle" ] || cat "$ART/prompts/_style.txt")

$(cat "$prompt_file")" </dev/null >/dev/null 2>"$name.err" || { echo "FAILED $name (see art/raw/$name.err)" >&2; continue; }
  if [ -f "$name.png" ]; then echo "ok $name $(sips -g pixelWidth -g pixelHeight "$name.png" | awk '/pixel/{printf "%s ", $2}')"; else echo "MISSING $name (see art/raw/$name.log)" >&2; fi
done
