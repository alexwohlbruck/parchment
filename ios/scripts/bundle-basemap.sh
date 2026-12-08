#!/usr/bin/env bash
# Xcode pre-build step: export the web map styles when missing or stale, then copy them,
# with the Latin glyphs of the fonts they use and the globe relief, into the app under `basemap/`, laid out
# as the web origin serves them.
set -euo pipefail

WEB="$SRCROOT/../web"
OUT="$WEB/public/styles/v1"
DEST="$TARGET_BUILD_DIR/$UNLOCALIZED_RESOURCES_FOLDER_PATH/basemap"
export PATH="$HOME/.bun/bin:/opt/homebrew/bin:/usr/local/bin:$PATH"

inputs=(
  "$WEB/src/lib/map-style"
  "$WEB/src/lib/map/style"
  "$WEB/src/lib/layers"
  "$WEB/src/lib/map-time"
  "$WEB/src/lib/transit/portolan"
  "$WEB/src/styles/themes.css"
  "$WEB/src/types/map.types.ts"
  "$WEB/scripts/export-map-styles.ts"
  "$WEB/scripts/lib"
  "$WEB/public/sprites"
  "$WEB/public/globe/v2/vector"
  "$SRCROOT/../server/src/lib/category"
  "$SRCROOT/../server/src/constants/default-layers"
)
if [[ ! -f "$OUT/manifest.json" || -n "$(find "${inputs[@]}" -newer "$OUT/manifest.json" -print -quit)" ]]; then
  echo "Exporting map styles"
  (cd "$WEB" && bun run export:styles)
fi

mkdir -p "$DEST/styles/v1" "$DEST/globe/v2/relief"
rsync -a --delete "$OUT/" "$DEST/styles/v1/"
rsync -a --delete "$WEB/public/globe/v2/relief/" "$DEST/globe/v2/relief/"

# Which font stacks the styles name only changes with the export.
FONTS="$DERIVED_FILE_DIR/basemap-fonts.txt"
if [[ ! "$FONTS" -nt "$OUT/manifest.json" ]]; then
  mkdir -p "$DERIVED_FILE_DIR"
  for dir in "$WEB"/public/fonts/*/; do
    name=$(basename "$dir")
    if grep -qF "\"$name\"" "$OUT"/*-*-*-*.json; then echo "$name"; fi
  done > "$FONTS"
fi
used=()
# Only Latin and Latin Extended glyphs ship; other ranges load from the network.
while IFS= read -r name; do
  used+=(--include "/$name/" --include "/$name/0-255.pbf" --include "/$name/256-511.pbf")
done < "$FONTS"
# macOS's openrsync keeps excluded files despite --delete-excluded, so the few glyph files are copied fresh.
rm -rf "$DEST/fonts"
rsync -a ${used[@]+"${used[@]}"} --exclude '*' "$WEB/public/fonts/" "$DEST/fonts/"
