#!/usr/bin/env bash
# Build, install and launch Parchment in the iOS simulator.
#
#   scripts/preview.sh [--screenshot <path>] [--appearance dark|light]
#                      [--url <path>] [--search <query>] [--route <app-route>] [--sheet peek|half|full]
#                      [--session-token <token>] [--server <url>]
#                      [--camera <lat>,<lng>,<zoom>[,<bearing>,<pitch>]] [--pitch-cycle]
#                      [--terrain off|cycle] [--objects off|cycle] [--daynight]
#                      [--layers map|collections|canvases] [--expand <groupId>] [--all-layers]
#                      [--map-time <day>,<minutes>] [--accent <accent>] [--settings-search <query>]
#                      [--avatar-crop <image path>] [--onboarding <step id>]
#                      [--realtime-log] [--realtime-throwing-handler] [--debug-mutations] [--debug-enqueue <n>]
#                      [--language <code>] [--device <name>] [--wait <seconds>]
#
# --url opens any web path (e.g. /place/node/1, /settings, /nope). --route and --sheet
# open a debug route (e.g. signin-code, passkeys) or sheet height, for screenshots.
# --session-token signs in with that session without storing it. --server selects a
# server. --camera opens the map at that camera. --pitch-cycle animates the pitch 0 → 30 → 0
# every 3 seconds. --terrain off launches with 3D terrain off; cycle turns it off and on every
# 4 seconds. --objects does the same for 3D objects (bridge decks, tunnel cuts). --daynight shows the
# Day & night layer. --layers opens the
# layer selector on a tab, --expand opens one of its rows, and --all-layers shows the rows the app
# can't draw yet. --map-time fixes the layers' time (day 0 is Monday). --accent launches with that
# accent colour (e.g. cobalt) without storing it. --settings-search types into Settings' search.
# --avatar-crop opens Account's photo cropper on that image. --onboarding opens onboarding on that step. --realtime-log prints the socket's state
# and frames, --realtime-throwing-handler registers a realtime owner that throws, --debug-mutations
# registers the debug:echo queued write and --debug-enqueue queues that many of them when the account
# opens. --timeline-fixture answers Timeline and place visits from fixture data. --friends-fixture does the same for
# friends, invitations, locations and shares; --tile-status-fixture busy|settled|failed sets the dashboard tiles' statuses; --lookout-tab opens Lookout on a tab; --freeze-motion holds marker pulses. --platform-fixture writes a sample widget snapshot; --activity-preview drive|transit-waiting|transit-riding|departure starts a sample Live Activity. --language launches in that language (e.g. es). --wait is how long to let the map load before a screenshot (default 4).
set -euo pipefail

cd "$(dirname "$0")/.."
ROOT=$(pwd)
DERIVED="${DERIVED_DATA:-$ROOT/build/DerivedData}"
BUNDLE_ID=app.parchment
DEVICE_NAME="iPhone 17 Pro"
SCREENSHOT=""
APPEARANCE=""
WAIT=4
LAUNCH_ARGS=()

while [[ $# -gt 0 ]]; do
  case "$1" in
    --screenshot) SCREENSHOT="$2"; shift 2 ;;
    --appearance) APPEARANCE="$2"; shift 2 ;;
    --url) LAUNCH_ARGS+=(-url "$2"); shift 2 ;;
    --search) LAUNCH_ARGS+=(-search "$2"); shift 2 ;;
    --route) LAUNCH_ARGS+=(-route "$2"); shift 2 ;;
    --sheet) LAUNCH_ARGS+=(-sheet "$2"); shift 2 ;;
    --session-token) LAUNCH_ARGS+=(-session-token "$2"); shift 2 ;;
    --server) LAUNCH_ARGS+=(-parchment-selected-server "$2"); shift 2 ;;
    --camera) LAUNCH_ARGS+=(-camera "$2"); shift 2 ;;
    --pitch-cycle) LAUNCH_ARGS+=(-pitch-cycle YES); shift ;;
    --terrain) LAUNCH_ARGS+=(-terrain "$2"); shift 2 ;;
    --objects) LAUNCH_ARGS+=(-objects "$2"); shift 2 ;;
    --daynight) LAUNCH_ARGS+=(-daynight YES); shift ;;
    --layers) LAUNCH_ARGS+=(-layers "$2"); shift 2 ;;
    --expand) LAUNCH_ARGS+=(-expand "$2"); shift 2 ;;
    --all-layers) LAUNCH_ARGS+=(-all-layers YES); shift ;;
    --map-time) LAUNCH_ARGS+=(-map-time "$2"); shift 2 ;;
    --map-tool) LAUNCH_ARGS+=(-map-tool "$2"); shift 2 ;;
    --points) LAUNCH_ARGS+=(-points "$2"); shift 2 ;;
    --time) LAUNCH_ARGS+=(-time "$2"); shift 2 ;;
    --shadows) LAUNCH_ARGS+=(-map-shadows "$2"); shift 2 ;;
    --buildings) LAUNCH_ARGS+=(-map-buildings3d "$([[ $2 == off ]] && echo NO || echo YES)"); shift 2 ;;
    --accent) LAUNCH_ARGS+=(-app.theme.accentColor "$2"); shift 2 ;;
    --settings-search) LAUNCH_ARGS+=(-settings-search "$2"); shift 2 ;;
    --avatar-crop) LAUNCH_ARGS+=(-avatar-crop "$2"); shift 2 ;;
    --onboarding) LAUNCH_ARGS+=(-onboarding "$2"); shift 2 ;;
    --realtime-log) LAUNCH_ARGS+=(-realtime-log YES); shift ;;
    --realtime-throwing-handler) LAUNCH_ARGS+=(-realtime-throwing-handler YES); shift ;;
    --debug-mutations) LAUNCH_ARGS+=(-debug-mutations YES); shift ;;
    --debug-enqueue) LAUNCH_ARGS+=(-debug-enqueue "$2"); shift 2 ;;
    --language) LAUNCH_ARGS+=(-AppleLanguages "($2)"); shift 2 ;;
    --device) DEVICE_NAME="$2"; shift 2 ;;
    --simulate) LAUNCH_ARGS+=(-simulate "$2"); shift 2 ;;
    --timeline-fixture) LAUNCH_ARGS+=(-timeline-fixture YES); shift ;;
    --friends-fixture) LAUNCH_ARGS+=(-friends-fixture YES); shift ;;
    --tile-status-fixture) LAUNCH_ARGS+=(-tile-status-fixture "$2"); shift 2 ;;
    --lookout-tab) LAUNCH_ARGS+=(-lookout-tab "$2"); shift 2 ;;
    --freeze-motion) LAUNCH_ARGS+=(-freeze-motion YES); shift ;;
    --platform-fixture) LAUNCH_ARGS+=(-platform-fixture YES); shift ;;
    --activity-preview) LAUNCH_ARGS+=(-activity-preview "$2"); shift 2 ;;
    --wait) WAIT="$2"; shift 2 ;;
    -h|--help) sed -n '2,27p' "$0"; exit 0 ;;
    *) echo "Unknown option: $1" >&2; exit 1 ;;
  esac
