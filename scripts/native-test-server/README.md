# Native test server

A stand-in Parchment API for screenshots and tests of the iOS, Mac, Android and watch apps when the Docker dev stack isn't running. Use it instead of writing a throwaway server.

```sh
bun scripts/native-test-server/index.ts --port 8790          # --offline: no upstream requests at all
bun scripts/native-test-server/index.ts --revoke social:read  # hold every permission but these, e.g. to see a locked feature
bun scripts/native-test-server/index.ts --multimodal          # transit and driving plans that change mode (below)
```

It always answers as **Ferdinand Magellan** (`magellan@parchment.test`), a premium subscriber holding every permission in `server/src/constants/permissions.ts` and every role, admin included, so no screen shows an upsell. Any bearer token signs in; the default is `native-test-session`.

## Launching the apps

Every app needs the server, the session token and the **fixture seed**, which opens what the server seals end to end (recents, saved trips, devices, friends' locations and the Timeline's tracker credentials):

```
seed  7061726368656e742d6e61746976652d746573742d7365727665722d73656564
```

| App | Launch with |
|---|---|
| iOS Simulator | `xcrun simctl launch <udid> app.parchment -parchment-selected-server http://localhost:8790 -session-token native-test-session -fixture-seed <seed> -url /library` (or `ios/scripts/preview.sh --server … --session-token …`, then add the seed) |
| Mac Catalyst | `open -g -n -a ios/build/DerivedData-mac/Build/Products/Debug-maccatalyst/Parchment.app --args` with the same arguments; capture with `screencapture -l <window id>` and quit it afterwards |
| Android emulator | `adb shell am start -n app.parchment.debug/app.parchment.MainActivity --es server http://10.0.2.2:8790 --es session-token native-test-session --es fixture-seed <seed> --es url /library` |
| Apple Watch | The phone app hands the watch its server and session. Its map reads the manifest at `/tiles/raster/manifest`; on a 31i build, `-watch-tile-manifest http://localhost:8790/tiles/raster/manifest` points at it directly |
| Wear OS | `--es server http://10.0.2.2:8790` on a debug build: sign in with *Use email* (any address and code) or *Use a code*, with no phone. `--es tile-server http://10.0.2.2:8790` for the map |

`-url` takes any web path: `/library`, `/timeline`, `/lookout`, `/ask?q=…`, `/place/way/174231925`, `/directions?wp=35.2516592,-80.8079316,Home&wp=35.229578,-80.840986,Discovery Place Science&mode=transit`. Open a screen with `-url` at launch: the app asks to confirm a `parchment://` link opened into a running app, and the simulator can't tap it.

### Booting an Android emulator

`avdmanager` (cmdline-tools 19.0) can't parse the `36.1` API level and writes `target=android-0` into the AVD's `.ini`. The emulator then sees API 0, prints `hvf is not enabled on this aarch64 host`, and falls back to single-core software emulation that never finishes booting. HVF itself is fine, sandboxed or not. Fix the target before the first boot:

```sh
SDK=~/Library/Android/sdk; ADB=$SDK/platform-tools/adb
NAME=<task>-pixel; PORT=5760   # your own AVD; an even port ≥ 5760 that `adb devices` doesn't list
echo no | $SDK/cmdline-tools/latest/bin/avdmanager create avd -n $NAME -k "system-images;android-36.1;google_apis;arm64-v8a" -d pixel_8
sed -i '' 's/^target=.*/target=android-36/' ~/.android/avd/$NAME.ini
(cd ~ && nohup $SDK/emulator/emulator -avd $NAME -port $PORT -no-window -no-snapshot -no-audio -no-boot-anim \
  -gpu swiftshader_indirect -crash-report-mode never > /tmp/$NAME-emu.log 2>&1 &)
export ANDROID_SERIAL=emulator-$PORT
$ADB wait-for-device; $ADB emu avd name | head -1   # must print $NAME before any other adb command
until [ "$($ADB shell getprop sys.boot_completed | tr -d '\r')" = 1 ]; do sleep 3; done
```

It boots in under a minute, even under heavy load. If the log contains `hvf is not enabled`, kill only your emulator, fix `target=` and boot again; waiting won't help. When done: `$ADB emu kill`, then `avdmanager delete avd -n $NAME`.

## What it serves

Everything is in Charlotte: home in NoDa, work at Discovery Place Science uptown.

