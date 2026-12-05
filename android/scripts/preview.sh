#!/usr/bin/env bash
# Build, install and launch Parchment on an Android emulator.
#
#   scripts/preview.sh [--screenshot <path>] [--appearance dark|light]
#                      [--route <app-route>] [--sheet peek|half|full]
#                      [--avd <name>] [--wait <seconds>] [--headless]
#
# --route and --sheet open the app at a route (e.g. settings, appearance, server)
# or sheet height, for screenshots (debug builds only). --wait is how long to let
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
EXTRAS=()

while [[ $# -gt 0 ]]; do
  case "$1" in
    --screenshot) SCREENSHOT="$2"; shift 2 ;;
    --appearance) APPEARANCE="$2"; shift 2 ;;
    --route) EXTRAS+=(--es route "$2"); shift 2 ;;
    --sheet) EXTRAS+=(--es sheet "$2"); shift 2 ;;
    --avd) AVD="$2"; shift 2 ;;
    --wait) WAIT="$2"; shift 2 ;;
    --headless) HEADLESS=true; shift ;;
    -h|--help) sed -n '2,11p' "$0"; exit 0 ;;
    *) echo "Unknown option: $1" >&2; exit 1 ;;
  esac
done

step() { printf '\033[1m%s\033[0m\n' "$*"; }

if ! "$ADB" devices | grep -q "device$"; then
  step "Booting $AVD"
  flags=(-avd "$AVD" -no-audio -no-boot-anim -cores 4 -memory 4096)
  $HEADLESS && flags+=(-no-window)
  nohup "$EMULATOR" "${flags[@]}" > /tmp/parchment-emulator.log 2>&1 &
  "$ADB" wait-for-device
fi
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

step "Launching"
"$ADB" shell am start -W -S -n "$PACKAGE/$ACTIVITY" ${EXTRAS[@]+"${EXTRAS[@]}"} > /dev/null

if [[ -n "$SCREENSHOT" ]]; then
  sleep "$WAIT"
  mkdir -p "$(dirname "$SCREENSHOT")"
  "$ADB" exec-out screencap -p > "$SCREENSHOT"
  echo "Saved $SCREENSHOT"
fi
