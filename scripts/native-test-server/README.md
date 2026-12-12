# Native test server

A stand-in Parchment API for screenshots and tests of the iOS, Mac, Android and watch apps when the Docker dev stack isn't running. Use it instead of writing a throwaway server.

```sh
bun scripts/native-test-server/index.ts --port 8790          # --offline: no upstream requests at all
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

## What it serves

Everything is in Charlotte: home in NoDa, work at Discovery Place Science uptown.

| Area | Routes | Data |
|---|---|---|
| Account | `/auth/sessions/current`, `…/permissions`, `/auth/sessions` (a watch among them), email sign-in (`POST /auth/verify`, then `POST /auth/sessions` with any code), watch device codes (`TST7PQ`, approved on the first poll), `/auth/passkeys`, `/users/me/identity`, `/users/roles`, `/users/permissions` | All permissions, premium, admin; name, handle and avatar |
| Library | `/library/collections` (+ `/:id`), `/library/bookmarks` (+ `/frequents`), `/library/routes`, `/library/trips`, `/library/canvases`, `/library/layers/*` | 3 collections, Home and Work, 2 routes, 2 sealed trips, a canvas; default layers from the server's own templates |
| Recents | `/users/me/blobs/recent-places`, `/users/me/blobs/search-history` | Sealed to the fixture seed |
| Places | `/places/details`, `/places/widgets/related_places`, `/search` | Recorded from production, with hours and photos; "Located in" drops time zones; `autocomplete=true` answers in the slim autocomplete shape, as the server does |
| Directions | `POST /directions` (by `selectedMode`), `/directions/estimates` | Recorded plans for every mode, transit with lines; times moved to leave in a few minutes |
| Lookout | `/friends`, `/friends/invitations`, `/location/e2ee/*`, `/devices`, `/vehicles` | The apps' `FriendsFixture` people and `DevicesFixture` devices, sealed as the real senders would |
| Timeline | `/location-history`, `/location-history/place`, `/integrations/configured` | Every day but Sunday: a bakery, a streetcar ride, the museum, lunch; Dawarich credentials sealed for the app |
| Ask | `/ask/access`, `POST /ask` | An allowance, and a streamed answer citing recorded places |
| Realtime | `/realtime` | A socket that opens and stays quiet |
| Watch | `/tiles/raster/manifest`, `/tiles/raster/…/{z}/{x}/{y}.png` | `watch-test-tiles.py`'s numbered grid tiles, drawn locally |

**Writes** (`POST`, `PUT`, `PATCH`, `DELETE`) never leave the machine: they answer with plausible success and change nothing.

**Upstream.** A `GET` no fixture claims goes to production (`https://api.parchment.app`) only for public data: map tiles, styles, glyphs and sprites under `/proxy/`, plus places, search, transit, geocoding, weather and offline packages. The app's token and cookies are never forwarded. Other reads answer 404 and are logged as `UNHANDLED`; add a fixture when a screen needs one. Map styles themselves are bundled in the apps.

## Changing it

- Fixtures live in `fixtures/`, routes in `modules/`. Each is typed against `server/src/types` and the web's crypto in `web/src/lib/identity`, and `server.test.ts` checks the responses against the server's TypeBox schemas.
- `bun scripts/native-test-server/record.ts` refreshes `recorded/` from production's signed-out endpoints.
- Check: `bun test scripts/native-test-server` and `server/node_modules/.bin/tsc -p scripts/native-test-server/tsconfig.json`. Both need `bun install` in `server/` and `web/`.

## When to use the real stack instead

When Docker is up, test against the real server: run `bun run dev:sign-in` in `server/` for an admin session token and launch with `-parchment-selected-server http://localhost:5000 -session-token <token>`. Use the real stack for anything that writes, syncs between devices, or depends on server behaviour rather than response shapes. Never start the stack only to take screenshots.
