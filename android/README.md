# Parchment for Android

Native Kotlin + Jetpack Compose app (minSdk 31, Material 3 Expressive). The web app in `web/src` is the reference for layout and behaviour, and the iOS app in `ios/` ships the same features; this app clones them feature by feature.

## Build and preview

Requires Android Studio (its bundled JDK is used automatically) and the `Medium_Phone_API_35` emulator. Gradle comes from the wrapper.

```sh
scripts/preview.sh                                   # build, install, launch; boots the emulator if none is running
scripts/preview.sh --appearance dark --screenshot /tmp/map.png
scripts/preview.sh --url /place/node/1               # open any web path (debug only)
scripts/preview.sh --route settings --sheet half     # open at a named state or sheet height (debug only)
scripts/preview.sh --signed-out --route signin-code  # clear the app's data, then open the code step
scripts/preview.sh --session-token <token> --route passkeys  # preview signed-in screens without signing in
scripts/preview.sh --camera 35.2271,-80.8431,15 --url /street/0  # open the map at a camera, with the sheets hidden
scripts/preview.sh --camera 35.2271,-80.8431,16 --pitch-cycle    # animate the pitch 0 → 30 → 0 every 3 seconds (debug only)
scripts/preview.sh --camera 36.1,-81.81,13,0,60 --terrain cycle  # turn 3D terrain off and on every 4 seconds; `off` opens without it (debug only)
```

`--server <url>` selects a server, and is the one `--session-token` signs in to. Other flags: `--headless` boots the emulator without a window, `--avd <name>` picks another emulator, `--wait <seconds>` before a screenshot. `--url`, `--route`, `--sheet`, `--session-token`, `--server`, `--camera`, `--pitch-cycle` and `--terrain` are passed as intent extras (`--es url /directions`), so `adb shell am start` takes them too. `--url` takes any path the web app has, parsed by `lib/router/RoutePath`; an unknown one opens Not found. `--route` takes `settings`, `appearance`, `passkeys`, `signin-code`, `signin-servers` and `account-menu`.

Run the tests with `./gradlew :app:testDebugUnitTest`.

Debug builds talk to `http://10.0.2.2:5000` (the emulator's alias for the host's `localhost`) and release builds to `https://api.parchment.app`. Switch or add servers from the sign-in screen's server field. Cleartext HTTP is allowed only for `10.0.2.2` and `localhost`.

## Sign-in

Every screen needs a session, so `App` shows the sign-in screen in place of the shell until there is one. The session token is sent as `Authorization: Bearer`, stored per server URL and encrypted with an Android Keystore key (`lib/platform/DeviceStore`), so one server's token never reaches another. A 401 on a request that carried a session ends that server's session.

