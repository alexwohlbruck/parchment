#!/usr/bin/env bash
# Xcode pre-build step: regenerate Localizable.xcstrings from the web's i18n JSON when it is missing or stale (00b).
set -euo pipefail

REPO="$SRCROOT/.."
CATALOG="$SRCROOT/Parchment/Localizable.xcstrings"
export PATH="$HOME/.bun/bin:/opt/homebrew/bin:/usr/local/bin:$PATH"

if [[ ! -f "$CATALOG" || -n "$(find "$REPO/web/src/lib/i18n" "$REPO/scripts/export-native-strings.ts" -newer "$CATALOG" -print -quit)" ]]; then
  (cd "$REPO" && bun scripts/export-native-strings.ts --platform ios)
  touch "$CATALOG"
fi
