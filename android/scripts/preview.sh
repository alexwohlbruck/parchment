#!/usr/bin/env bash
# Build, install and launch Parchment on an Android emulator.
#
#   scripts/preview.sh [--screenshot <path>] [--appearance dark|light]
#                      [--url <web-path>] [--route <app-route>] [--sheet peek|half|full]
#                      [--session-token <token>] [--signed-out] [--server <url>]
#                      [--camera <lat>,<lng>,<zoom>[,<bearing>,<pitch>]] [--pitch-cycle] [--terrain off|cycle] [--objects off]
#                      [--layers map|collections|canvases[:full]] [--expand <groupId>[,…]] [--all-layers]
#                      [--layer-on <groupId>[,…]] [--layer-appearance <groupId>=<id>] [--map-time <day>,<minutes>]
#                      [--basemap standard|hybrid|satellite] [--accent <id>|wallpaper] [--time <ISO instant>] [--search <query>]
#                      [--settings-search <query>] [--preview <settings-preview>] [--tile-status-fixture busy|settled|failed]
#                      [--avd <name>] [--wait <seconds>] [--headless]
#
# --url opens any web path (e.g. /place/node/1, /settings, /nope); --route and --sheet
# open the app at a named state (settings, appearance, passkeys, signin-code, item-icons,
# signin-servers, account-menu) or sheet height. All are for screenshots (debug builds only). --session-token stores a session for the selected server, to preview
# signed-in screens; --signed-out clears the app's data first. --server selects a server
# (and is the one --session-token signs in to). --camera opens the map there. --pitch-cycle
# animates the pitch 0 → 30 → 0 every 3 seconds, logging each frame under `PitchCycle`. --terrain
# off opens with 3D terrain off; cycle turns it off and on every 4 seconds. --objects off opens with 3D objects off. --layers opens the layers sheet on a
# tab (at full height with :full), --expand expands its rows and --all-layers shows the rows the app can't draw
# yet; --layer-on, --layer-appearance, --map-time (Monday-first day 0–6) and --basemap set layer state as taps
# would. --accent picks the app's accent colour. --time fixes the moment the buildings' sun and moon are for. --search
# focuses the search field and types the query. --settings-search types into Settings' search; --preview opens a
# Settings menu or dialog (account-edit-name, account-photo-menu, sessions-confirm, behavior-grid-menu, sync-scope-menu). --wait is how long to let
# the map load before a screenshot (default 4). --headless boots the emulator
# without a window when none is running.
set -euo pipefail

cd "$(dirname "$0")/.."
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
ADB="$SDK/platform-tools/adb"
EMULATOR="$SDK/emulator/emulator"
AVD=Medium_Phone_API_35
PACKAGE=app.parchment.debug
ACTIVITY=app.parchment.MainActivity
STUDIO_JDK="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
[[ -z "${JAVA_HOME:-}" && -d "$STUDIO_JDK" ]] && export JAVA_HOME="$STUDIO_JDK"

SCREENSHOT=""
APPEARANCE=""
WAIT=4
HEADLESS=false
SIGNED_OUT=false
EXTRAS=()

