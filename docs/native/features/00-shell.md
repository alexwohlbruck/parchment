# 00 · App shell

Clones the web's mobile layout from `web/src/App.vue`, `components/shell/nav/MobileNavigation.vue`, `components/sheet/` and `components/dashboard/DashboardHome.vue`.

## Behaviour

- **Map:** full screen, edge to edge. Stock MapLibre with the demo style until the basemap feature lands.
- **Map controls:** a compass that shows when the map is rotated or tilted (and for 1.5 s after it comes back), or always or never as Settings › Appearance › Map controls says (`controlSettings.compass`, synced as `app.map.compass`), and a locate button. Both fade out once the sheet rises above peek.
- **Sheet:** always present, can't be dismissed, with three heights:
  - **Peek:** shows only the search row (a 48 field and a 48 avatar) with 12 padding on every side. The padding must look even.
  - **Half:** the map stays usable behind it.
  - **Full**
- **Search focus:** focusing search expands the sheet to full. Dropping the sheet to peek clears focus.
- **Dashboard:** the search row on top, then the Library grid (Collections, Routes, Layers, Canvases), then Recents in its empty state.
- **Colours:** the Parchment palette with the web's default accent (`parchment`) on both platforms. Wallpaper colours (Material You) are an Android-only accent choice, see [09b](09b-accent-colour.md).
- **Account button:** opens Settings.
- **Settings:** has two sections:
  - **Appearance:** Match device, Light or Dark, saved between launches.
  - **Server:** Production `https://api.parchment.app`, Development (`http://localhost:5000` on iOS, `http://10.0.2.2:5000` on Android) or a custom URL.
    - Saved under `parchment-selected-server`.
    - The default is Development in debug builds and Production in release builds.
    - If the user is still on the old default when the build's default changes, they move to the new one.
    - Shows whether the server responds to `GET /`.

## Copy

- Search placeholder: "Search nearby"
- Section headings: "Library", "Recents"
- Recents empty state: "Places and searches you open show up here"
- Appearance options: "Match device", "Light", "Dark"
- Server status: "Connected" or "Can't connect"

## Screenshots

`light-peek`, `light-half`, `dark-peek`, `dark-half`, `light-settings`, `dark-settings`, `light-server`, `dark-appearance`

Debug launch arguments `--route <settings|appearance|server>` and `--sheet <peek|half|full>` drive both apps.

## Platform differences

- **Search field:** iOS uses a capsule field; Android uses the Material 3 search bar.
- **iOS compass:** Maps' 44 pt glass dial: a ring of ticks (longer at the cardinals), a red pointer over north and a bold N (`map.controls.compassNorth`). The face turns by −bearing, and the whole glass disc leans back with the pitch like a coin on the map (capped at 60°), with a coin's side wall on the near side (7 pt at the cap, scaling with sin(pitch) to a hairline flat; a lighter-to-darker gradient with fine reeding), a specular lip along the face's far edge, and a shadow that grows as it leans. Liquid Glass doesn't follow `rotation3DEffect`, so the lean is drawn as a glass ellipse cos(pitch) tall rather than a perspective transform. It fades in and out without scaling: Liquid Glass ignores render transforms, so a scale or offset left the glass smaller than the dial; the edge and shadow sit in a background below the face, whose centre stays put. Tap faces north and flattens, as the web's `resetNorth` eases bearing and pitch to 0; a drag rotates (0.5°/pt across) and tilts (0.5°/pt up), then snaps with `RotationSnap`. Settings › Appearance › Map controls › Compass is a menu (Always, While rotating, Never), as on Android (`light-settings-compass`, `dark-settings-compass`, `light-settings-compass-es`, `light-map-compass-always`, `light-map-compass-never` in `/tmp/ios-main/shots/next/`). Before and after: `/tmp/ios-main/shots/compass/`.
- **Android compass:** Google Maps' 40 dp disc in `surfaceContainerHigh` at elevation level 2, with a slim needle 48% of the disc long and 22% of its length wide. Each half is split down its length into a lit and a shaded side (north #E53935 and #B71C1C, south `onSurfaceVariant` and a darker blend), with a hub dot and four short cardinal ticks in `outlineVariant`. The needle and ticks turn by −bearing. The disc leans back by half the pitch (capped at 30°) and shows a near rim up to 3 dp (`outlineVariant`, `surfaceContainerLowest` in dark). The face lays the needle back by the rest of the pitch. It scales and fades in and out. Before and after: `/tmp/pa2/shots/compass/before-after.png`.
- **Settings:** iOS presents it as a sheet over the dashboard; Android pushes a full screen.
- **Sheet shape:** Android uses a full-width standard bottom sheet; iOS uses a floating glass sheet.
- **Compile SDK:** Android compiles against SDK 37.1, which the Material 3 Expressive libraries require. It still targets SDK 36.
