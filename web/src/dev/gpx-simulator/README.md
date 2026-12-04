# GPX Simulator (dev only)

Replays a recorded GPX track as if it were live GPS. Used for testing
location-aware features (friend-locations, navigation, etc.) without
having to physically move.

## How it works

This module installs a transparent override over `navigator.geolocation`.
The rest of the app (VueUse `useGeolocation`, broadcast composable,
anything else) keeps using the standard W3C API and gets either real GPS
or simulated points depending on whether the simulator is currently
playing.

When the simulator is **stopped**, all geolocation calls pass through
to real GPS. When it's **playing**, calls receive coordinates derived
from the loaded GPX track at the current playback position.

## How to use

1. Run the dev server (`bun run dev` in `web/`).
2. Open Settings → Developer (only appears in dev builds).
3. Pick or drop a `.gpx` file. The track loads.
4. Hit Play. The rest of the app sees simulated GPS.

## Simulating a route

During navigation, the dev tools under the guidance panel can drive the
route being navigated instead of a recorded file. `route-drive.ts` builds a
plausible trip from the route (speed limits, slowing for curves, stops at
some turns, a pause at each mode change), and `fix-model.ts` turns it into
what a phone would report: 1 Hz fixes with correlated position error,
wandering accuracy, latency, dropouts and the odd bad fix. Pass a fix model
to `simulatorStore.load()` to get that cadence for a GPX file too.

## How to record a GPX

Any tracker that produces standard GPX with `<trkpt>` elements works:

- **OsmAnd** (free, iOS/Android) — best raw GPS recorder
- **Strava** — records workouts, export as GPX from web
- **GPS Logger** (Android, free)
- **Gaia GPS**

Drop the exported `.gpx` into the panel.

## How to remove this feature

The module's I/O (parser, store, geolocation override) is fully
decoupled from app logic. The settings page that surfaces it is the
only coupling point. To remove the feature entirely:

1. Delete this directory: `web/src/dev/gpx-simulator/`
2. Delete `web/src/views/settings/pages/DeveloperPage.vue`
3. Remove the `'developer'` entry from `web/src/lib/settings/settings-index.ts`
4. Remove the `DEVELOPER` route + import in `web/src/router/index.ts`
5. Remove the conditional install in `web/src/main.ts` (search for
   `'@/dev/gpx-simulator'`).
6. (optional) remove `settings.developer.*` keys from `web/src/lib/i18n/en-US.json`.

## Files

- `gpx-parser.ts` — pure-function parser that extracts `<trkpt>` elements
  and synthesizes per-point speed + heading from successive samples.
- `gpx-simulator.ts` — playback state (load / play / pause / seek /
  rate / loop) with a tiny pub-sub. No Vue, no Pinia.
- `geolocation-override.ts` — installs the `navigator.geolocation`
  proxy. Forwards real GPS through when the simulator is stopped.
- `route-drive.ts` — synthesizes a timed track along a navigation route.
- `fix-model.ts` — realistic GPS noise and cadence over ground truth.
- `index.ts` — `install()` entry point and re-exports the store +
  parser for the settings page UI.
