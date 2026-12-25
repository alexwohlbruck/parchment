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
   - **Half** rests just below the Library tiles (`libraryRef` in `DashboardHome.vue`), measured from the content, so the sections below it are hidden. They fade in as the sheet rises to full, and the Library fades in from peek.
   - **Peek** shows the search row with even padding on all four sides. The row stays pinned to the top while the sheet is dragged.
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

The compass and the attribution ("i") are controls like Layers and Locate, and look like them on each platform:

- **iOS:** the compass is a 44 pt glass coin (`CompassControl.swift`). The attribution is MapLibre's info button drawn as a 32 pt glass disc with a 13 pt semibold `info` glyph in the label colour (`AttributionButton.swift`), the iOS form of Android's disc. The engine's info-type button ignores `UIButton.Configuration`, so its image is blanked and a `UIGlassEffect` view holding the glyph sits inside it; tapping still opens the engine's attribution sheet. Tapping the attribution opens About ([29-about](29-about.md)).
- **Android:** both are drawn by the app in Material 3, not MapLibre's bitmaps. The compass is a 40 dp `surfaceContainer` disc at the small FAB's elevation (3 dp), inside a 48 dp touch target, with the needle and cardinal ticks drawn as vectors and the dial leaning back with the pitch. The attribution is a 32 dp `surfaceContainer` circle at the same elevation with a 20 dp `info` glyph in `onSurfaceVariant`, inside a 48 dp touch target, at the bottom start above the sheet; tapping it opens MapLibre's attribution dialog (`AttributionDialogManager`). MapLibre's own attribution view stays hidden. Both follow the theme in light and dark and with Wallpaper colours. Shots: `android-light`/`dark-map-controls` (before: `-before`) and `compare-map-controls-ios-android`. Tapping the attribution opens About ([29-about](29-about.md)).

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
- **Content sheet (iOS):** presented from the dashboard sheet, so the map stays usable behind both up to the sheet's half height (`presentationBackgroundInteraction`). The HIG's [Sheets](https://developer.apple.com/design/human-interface-guidelines/sheets) page advises one sheet at a time, but the dashboard is a nonmodal panel rather than a task, and the same page endorses nonmodal sheets for content that affects the parent view, as Maps does.
- **Sheet scrolling (iOS):** every sheet with detents goes through `sheetDetents` (`components/sheet/SheetDetents.swift`, detents shortest first): lifting a list first raises the sheet one detent (a flick goes to the tallest), and pulling down from the top of the list steps it down one, as in Maps and the web's three snap points. On iOS 27 `.presentationContentInteraction(.resizes)` lets the list scroll first, so `sheetDetents` also hands those drags to the card's `CardScrollGesture`; `SheetScrollTests` checks it. New sheets use it rather than `presentationDetents` directly. The wide layout's floating card (24b) is custom, so it gets the same behaviour from `CardScrollGesture` (`components/shell/nav/`): a pan on the card finds the vertical list under the finger and claims upward drags below full and downward drags at the list's top, and the list's pan (and any strip scrolling inside it) waits for it to fail. Lifting a list always settles at full; pulling down settles by speed, never higher. Content that doesn't scroll drags the card from anywhere, as a sheet's does. A header pinned over a sheet's list (title, search field, tabs) is a `safeAreaBar` with `.scrollEdgeEffectStyle(.hard, for: .top)`, so rows never show through it.
- **Sheet scrolling (Android):** the shared `BottomSheet` (`components/sheet/BottomSheet.kt`) takes nested scroll from its content, so every sheet gets it: scrolling up grows the sheet to its full detent before the list scrolls, and scrolling down from the list's top shrinks it. An upward flick always settles at full, a downward one where its speed carries it. Headers pinned over a sheet's list (title, search field, tabs) draw on the sheet's opaque `surfaceContainerLow`.
- **Header (iOS):** the content sheet holds a `NavigationStack`, so back is the system back button (and edge swipe) and close is the system close button. Titles use `inlineLarge`. HIG: [Sheets](https://developer.apple.com/design/human-interface-guidelines/sheets) says Back moves through a flow and never dismisses, so close is always shown beside it.
- **Library tabs (iOS):** five tabs don't fit a segmented control on a phone, so they are a scrolling row of capsule buttons, like the web's tab strip. Switching tab replaces the view rather than stacking it, so back doesn't step through tabs.
- **Immersive and Not found (iOS):** both cover the map, and hide the dashboard sheet rather than present over it, so nothing slides in behind them. Guidance and Route preview placeholders float a glass card with a close button over the map.
- **Settings account (iOS):** Account is the profile row at the top of Settings, as in iOS Settings; Passkeys and Sign out move onto the Account page.
- **Content sheet (Android):** it's a second standard (non-modal) bottom sheet, so the map stays usable above it at every height ([Bottom sheets](https://github.com/material-components/material-components-android/blob/master/docs/components/BottomSheet.md)). Its pages are a Navigation 3 `NavDisplay`, so back between them is predictive. Back on the last page shrinks the sheet the way Material's predictive back does for sheets, then closes it.
- **Back and close (Android):** a view with a title row (`SheetHeader`, or its own header for Place, Search, Directions and transit lines) draws back and close as standard icon buttons at the end of that row, after the view's own actions, as Google Maps does. The route opts in with `SheetMeta.headerControls`. Views without a title row (friend, device and tracker detail, collections, canvases) keep small tonal buttons floating at the sheet's top end. The system back gesture does the same as the back button. Closing clears the history back to the map, because Android's back would otherwise reopen a view the user just closed.
- **Settings (Android):** a [full-screen dialog](https://github.com/material-components/material-components-android/blob/master/docs/components/Dialog.md). The root page has a close icon and subpages have a back arrow. Back on the root dismisses it.
- **Lookout icon:** Material Symbols has no telescope, so Android uses `radar`.

## Parity decisions (from the first review)

Both apps must follow these.

1. **Settings root mirrors `web/src/lib/settings/settings-index.ts` exactly.**
   - Pages, in order: Account, Behavior, Navigation, Ask, Connections, Appearance, Integrations (needs `INTEGRATIONS_READ_USER`), then the admin pages: System integrations, Users, and Developer in debug builds only.
   - Permission checks are the ones that file uses.
   - Show the "Personal" and "Administration" group headings only when at least one admin page is visible; otherwise it's one unlabelled list. This is `pageGroups` in `useSettingsIndex.ts`.
   - Each row has the web's mobile subtitle: the first few section names, from `subtitleFor`.
   - There are no separate Roles or Permissions rows. The Users page ("Users & Roles") links to Roles and Permissions, as the web's sections do.
   - iOS may show the Account row in the system Settings style, with avatar, name and email, as long as it opens the same Account page.
2. **Sheet opening height.** A content sheet opens at the second of its heights, like the web's `MOBILE_DEFAULT_SNAP_INDEX = 1`:
   - Directions opens at full.
   - The canvas editor opens at 40%.
   - Everything else opens at half.
3. **Offline map areas:** use the default sheet. The web caps only the map padding, which is capped at half everywhere anyway.
4. **Library tabs:** Collections, Routes, Trips, Layers and Canvases, in the web's order (`views/library/Library.vue`). Switching tab replaces the route instead of adding to history.
5. **Sheet header:** close is always shown, and back is added when there is a content view to go back to. This is the web's `SheetActionButtons`.