| Area | Routes | Data |
|---|---|---|
| Account | `/auth/sessions/current`, `…/permissions`, `/auth/sessions` (a watch among them), email sign-in (`POST /auth/verify`, then `POST /auth/sessions` with any code), watch device codes (`TST7PQ`, approved on the first poll), `/auth/passkeys`, `/users/me/identity`, `/users/roles`, `/users/permissions` | All permissions, premium, admin; name, handle and avatar |
| Library | `/library/collections` (+ `/:id`, `/shared-with-me`), `/library/bookmarks` (+ `/frequents`), `/library/routes`, `/library/trips`, `/library/canvases`, `/library/layers/*` | 3 collections, a private one (*Date night*, its name and places sealed under the fixture seed) and one Maya shares (*Lunch near uptown*, sealed to this account as she would send it), Home and Work, a saved route for each mode a route takes (walk, ride, drive), a sealed trip for each mode (transit, drive, walk, ride), a canvas; default layers from the server's own templates |
| Recents | `/users/me/blobs/recent-places`, `/users/me/blobs/search-history` | Sealed to the fixture seed |
| Places | `/places/details`, `/places/widgets/related_places`, `/search`, `POST /search/category`, `/search/along-route/categories` | Recorded from production, with hours and photos; details answer by id or by name, other places come from production, and `fields=watch` trims either as the server does; "Located in" drops time zones; `autocomplete=true` answers in the slim autocomplete shape, as the server does. Category search answers with the recorded places of that preset (a `group/…` id matches its kind or cuisine), nearest the viewport first, so coffee has results and most other categories come back empty. `group/trails` answers with a trailhead and two hiking routes near NoDa, the routes carrying `trail { value: { length, ascent } }` as the server adds it (`ascent` null when the route doesn't say). Along-route categories are the server's own list, in English |
| Directions | `POST /directions` (by `selectedMode`), `/directions/estimates`, `/directions/reroute`, `/directions/alternatives` | Recorded plans for every mode, transit with lines; times moved to leave in a few minutes. With `--multimodal`, transit offers a ride with a transfer (the 11, then the 16 across the street five minutes later), the recorded park and ride and a bike to the bus, and driving starts with a walk to the car and ends with a walk from a car park; all are cut from the recordings (`fixtures/multimodal.ts`). A reroute walks, rides or drives straight to the segment's end. Alternatives come from production. `GET /transit/departures` at a stop of the transit plan last served answers its booked run live and 2 minutes late, with timetabled runs around it; other stops go upstream. With `elevation: true`, each trip gains the server's `elevationProfile` (heights from two made-up hills over NoDa where the recording has none) |
| Lookout | `/friends`, `/friends/invitations`, `/location/e2ee/*`, `/devices`, `/vehicles` | The apps' `FriendsFixture` people and `DevicesFixture` devices, sealed as the real senders would |
| Timeline | `/location-history`, `/location-history/place`, `/integrations/configured` | Monday to Friday: a bakery, a streetcar ride, the museum, lunch. Saturday: a night on Rogers Avenue in Brooklyn, then a flight home from LaGuardia. Sunday: a subway ride uptown to the museum and a bike ride home. Dawarich credentials sealed for the app |
| Offline areas | `/offline/places`, `/offline/timetable`, `/offline/streets`, `POST /offline/corridor` | Small packages for any `bbox`, so a saved area finishes downloading with search and directions: the recorded places and 4 LYNX Blue Line stations inside the box, the Blue Line both ways every 10 minutes from 5 am to midnight for `days` days (14 by default) from today, and one walking and cycling street from Amélie's in NoDa past each station to Discovery Place. A malformed `bbox` or `days` answers 422, as the server does. `POST /offline/corridor` answers any route with the same driving graph (`fixtures/corridor.ts`): North Davidson Street straight from NoDa towards uptown (35 mph), a one-way turn onto East 35th Street that Yadkin Avenue (two-way) brings back to Davidson at East 32nd Street, and no left turn from Davidson onto East 34th Street; fewer than 2 points or a radius out of range answers 422 |
| Ask | `/ask/access`, `POST /ask` | An allowance, and a streamed answer citing recorded places |
| Realtime | `/realtime` | A socket that opens and stays quiet |
| Watch | `/tiles/raster/manifest`, `/tiles/raster/…/{z}/{x}/{y}.png` | `watch-test-tiles.py`'s numbered grid tiles, drawn locally. The 31n variants (`outdoors-light`, `outdoors-dark` and their `-ft` copies) draw the same numbers over shaded relief and contours of the two NoDa hills, at the real map's interval for the zoom (50, 20 or 10 m; 100, 50 or 25 ft), with `m` or `ft` under the numbers; with `--raster <parchment-render url>`, the real map from that renderer (for production, tunnel to it: `ssh -L 5002:<container ip>:5002 root@<host>`) |

| Photorealistic 3D | `/proxy/google/3dtiles/*`, `/__test/photorealistic` | The MapLibre fork's Charlotte fixture (`assets/3dtiles/charlotte`), or Google's tiles with `--google-key-file`. See below |

**Writes** (`POST`, `PUT`, `PATCH`, `DELETE`) never leave the machine: they answer with plausible success and change nothing, except location sharing: starting or stopping a share (`/location/e2ee/config`) and *Let me know when friends check my location* (`PUT /location/e2ee/settings`) hold until the server restarts, so the background sharing service can be seen running. `--writes <file>` appends each one, with its body, to that file as a JSON line, to check what an app sent. Reads the server takes as a `POST` (directions, estimates, category search) have fixtures; any other `POST` gets the same local success, never an upstream request.

**Upstream.** A `GET` no fixture claims goes to production (`https://api.parchment.app`) only for public data: map tiles, styles, glyphs and sprites under `/proxy/`, plus places, search, transit, geocoding and weather. The app's token and cookies are never forwarded. Other reads answer 404 and are logged as `UNHANDLED`; add a fixture when a screen needs one. Map styles themselves are bundled in the apps.

## Photorealistic 3D

`/proxy/google/3dtiles/*` answers like the server's Google 3D Tiles proxy: a bearer token is required (401 without), and 403 once the permission is revoked.

- **Without a key** it serves the fork's 400 m Charlotte fixture (uptown, `35.2271,-80.8431`) in Google's shape: children named by absolute `/v1/3dtiles/datasets/charlotte/files/…` paths, `session` only on the root's links, and 400 for a child without it. So the apps run the same URL rewriting and session carry as with Google. Files carry an `ETag` and answer `If-None-Match` with 304.
- **With a key**, `--google-key-file <path>` proxies Google's tiles with the key swapped in. Each root tileset starts a billed session, so at most `--google-root-limit` (default 3) are fetched per run; later ones answer 429. The key is never printed.
- **Switches**, while an app runs: `POST /__test/photorealistic` with `{"status": 403|429|501|200}` to answer every tile with that status, `{"permission": false}` to drop `premium:photorealistic_3d` from `/auth/sessions/current/permissions` (and answer 403), `{"reset": true}` to zero the request count. `GET` reports the mode and counts.

```sh
# Aerial over uptown with the mesh on top of the stack
xcrun simctl launch <udid> app.parchment -parchment-selected-server http://localhost:8790 -session-token native-test-session \
  -camera 35.2271,-80.8431,16.5,30,60 -map-basemap satellite -map-satellite-imagery '("default:imagery-google-3d","default:imagery-usgs-naip")'
adb shell am start -n app.parchment.debug/app.parchment.MainActivity --es server http://10.0.2.2:8790 --es session-token native-test-session \
  --es camera 35.2271,-80.8431,16.5,30,60 --es basemap satellite --es imagery default:imagery-google-3d,default:imagery-usgs-naip
```

### Live check against Google

Once a key exists at `~/.config/parchment/google-maps-api-key` (Map Tiles API enabled), this loads one root and a few files through the proxy, spending 1 of the project's 33 root sessions a day:

```sh
bun scripts/native-test-server/index.ts --port 8797 --google-key-file ~/.config/parchment/google-maps-api-key --google-root-limit 1 &
bun scripts/native-test-server/google-3d-check.ts http://localhost:8797
```

## Changing it

- Fixtures live in `fixtures/`, routes in `modules/`. Each is typed against `server/src/types` and the web's crypto in `web/src/lib/identity`, and `server.test.ts` checks the responses against the server's TypeBox schemas.
- `bun scripts/native-test-server/record.ts` refreshes `recorded/` from production's signed-out endpoints.
- Check: `bun test scripts/native-test-server` and `server/node_modules/.bin/tsc -p scripts/native-test-server/tsconfig.json`. Both need `bun install` in `server/` and `web/`.

## When to use the real stack instead

When Docker is up, test against the real server: run `bun run dev:sign-in` in `server/` for an admin session token and launch with `-parchment-selected-server http://localhost:5000 -session-token <token>`. Use the real stack for anything that writes, syncs between devices, or depends on server behaviour rather than response shapes. Never start the stack only to take screenshots.
