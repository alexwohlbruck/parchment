# 00 · App shell

Clones the web's mobile layout from `web/src/App.vue`, `components/shell/nav/MobileNavigation.vue`, `components/sheet/` and `components/dashboard/DashboardHome.vue`.

## Behaviour

- **Map:** full screen, edge to edge. Our MapLibre Native fork drawing the web's own style ([03](03-basemap.md), [04](04-basemap-engine.md)).
- **Map controls:** a compass that shows when the map is rotated or tilted (and for 1.5 s after it comes back), or always or never as Settings › Appearance › Map controls says (`controlSettings.compass`, synced as `app.map.compass`), and a locate button. Both fade out once the sheet rises above peek.
- **Sheet:** always present, can't be dismissed, with three heights:
  - **Peek:** shows only the search row (a 48 field and a 48 avatar) with 12 padding on every side. The padding must look even.
  - **Half:** the map stays usable behind it.
  - **Full**
- **Search focus:** focusing search expands the sheet to full. Dropping the sheet to peek clears focus.
- **Dashboard:** the search row on top, then the Library grid (Collections, Routes, Layers, Canvases), then Recents in its empty state.
- **Colours:** the Parchment palette with the web's default accent (`parchment`) on both platforms. Wallpaper colours (Material You) are an Android-only accent choice, see [09b](09b-accent-colour.md).
- **Account button:** opens the account menu ([01](01-auth.md)), which leads to Settings.
- **Settings:** the web's page tree ([02](02-layout.md), [11](11-settings.md), [11b](11b-settings-sync.md)): Account, Appearance, Behavior, Navigation and the rest, with search.
- **Server:** Production `https://api.parchment.app`, Development (`http://localhost:5000` on iOS, `http://10.0.2.2:5000` on Android) or a custom URL, chosen on the sign-in screen ([01](01-auth.md)).
  - Saved under `parchment-selected-server`.
  - The default is Development in debug builds and Production in release builds.

## Launch screen

The web's launch image: the Parchment mark (`web/public/parchment.svg`, the sails of the app icon) at 112 pt, centred on `#F9F8F6` in light and `SPLASH_BG` (`#1A1A1A`, the icon's edge) in dark. The system shows it, the app holds it until the map has drawn, then fades it out with the mark easing forward to 1.15× over 350 ms. Nothing is shown between the launch screen and the map: no blank window and no empty map frame.

- **Held until:** the map's first frame after its style loads that is fully rendered, or 1 s after the first styled frame if tiles are still loading, so a slow network never holds launch. 8 s at most if the map never draws.
- **No map:** sign-in, onboarding and the debug galleries let it go as soon as they show.
- **Reduce Motion:** iOS fades in 200 ms without the scale; Android removes it at once when animations are off.

### As built

- **iOS:** `UILaunchScreen` in `project.yml` names the `LaunchBackground` colour (light and dark) and the `LaunchMark` SVG at its 112 pt size. `components/shell/LaunchCover` puts the same colour and mark in a window above the app and its sheets when the scene connects, which matches the launch screen to the pixel. Its colour is resolved from the system's appearance, since the app's own theme may differ. The map's frame callback (`mapViewDidFinishRenderingFrame`) and `AppView` (no map) lift it.
- **Android:** `core-splashscreen` with `Theme.Parchment.Starting` (`launch_background` per night mode, `launch_mark` drawn 112 dp in the 288 dp icon canvas, no icon background). `components/shell/LaunchSplash` installs it before `super.onCreate` on a fresh start only (a recreated activity has no splash, so nothing is held), keeps it with `setKeepOnScreenCondition`, and animates the handed-over view out. `Theme.Parchment`'s window background is the same colour, so no white shows behind Compose's first frame. The map's frame listener in `MapCanvas` and `App` (sign-in, onboarding) let it go.
- **Shortcuts:** Android publishes launcher and share shortcuts (23e) on one background thread, in order, because `ShortcutManager` could stall start-up on a loaded device.
- **Debug timing:** both apps log `ParchmentLaunch` milestones in ms since the process started: `style loaded`, `first map frame` and `map fully rendered` on both, `app appeared` and `cover lifted` on iOS, `activity created`, `first styled frame` and `splash released` on Android.


- Search placeholder: "Search nearby"
- Section headings: "Library", "Recents"
- Recents empty state: "Places and searches you open show up here"
- Appearance options: "Match device", "Light", "Dark"
- Server status: "Connected" or "Can't connect"

## Screenshots

`light-peek`, `light-half`, `dark-peek`, `dark-half`, `light-settings`, `dark-settings`, `light-server`, `dark-appearance`

Debug launch arguments `--route <settings|appearance|signin-servers>` and `--sheet <peek|half|full>` drive both apps.

## Platform differences

- **Search field:** iOS uses a capsule field; Android uses the Material 3 search bar.
- **iOS compass:** Maps' 44 pt glass dial: a ring of ticks (longer at the cardinals), a red pointer over north and a bold N (`map.controls.compassNorth`). The face turns by −bearing, and the whole glass disc leans back with the pitch like a coin on the map (capped at 60°), with a coin's side wall on the near side (7 pt at the cap, scaling with sin(pitch) to a hairline flat; a lighter-to-darker gradient with fine reeding), a specular lip along the face's far edge, and a shadow that grows as it leans. Liquid Glass doesn't follow `rotation3DEffect`, so the lean is drawn as a glass ellipse cos(pitch) tall rather than a perspective transform. It fades in and out without scaling: Liquid Glass ignores render transforms, so a scale or offset left the glass smaller than the dial; the edge and shadow sit in a background below the face, whose centre stays put. Tap faces north and flattens, as the web's `resetNorth` eases bearing and pitch to 0; a drag rotates (0.5°/pt across) and tilts (0.5°/pt up), then snaps with `RotationSnap`. Settings › Appearance › Map controls › Compass is a menu (Always, While rotating, Never), as on Android (`light-settings-compass`, `dark-settings-compass`, `light-settings-compass-es`, `light-map-compass-always`, `light-map-compass-never`).
- **Android compass:** Google Maps' 40 dp disc in `surfaceContainerHigh` at elevation level 2, with a slim needle 48% of the disc long and 22% of its length wide. Each half is split down its length into a lit and a shaded side (north #E53935 and #B71C1C, south `onSurfaceVariant` and a darker blend), with a hub dot and four short cardinal ticks in `outlineVariant`. The needle and ticks turn by −bearing. The disc leans back by half the pitch (capped at 30°) and shows a near rim up to 3 dp (`outlineVariant`, `surfaceContainerLowest` in dark). The face lays the needle back by the rest of the pitch. It scales and fades in and out.
- **Settings:** iOS presents it as a sheet over the dashboard; Android opens a full-screen dialog.
- **Sheet shape:** Android uses a full-width standard bottom sheet; iOS uses a floating glass sheet.
- **Compile SDK:** Android compiles against SDK 37.1, which the Material 3 Expressive libraries require. It still targets SDK 36.
