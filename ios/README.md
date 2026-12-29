# Parchment for iOS

Native SwiftUI app (Swift 6, iOS 26). The web app in `web/src` is the reference for layout and behaviour; this app clones it feature by feature.

## Build and preview

Requires Xcode 26, [XcodeGen](https://github.com/yonaskolb/XcodeGen) (`brew install xcodegen`) and Bun. The `.xcodeproj` is generated from `project.yml` and not committed.

The map engine is our MapLibre Native fork, prebuilt: `project.yml` links `../../maplibre-native/dist-parchment/ios/MapLibre.xcframework`, so check the fork out next to this repo and build its `dist-parchment` first. CI downloads a fork release instead; releases go to TestFlight from CI ([release](../docs/native/release.md)). Pre-build steps export the strings (see below) and, in `scripts/bundle-basemap.sh`, runs `bun run export:styles` in `web/` when the export is missing or older than its sources, then copies the styles, the Latin glyph ranges of the fonts they name and the globe relief into the app under `basemap/`.

```sh
scripts/preview.sh                                   # build, install, launch in the iPhone 17 Pro simulator
scripts/preview.sh --appearance dark --screenshot /tmp/map.png
scripts/preview.sh --url /place/node/1               # open any web path (Debug only)
scripts/preview.sh --route passkeys --sheet half     # open a debug route or sheet height (Debug only)
scripts/preview.sh --server http://localhost:5000 --session-token <token> --route passkeys
scripts/preview.sh --camera 35.2271,-80.8431,15 --url /street/0   # open the map at lat,lng,zoom[,bearing,pitch], sheets hidden
scripts/preview.sh --camera 35.2271,-80.8431,16 --pitch-cycle    # animate the pitch 0 → 30 → 0 every 3 seconds (Debug only)
scripts/preview.sh --terrain off                     # launch with 3D terrain off; `cycle` toggles it every 4 seconds (Debug only)
scripts/preview.sh --objects off                     # launch with 3D objects (bridge decks, tunnel cuts) off; `cycle` toggles them (Debug only)
scripts/preview.sh --camera 40.7075,-74.0110,16,30,60 --time 2026-06-15T14:00:00-04:00   # the sun's shadows at that moment; --shadows off|tilted|always, --buildings off (Debug only)
scripts/preview.sh --layers map --expand default:group:cycling   # open the layer selector on a tab with a row expanded; --all-layers, --map-time 2,1140 (Debug only)
```

The script regenerates the project only when `project.yml` or the file list changes, builds incrementally into `build/DerivedData`, then installs and launches. When the engine xcframework's contents change, it first deletes the old `MapLibre.framework` copies and the precompiled module caches, which Xcode would otherwise keep. Other flags: `--device <name>`, `--wait <seconds>` before a screenshot.

`--url` takes any web path, parsed by `lib/router/RouteParser`, and opens it in its container: the content sheet, Settings, full screen, or Not found for anything else. Debug routes: `signin`, `signin-code`, `signin-servers`, `settings`, `appearance`, `passkeys`. `--session-token` signs in for that launch without storing the token; a server that rejects it signs you straight out, so point `--server` at one that isn't running to render signed-in screens.

The Mac app is a Mac Catalyst build of the same target and needs the engine's `maccatalyst` slice (`build-ios.sh --maccatalyst` in the fork). Signing for the Mac isn't set up, so build it ad-hoc and run it from DerivedData; debug builds take the same launch arguments, plus `-window-snapshot name.png` to render the window into the app's temporary directory:

```sh
xcodebuild -project Parchment.xcodeproj -scheme Parchment -destination 'platform=macOS,variant=Mac Catalyst,arch=arm64' \
  -derivedDataPath build/DerivedData-mac CODE_SIGN_IDENTITY=- CODE_SIGN_STYLE=Manual DEVELOPMENT_TEAM= build
```

Pull requests run simulator tests on the standard `macos-26` image. Set the repository variable `IOS_TEST_RUNNER` to `xcode-27` to exercise the release toolchain. The release workflow pins its own runner and Xcode version independently.

Run the unit tests with `xcodebuild test -project Parchment.xcodeproj -scheme Parchment -destination 'platform=iOS Simulator,name=iPhone 17 Pro' -only-testing:ParchmentTests`, or ⌘U in Xcode. SwiftUI menus can't be opened from code, so the account menu screenshot comes from a UI test: add `-only-testing:ParchmentUITests` and set `TEST_RUNNER_SCREENSHOT_PATH=/tmp/light-account-menu.png`.

Debug builds talk to `http://localhost:5000` by default and release builds to `https://api.parchment.app`. Switch servers on the sign-in screen. Each server keeps its own session in the Keychain.

Strings come from the web's `web/src/lib/i18n/*.json`. `Parchment/Localizable.xcstrings` is generated from them by a pre-build step (`scripts/export-strings.sh`), so never edit it by hand; add strings to the web JSON. Strings with arguments or a count go through `t()` ([00b](../docs/native/features/00b-i18n.md)).

## Layout

`Parchment/` mirrors `web/src`: organised by module, then by layer, with the same directory names, so a file's web counterpart is easy to find.

| Web (`web/src`) | iOS (`ios/Parchment`) | Notes |
|---|---|---|
| `main.ts`, `App.vue` | `ParchmentApp.swift`, `AppView.swift` | Entry point and shell |
| `router/` | `router/` | `AppRoute` keeps the web's route names with typed params; `RouteMeta` says which container a route opens in; `routes/` maps routes to views; `Router` is the navigation state |
| `views/<module>/` | `views/<module>/` | Screens a route renders |
| `components/<module>/` | `components/<module>/` | SwiftUI views and their small helpers |
| `components/ui/` | `components/ui/` | Design-system primitives, no domain knowledge |
| `stores/` (Pinia) | `stores/` | `@Observable` singletons. Account data lives in SQLite through GRDB (`services/storage/`, per-account and device databases); device prefs stay in `UserDefaults` |
| `services/<module>/` | `services/<module>/` | I/O and orchestration |
| `lib/<module>/` | `lib/<module>/` | Pure helpers; `lib/api` holds the HTTP client |
| `types/` | `types/` | API and domain types |
| `composables/` | — | No Swift analogue; caller-scoped state is `@State` in the view |

Every map content view opens in `components/sheet/ContentSheet`, a second sheet presented from the dashboard sheet, with its own `NavigationStack` for back. Settings is a sheet presented from the same place. Guidance and Not found cover the map, and hide both sheets.

Dependencies point one way: `views → components → stores → services → lib`.

The map engine sits behind `components/map/MapCanvas.swift`. Nothing else imports MapLibre; the rest of the app reaches the map through `MapStore` and its `MapEngine` protocol.

### Ressel, the experimental engine

The web's engine switcher exists here too: *Choose map engine* in the command palette, for accounts with `map:ressel_engine`. `MapEngineStore` holds the rules, and `MapEngineView` keeps the old map on screen until the new one has drawn. Everything that imports Ressel is in `Parchment/ressel/`.

The engine is private, so `project.yml` leaves that folder out: the app then has no Ressel, offers no choice and runs MapLibre. With a local copy of the library:

```sh
PARCHMENT_RESSEL=/path/to/Ressel.xcframework xcodegen generate --spec ressel.yml
```

Never upload a build made this way.

UI chrome uses SF Symbols. POI, category and collection icons are drawn by `components/ui/ItemIcon` from the web's Maki and Lucide sets (Maki in `Icons.xcassets/maki`, Lucide as a font), generated by `bun scripts/export-native-assets.ts` ([09a](../docs/native/features/09a-item-icons.md)).
