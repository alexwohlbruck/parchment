# 02 · App layout skeleton

Every screen of the app, built as an empty placeholder in the container it will finally live in, so later features only fill in content. It clones:

- `web/src/router/app-route.ts`
- `router/routes/map-routes.ts` and `settings-routes.ts`
- `views/Map.vue` (mobile branch)
- `components/shell/nav/MobileNavigation.vue`
- `components/sheet/`
- `components/dashboard/DashboardHome.vue`

## Containers

A route always opens in the same kind of container.

1. **Dashboard sheet** (exists already): the persistent home sheet with peek, half and full heights.
2. **Content sheet.**
   - **Holds:** every map child route that isn't a dialog or immersive (`isBottomSheetView` in `Map.vue`), for example Place, Search results, Directions, Library, Collection, Lookout, Timeline and Offline maps.
   - **On open:** it slides over the map above the dashboard sheet, and the dashboard drops to peek.
   - **Heights:**
     - default: 125 / half / full, opening at half
     - Directions: 125 / full
     - Canvas editor: 160 / 40% / full, and it can't be swiped away
     - Offline map areas: never cover more than half
   - **Header:**
     - a back button when going back would land on another content view
     - otherwise a close button that returns to the map (`SheetActionButtons`, `handleBack`/`handleHome`)
   - **Dismissing:** swiping it away, where allowed, returns to the map root.
   - **Map padding:** the map's bottom padding follows the sheet's height up to half (`adjust-map-padding`).
3. **Settings dialog.**
   - Opening `/settings` and its children shows Settings modally over everything: full screen on Android, a large sheet on iOS (as today).
   - Its pages, all in `settings-routes.ts`: Account, Behavior, Appearance, Map, Navigation, Ask, Connections, Users → user detail, Roles → role detail, Permissions → permission detail, Integrations, System integrations, and Developer (debug builds only).
   - Each page is a placeholder unless it already exists.
   - Admin pages show only when the user has the permission the web checks.
4. **Immersive.** Guidance (`/navigate`) and Route preview (`/navigate/preview`) take the whole screen, with no sheets and no map controls.
5. **Hidden UI.**
   - Street view (`/street/:id`) shows the map container with every control and sheet hidden.
   - Not found shows the web's NotFound message, with a button back to the map.

## Routes

The `AppRoute` enum on each platform mirrors the web enum exactly: every case, the same raw names. Each route is a type with its typed params; for example `place(type:id:)` and `transitRoute(feedId:routeId:)`. The legacy redirects (`/friends` → `/lookout`, and so on) are also implemented in the URL parser.

**`lib/router` URL parser.** A pure function turns a web path into a route, and a route back into a path. It covers every path in the web route files and is unit-tested against them. It will drive deep links later, and backs a debug `--url <path>` launch argument now, which opens any route.

**Placeholder views:**

- Each has the web view's title: use the same i18n key the web view shows in its header.
- Each shows a quiet "Coming soon" body. Debug builds also show the route's params in small secondary text.
- The view file lives where the web's does: `views/<module>/<Name>`.

## Dashboard

- **Library grid:** the tiles open the library tabs in the content sheet: Collections, Routes, Layers and Canvases. The web's fifth tab, Trips, is reached from Library.
- **Navigation section:**
  - Mobile-only, as on the web. It comes after Library and is titled with the web's `navigation.title`.
  - Tiles: Directions (forest), Ask (teal), Lookout (violet), Timeline (amber), Offline maps (cobalt) and Settings (parchment).
  - Settings opens the dialog; the others open their routes.
  - Ask shows only when the user may use it. For now, always hide it; the Ask feature adds the access check.
- **Recents:** unchanged.

## Map controls

Positions match the web's mobile layout.

- **Top left:** none yet; this is where weather and the battery saver will go. Leave the container.
- **Top right:** compass (exists).
- **Bottom right, stacked:** Layers, then Locate.
  - Layers opens the Library Layers tab in the content sheet, until the Layers feature defines its own picker.
- **Bottom left:** attribution (exists).

## Acceptance checks

1. Every `AppRoute` case can be opened with `--url`, and lands in the container listed above.
2. Opening a content view drops the dashboard to peek. Going back or closing returns to the map with the dashboard as it was.
3. The back button appears only when there is a content view to go back to.
4. Directions offers only its two heights, and the canvas editor can't be swiped away.
5. Settings opens over everything, and its page tree matches the web's; admin pages are hidden without permission.
6. The Guidance and Street view routes show no sheets or controls.
7. The URL parser's unit tests cover every web path, including the redirects and a not-found path.

## Screenshots

`light-dashboard-full`, `light-content-place`, `light-content-directions`, `dark-content-library`, `light-settings-tree`, `light-guidance`, `light-not-found`

Use the `--url` launch argument to open each one: `/place/node/1`, `/directions`, `/library/collections`, `/settings`, `/navigate` and `/nope`.

## Platform differences

- **Content sheet:** iOS presents it as a second native sheet with detents. Android uses its custom three-height sheet over the dashboard sheet.
