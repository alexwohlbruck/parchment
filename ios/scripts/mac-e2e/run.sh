#!/usr/bin/env bash
# The Mac app's end-to-end suite, driven through the Accessibility API so it never moves the pointer or takes focus.
#   ios/scripts/mac-e2e/run.sh [--build] [--keep] [filter]
# See README.md.
set -euo pipefail

HERE="$(cd "$(dirname "$0")" && pwd)"
IOS="$(cd "$HERE/../.." && pwd)"
REPO="$(cd "$IOS/.." && pwd)"
WORK="${MAC_E2E_DIR:-/tmp/parchment-mac-e2e}"
DERIVED="${MAC_E2E_DERIVED:-$WORK/DerivedData}"
PORT="${MAC_E2E_PORT:-8797}"
BUNDLE_ID="app.parchment.e2e"
SEED=7061726368656e742d6e61746976652d746573742d7365727665722d73656564
export DEVELOPER_DIR="${DEVELOPER_DIR:-/Applications/Xcode-27.1.app/Contents/Developer}"

build=0 keep=0 filter=""
for arg in "$@"; do
  case "$arg" in
    --build) build=1 ;;
    --keep) keep=1 ;;
    *) filter="$arg" ;;
  esac
done
mkdir -p "$WORK"

if (( build )); then
  (cd "$IOS" && xcodegen generate -q)
  xcodebuild -project "$IOS/Parchment.xcodeproj" -scheme Parchment -configuration Debug \
    -destination 'platform=macOS,variant=Mac Catalyst,arch=arm64' -derivedDataPath "$DERIVED" -jobs 4 \
    CODE_SIGNING_ALLOWED=NO build > "$WORK/build.log" 2>&1 || { tail -20 "$WORK/build.log"; exit 1; }
fi

BUILT="$DERIVED/Build/Products/Debug-maccatalyst/Parchment.app"
[[ -d "$BUILT" ]] || { echo "No build at $BUILT; pass --build"; exit 1; }

# A copy under its own bundle id, so it never shares a container, defaults or Keychain with an installed Parchment.
# Extensions, URL schemes and document types go: the system would offer them beside the real app's.
APP="$WORK/Parchment E2E.app"
rm -rf "$APP"
ditto "$BUILT" "$APP"
rm -rf "$APP/Contents/PlugIns" "$APP/Contents/Extensions"
PLIST="$APP/Contents/Info.plist"
/usr/libexec/PlistBuddy -c "Set :CFBundleIdentifier $BUNDLE_ID" -c "Set :CFBundleName Parchment E2E" "$PLIST"
for key in CFBundleURLTypes CFBundleDocumentTypes UTImportedTypeDeclarations NSUserActivityTypes; do
  /usr/libexec/PlistBuddy -c "Delete :$key" "$PLIST" 2>/dev/null || true
done
find "$APP/Contents/Frameworks" -maxdepth 1 \( -name '*.framework' -o -name '*.dylib' \) -exec codesign --force -s - {} \; 2>/dev/null
codesign --force -s - --entitlements "$HERE/E2E.entitlements" "$APP"

# The driver.
swiftc -O "$HERE/AX.swift" "$HERE/Suite.swift" "$HERE/Frames.swift" "$HERE/Resize.swift" "$HERE/main.swift" -o "$WORK/mac-e2e"

server_pid=""
app_pid=""
cleanup() {
  [[ -n "$app_pid" ]] && kill "$app_pid" 2>/dev/null || true
  [[ -n "$server_pid" ]] && kill "$server_pid" 2>/dev/null || true
  if (( ! keep )); then
    /System/Library/Frameworks/CoreServices.framework/Frameworks/LaunchServices.framework/Support/lsregister -u "$APP" 2>/dev/null || true
    rm -rf "$APP"
  fi
}
trap cleanup EXIT

bun "$REPO/scripts/native-test-server/index.ts" --port "$PORT" > "$WORK/server.log" 2>&1 &
server_pid=$!
until curl -sf "http://localhost:$PORT/auth/sessions/current" -H 'Authorization: Bearer native-test-session' > /dev/null; do
  kill -0 "$server_pid" 2>/dev/null || { cat "$WORK/server.log"; exit 1; }
  sleep 0.2
done

# In the background: never activated, never in front.
open -g -n --stderr "$WORK/app.log" -a "$APP" --args -ApplePersistenceIgnoreState YES -hit-probe YES -parchment-selected-server "http://localhost:$PORT" -session-token native-test-session \
  -fixture-seed "$SEED" -url /
for _ in $(seq 50); do
  app_pid=$(pgrep -n -f "$APP/Contents/MacOS/" || true)
  [[ -n "$app_pid" ]] && break
  sleep 0.2
done
[[ -n "$app_pid" ]] || { echo "The app didn't start"; exit 1; }
echo "Parchment E2E running as pid $app_pid against http://localhost:$PORT"

if (( keep )) && [[ "$filter" == "--" ]]; then
  echo "Kept open; quit with: kill $app_pid $server_pid"
  trap - EXIT
  exit 0
fi
"$WORK/mac-e2e" "$app_pid" run $filter