done

step() { printf '\033[1m%s\033[0m\n' "$*"; }

# XcodeGen lists files explicitly, so a new or removed source file needs a regenerate too.
fingerprint=$( { cat project.yml; find Parchment ParchmentKit ParchmentWidgets ParchmentTests -type f ! -name Info.plist | sort; } | shasum | cut -d' ' -f1)
if [[ ! -d Parchment.xcodeproj || ! -f Parchment/Info.plist || "$(cat build/.project-fingerprint 2>/dev/null)" != "$fingerprint" ]]; then
  step "Generating project"
  xcodegen generate --quiet
  mkdir -p build
  echo "$fingerprint" > build/.project-fingerprint
fi

UDID=$(xcrun simctl list devices available -j | DEVICE_NAME="$DEVICE_NAME" python3 -I -c '
import json, os, re, sys
runtimes = json.load(sys.stdin)["devices"]
ios = sorted(
    (k for k in runtimes if ".SimRuntime.iOS-" in k),
    key=lambda k: [int(n) for n in re.findall(r"\d+", k.split("iOS-")[1])],
    reverse=True,
)
for runtime in ios:
    for device in runtimes[runtime]:
        if device["name"] == os.environ["DEVICE_NAME"]:
            print(device["udid"]); sys.exit()
for runtime in ios:
    phones = [d for d in runtimes[runtime] if d["name"].startswith("iPhone")]
    if phones:
        print(phones[-1]["udid"]); sys.exit()
')
[[ -n "$UDID" ]] || { echo "No iPhone simulator found" >&2; exit 1; }

# The xcframework ships with every file dated 1980, so Xcode never sees a rebuilt engine as newer.
ENGINE="$ROOT/../../maplibre-native/dist-parchment/ios/MapLibre.xcframework"
engine_fingerprint=$(find "$ENGINE" -type f -print0 | LC_ALL=C sort -z | xargs -0 cat | shasum | cut -d' ' -f1)
if [[ -d "$DERIVED" && "$(cat build/.engine-fingerprint 2>/dev/null)" != "$engine_fingerprint" ]]; then
  step "Engine changed, clearing its stale copies"
  rm -rf "$DERIVED"/Build/Products/*/MapLibre.framework \
    "$DERIVED"/Build/Products/*/Parchment.app/Frameworks/MapLibre.framework \
    "$DERIVED/ModuleCache.noindex" \
    "$DERIVED/Build/Intermediates.noindex/SwiftExplicitPrecompiledModules"
fi

xcrun simctl boot "$UDID" 2>/dev/null || true
open -g -a Simulator --args -CurrentDeviceUDID "$UDID"

# A generic destination skips xcodebuild's device lookup, which costs more than an incremental build.
step "Building"
start=$(date +%s)
xcodebuild build \
  -project Parchment.xcodeproj \
  -scheme Parchment \
  -configuration Debug \
  -destination "generic/platform=iOS Simulator" \
  -derivedDataPath "$DERIVED" \
  -skipMacroValidation \
  ${XCODE_JOBS:+-jobs $XCODE_JOBS} \
  ARCHS="$(uname -m)" ONLY_ACTIVE_ARCH=NO \
  -quiet
echo "$engine_fingerprint" > build/.engine-fingerprint
echo "Built in $(( $(date +%s) - start ))s"

xcrun simctl bootstatus "$UDID" -b >/dev/null
[[ -n "$APPEARANCE" ]] && xcrun simctl ui "$UDID" appearance "$APPEARANCE"

step "Launching"
xcrun simctl install "$UDID" "$DERIVED/Build/Products/Debug-iphonesimulator/Parchment.app"
xcrun simctl terminate "$UDID" "$BUNDLE_ID" 2>/dev/null || true
xcrun simctl launch "$UDID" "$BUNDLE_ID" ${LAUNCH_ARGS[@]+"${LAUNCH_ARGS[@]}"} >/dev/null

if [[ -n "$SCREENSHOT" ]]; then
  sleep "$WAIT"
  mkdir -p "$(dirname "$SCREENSHOT")"
  xcrun simctl io "$UDID" screenshot "$SCREENSHOT" >/dev/null
  echo "Screenshot: $SCREENSHOT"
fi