while [[ $# -gt 0 ]]; do
  case "$1" in
    --screenshot) SCREENSHOT="$2"; shift 2 ;;
    --appearance) APPEARANCE="$2"; shift 2 ;;
    # adb runs the command through the device's shell, so quote the path's ? & and #.
    --url) EXTRAS+=(--es url "'$2'"); shift 2 ;;
    --route) EXTRAS+=(--es route "$2"); shift 2 ;;
    --sheet) EXTRAS+=(--es sheet "$2"); shift 2 ;;
    --session-token) EXTRAS+=(--es session-token "$2"); shift 2 ;;
    --server) EXTRAS+=(--es server "$2"); shift 2 ;;
    --camera) EXTRAS+=(--es camera "$2"); shift 2 ;;
    --pitch-cycle) EXTRAS+=(--ez pitch-cycle true); shift ;;
    --terrain) EXTRAS+=(--es terrain "$2"); shift 2 ;;
    --objects) EXTRAS+=(--es objects "$2"); shift 2 ;;
    --layers) EXTRAS+=(--es layers "$2"); shift 2 ;;
    --expand) EXTRAS+=(--es expand "$2"); shift 2 ;;
    --all-layers) EXTRAS+=(--ez all-layers true); shift ;;
    --layer-on) EXTRAS+=(--es layer-on "$2"); shift 2 ;;
    --layer-appearance) EXTRAS+=(--es layer-appearance "$2"); shift 2 ;;
    --map-time) EXTRAS+=(--es map-time "$2"); shift 2 ;;
    --basemap) EXTRAS+=(--es basemap "$2"); shift 2 ;;
    --accent) EXTRAS+=(--es accent "$2"); shift 2 ;;
    --time) EXTRAS+=(--es time "$2"); shift 2 ;;
    --search) EXTRAS+=(--es search "'$2'"); shift 2 ;;
    --settings-search) EXTRAS+=(--es settings-search "'$2'"); shift 2 ;;
    --preview) EXTRAS+=(--es preview "$2"); shift 2 ;;
    --tile-status-fixture) EXTRAS+=(--es tile-status-fixture "$2"); shift 2 ;;
    --signed-out) SIGNED_OUT=true; shift ;;
    --avd) AVD="$2"; shift 2 ;;
    --wait) WAIT="$2"; shift 2 ;;
    --headless) HEADLESS=true; shift ;;
    -h|--help) sed -n '2,25p' "$0"; exit 0 ;;
    *) echo "Unknown option: $1" >&2; exit 1 ;;
  esac
done

step() { printf '\033[1m%s\033[0m\n' "$*"; }

emulator_serial() {
  for serial in $("$ADB" devices | awk '/^emulator-[0-9]+\tdevice$/ { print $1 }'); do
    if [[ "$("$ADB" -s "$serial" emu avd name 2>/dev/null | head -1 | tr -d '\r')" == "$AVD" ]]; then
      echo "$serial"
      return
    fi
  done
}

ANDROID_SERIAL=$(emulator_serial)
if [[ -z "$ANDROID_SERIAL" ]]; then
  step "Booting $AVD"
  port=5554
  while "$ADB" devices | grep -q "^emulator-$port"; do port=$((port + 2)); done
  flags=(-avd "$AVD" -port "$port" -no-audio -no-boot-anim -cores 4 -memory 4096)
  $HEADLESS && flags+=(-no-window)
  nohup "$EMULATOR" "${flags[@]}" > "/tmp/parchment-emulator-$AVD.log" 2>&1 &
  ANDROID_SERIAL="emulator-$port"
fi
export ANDROID_SERIAL
"$ADB" wait-for-device
# Also covers a system server that is restarting under load.
until [[ "$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == "1" ]] \
  && "$ADB" shell service check package 2>/dev/null | grep -q ": found" \
  && "$ADB" shell service check uimode 2>/dev/null | grep -q ": found"; do sleep 1; done

case "$APPEARANCE" in
  dark) "$ADB" shell cmd uimode night yes > /dev/null ;;
  light) "$ADB" shell cmd uimode night no > /dev/null ;;
  "") ;;
  *) echo "--appearance takes dark or light" >&2; exit 1 ;;
esac

step "Building"
start=$(date +%s)
./gradlew --quiet :app:installDebug
echo "Built and installed in $(( $(date +%s) - start ))s"

$SIGNED_OUT && "$ADB" shell pm clear "$PACKAGE" > /dev/null
step "Launching"
"$ADB" shell am start -W -S -n "$PACKAGE/$ACTIVITY" ${EXTRAS[@]+"${EXTRAS[@]}"} > /dev/null

if [[ -n "$SCREENSHOT" ]]; then
  sleep "$WAIT"
  mkdir -p "$(dirname "$SCREENSHOT")"
  "$ADB" exec-out screencap -p > "$SCREENSHOT"
  echo "Saved $SCREENSHOT"
fi