Passkeys use Credential Manager and only work against the production server, `https://api.parchment.app`. Its relying party is `map.parchment.app` (the server's `rpID` is its `CLIENT_ORIGIN` hostname), whose `/.well-known/assetlinks.json` lists this app's package (`app.parchment`, and `app.parchment.debug` for debug builds) and signing certificate.

## Layout

`app/src/main/java/app/parchment/` mirrors `web/src`: organised by module, then by layer, with the same directory names as packages, so a file's web counterpart is easy to find.

| Web (`web/src`) | Android (`app.parchment`) | Notes |
|---|---|---|
| `main.ts`, `App.vue` | `MainActivity`, `App.kt`, `AppContainer` | Entry point, shell, and the small dependency container |
| `router/` | `router/` | `AppRoute` mirrors the web's route names; `Route` adds each one's typed params; `AppNavigator` holds the history and `AppRouterView` shows each route in its container |
| `views/<module>/` | `views/<module>/` | Screens a route renders |
| `components/<module>/` | `components/<module>/` | Composables and their small helpers |
| `components/ui/` | `components/ui/` | Design-system primitives, no domain knowledge |
| `styles/` | `styles/` | The Material theme, seeded from the web's `parchment` tokens |
| `stores/` (Pinia) | `stores/` | App-scoped singletons exposing `StateFlow`. Account data lives in Room (`services/storage/`, per-account and device databases); device prefs stay in DataStore (`PreferenceStorage`) |
| `services/<module>/` | `services/<module>/` | I/O and orchestration |
| `lib/<module>/` | `lib/<module>/` | Pure helpers; `lib/api` holds the HTTP client |
| `types/` | `types/` | API and domain types |
| `composables/` | — | Caller-scoped state is `remember` in the composable |

Dependencies point one way: `views → components → stores → services → lib`.

## Containers

Every route opens in the container the web's mobile layout gives it (`Route.container`):

- **Dashboard sheet:** the map root's persistent sheet.
- **Content sheet:** every other map route, stacked above the dashboard in `ContentSheet`, which drops the dashboard to its peek while open and restores it on close. Its pages are a Navigation 3 `NavDisplay` over the content part of the history, so back between them is predictive; back on the last one shrinks the sheet as Material's predictive back for sheets does, then closes it. The map stays interactive above it.
- **Settings dialog:** `/settings` and its pages, as a full-screen dialog with its own `NavDisplay`.
- **Immersive and hidden UI:** Guidance and Route preview, and Street view, clear the sheets and map controls.

## Map

The engine is our fork of MapLibre Native (`org.maplibre.gl:android-sdk-opengl`), from the local Maven repo its `scripts/parchment/build-android.sh` writes to `~/Documents/code/maplibre-native/dist-parchment/android/maven`; pass `-Pparchment.maplibreMaven=<dir>` to use another. CI downloads a fork release instead; releases go to Play from CI ([release](../docs/native/release.md)).

A second engine, Ressel, is private and optional. `-Pparchment.ressel=<file.aar>` compiles its adapter (`app/src/ressel`) into debug and profile builds, where accounts with `map:ressel_engine` can choose it in Behavior settings. Release builds use the stand-in unless both that file and `-Pparchment.resselRelease=true` are supplied. Android Auto and the instrument cluster follow the phone’s resolved choice. Wear OS requires an additional `-Pparchment.resselWear=true` and a matching paired account and server. The manual Native Release workflow builds the phone and Wear OS bundles with `platforms=android` and `ressel=true`. It checks the private download from `RESSEL_ANDROID_URL` against a pinned digest and verifies the bundled arm64 library. Only the internal phone track receives a Ressel upload. Leave upload off for a build check. Keep the AAR and resulting bundles out of public artifacts.

The basemap is the web's own style, exported by `bun run export:styles` in `web/` (see `docs/native/features/03-basemap.md`). The `exportMapStyles` Gradle task reruns it when its inputs change, and `bundleMapStyles` copies the styles, sprites, globe, relief and Latin glyphs into the APK under `assets/web/`, so the first launch works offline. `services/map/BasemapStyleService` loads the variant for the map settings, theme and server, and refreshes it from the web origin's `manifest.json` each time the app comes to the foreground. `LocalWebFileInterceptor`, on the engine's OkHttp client, answers requests for files the device has.

3D terrain is on by default (the `terrain3d` map setting). After each style load, `MapCanvas` adds the raster-dem source and terrain from the exported `controls.json`, through `lib/map/Terrain3d`, which clones the web's `setMap3dTerrain`.

The map engine sits behind `components/map/MapCanvas.kt`. Nothing else imports MapLibre; the rest of the app reaches the map through `MapCanvasState`.

UI chrome uses Material Symbols (Rounded), vendored as vector drawables in `res/drawable/ic_*.xml`. POI, category and collection icons are drawn by `components/ui/ItemIcon` from the web's Maki and Lucide sets (Maki as `res/drawable/maki_*.xml`, Lucide as a font), generated by `bun scripts/export-native-assets.ts` ([09a](../docs/native/features/09a-item-icons.md)).
