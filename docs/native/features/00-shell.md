# 00 · App shell

Clones the web's mobile layout from `web/src/App.vue`, `components/shell/nav/MobileNavigation.vue`, `components/sheet/` and `components/dashboard/DashboardHome.vue`.

## Behaviour

- **Map:** full screen, edge to edge. Stock MapLibre with the demo style until the basemap feature lands.
- **Map controls:** a compass that shows only when the map is rotated, and a locate button. Both fade out once the sheet rises above peek.
- **Sheet:** always present, can't be dismissed, with three heights:
  - **Peek:** shows only the search row (a 48 field and a 48 avatar) with 12 padding on every side. The padding must look even.
  - **Half:** the map stays usable behind it.
  - **Full**
- **Search focus:** focusing search expands the sheet to full. Dropping the sheet to peek clears focus.
- **Dashboard:** the search row on top, then the Library grid (Collections, Routes, Layers, Canvases), then Recents in its empty state.
- **Colours:** the Parchment palette with the web's default accent (`parchment`) on both platforms. Android does not use wallpaper colours (Material You); the appearance settings can offer them later as an accent choice.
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
- **Settings:** iOS presents it as a sheet over the dashboard; Android pushes a full screen.
- **Sheet shape:** Android uses a full-width standard bottom sheet; iOS uses a floating glass sheet.
- **Compile SDK:** Android compiles against SDK 37.1, which the Material 3 Expressive libraries require. It still targets SDK 36.
