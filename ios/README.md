# Parchment for iOS

Native SwiftUI app (Swift 6, iOS 26). The web app in `web/src` is the reference for layout and behaviour; this app clones it feature by feature.

## Build and preview

Requires Xcode 26 and [XcodeGen](https://github.com/yonaskolb/XcodeGen) (`brew install xcodegen`). The `.xcodeproj` is generated from `project.yml` and not committed.

```sh
scripts/preview.sh                                   # build, install, launch in the iPhone 17 Pro simulator
scripts/preview.sh --appearance dark --screenshot /tmp/map.png
scripts/preview.sh --route settings --sheet half     # open at a route or sheet height (Debug only)
```

The script regenerates the project only when `project.yml` or the file list changes, builds incrementally into `build/DerivedData`, then installs and launches. Other flags: `--device <name>`, `--wait <seconds>` before a screenshot.

Run the tests with `xcodebuild test -project Parchment.xcodeproj -scheme Parchment -destination 'platform=iOS Simulator,name=iPhone 17 Pro'`, or ⌘U in Xcode.

Debug builds talk to `http://localhost:5000` by default and release builds to `https://api.parchment.app`. Switch servers in Settings → Server.

## Layout

`Parchment/` mirrors `web/src`: organised by module, then by layer, with the same directory names, so a file's web counterpart is easy to find.

| Web (`web/src`) | iOS (`ios/Parchment`) | Notes |
|---|---|---|
| `main.ts`, `App.vue` | `ParchmentApp.swift`, `AppView.swift` | Entry point and shell |
| `router/` | `router/` | `AppRoute` keeps the web's route names; `Router` is the navigation state |
| `views/<module>/` | `views/<module>/` | Screens a route renders |
| `components/<module>/` | `components/<module>/` | SwiftUI views and their small helpers |
| `components/ui/` | `components/ui/` | Design-system primitives, no domain knowledge |
| `stores/` (Pinia) | `stores/` | `@Observable` singletons, persisted with `UserDefaults` |
| `services/<module>/` | `services/<module>/` | I/O and orchestration |
| `lib/<module>/` | `lib/<module>/` | Pure helpers; `lib/api` holds the HTTP client |
| `types/` | `types/` | API and domain types |
| `composables/` | — | No Swift analogue; caller-scoped state is `@State` in the view |

Dependencies point one way: `views → components → stores → services → lib`.

The map engine sits behind `components/map/MapCanvas.swift`. Nothing else imports MapLibre; the rest of the app reaches the map through `MapStore` and its `MapEngine` protocol.

UI chrome uses SF Symbols. POI, category and collection icons will come from the Maki and Lucide sets the web uses, ported as assets so they match across platforms.
