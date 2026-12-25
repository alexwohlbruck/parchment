# 00c · Motion and dynamic colour

Two rules that apply to every screen in both apps. A spec's own *Native design* section may add to them but not weaken them.

## Motion

Navigation should show where the user went and how to get back. A plain crossfade is only for content swapping in place, such as a loading state turning into content. It's never for moving between screens.

### Android ([M3 motion](https://m3.material.io/styles/motion/overview), [transitions](https://m3.material.io/styles/motion/transitions/transition-patterns))

| Situation | Transition |
|---|---|
| Push and pop within a sheet or page stack (Settings pages, Library → collection, See all lists) | **Shared axis X**: slide plus fade forward, reversed on back. Uses `MotionScheme.expressive()` springs |
| Opening a place from a search result, recent, related place or list row | **Container transform**: the row expands into the place sheet's content (`SharedTransitionLayout` + `sharedBounds`), with the title and icon as shared elements |
| Photo thumbnail → full-screen viewer | Shared element on the image, back to the same thumbnail |
| Tabs and segmented content (place tabs, layers sheet tabs, library tabs) | **Shared axis X** between neighbours, or fade-through when they aren't ordered |
| Search field focus → search mode | The M3 search bar's expand animation (`SearchBar` / `ExpandedFullScreenSearchBar`) |
| Sheet height changes, chips appearing, rows inserted or removed | `animateContentSize` and `animateItem()` on lazy list items, with no jumps |
| Back gesture | **Predictive back** everywhere (`PredictiveBackHandler` / Navigation's built-in support), so the outgoing screen tracks the finger. The system back-to-home animation must also work (`enableOnBackInvokedCallback`) |
| Toggles, selection | M3 components' own motion. Don't add custom motion on top |

### iOS ([HIG Motion](https://developer.apple.com/design/human-interface-guidelines/motion))

| Situation | Transition |
|---|---|
| Push and pop within a stack | the `NavigationStack` system push, with the interactive edge swipe kept working |
| Opening a place from a row, recent or related place | `.navigationTransition(.zoom(sourceID:in:))` from the row's icon or row, as Maps and Photos do. Pin selection on the map animates the sheet to its detent |
| Photo thumbnail → viewer | zoom transition from the thumbnail (already specced in 10) |
| Segmented content | the segmented control's own animation, with content changing in place via `.contentTransition` or a matched move |
| Sheet detents, rows inserted or removed, chips | spring animations from the system (`.animation(.smooth)`), list insert and delete animations, `symbolEffect` for state changes on SF Symbols |
| Numbers that change (counts, distances, times) | `.contentTransition(.numericText())` |

### iOS implementation

- **Zoom sources** live in `components/sheet/SheetZoom.swift`. A dashboard row (recent, frequent, search suggestion) marks itself with `sheetZoomSource` and sets `SheetZoom.sourceID`; the content sheet zooms out of it. A row inside the content sheet (search result, related place, collection bookmark, any `PlaceRow`) marks itself with `pushZoomSource` and registers the route it opens with `SheetZoom.push(_:from:)`; the pushed page zooms out of it and back into it on pop. With Reduce Motion both fall back to the system transition.
- **The dashboard collapses as the presentation begins**, alongside the zoom: the content sheet reports `viewWillAppear` once the zoom has taken its source's frame, and the dashboard drops to peek then. Waiting for `viewDidAppear` left both sheets on screen for about a second, because UIKit reports it long after the zoom ends.
- **Photo viewer** zooms from its thumbnail (`zoomTransition`), with the same Reduce Motion fallback.
- **Numbers** (travel times, durations, counts, library tab counts) use `.contentTransition(.numericText())`; **lists** that change under the user (search results, collections, bookmarks, recents) animate inserts and removals with `.smooth`; **symbols** change with `symbolEffect` (Save fills and bounces, the copy check bounces, Refresh turns, Locate fills).
- **Disclosures** grow from the top inside their own row (`disclosureReveal`), clipped, with no edge move.

### Both

- **Respect Reduce Motion:** fall back to fades, using `accessibilityReduceMotion` on iOS and the animator duration scale / `LocalReduceMotion` on Android.
- **Durations follow the platform:** no custom curves except the platform's own springs.
- **Every screen in a spec** names its entry and exit transition in that spec's *Native design* section.

## Dynamic colour (Android)

When the accent is **Wallpaper** (09b), the whole interface must follow the wallpaper scheme. With any accent, every colour must come from the theme.

- **No hard-coded colours in UI code.** Every colour comes from `MaterialTheme.colorScheme` roles: surfaces, containers, `on*`, `outline*`, `primary`/`secondary`/`tertiary` and their containers.
  - **Only exceptions:** data colours, which are category, transit line, layer and palette colours from the web's data, and map content.
  - Grep for `Color(0x`, `Color.White`, `Color.Black` and `.copy(alpha` on literal colours; each must be a role or a documented data colour.
- **Surfaces use the tonal container roles:**
  - sheets: `surfaceContainerLow`
  - cards: `surfaceContainer` or `surfaceContainerHigh`
  - selected rows: `secondaryContainer`
  - chips and buttons: the M3 component defaults
- **Map controls** (layers, locate, compass) use `surfaceContainer` with `onSurface` icons, so they tint with the scheme too.
- **ItemIcon's `primary` theme colour** follows the scheme (09a). Data-coloured item icons keep their data colour.
- **Status and navigation bars** follow the scheme's surface.

Check each screen in light and dark with Wallpaper on, using two wallpapers with clearly different hues; every screenshot must show the scheme change on surfaces, not only on the primary button.

## Acceptance checks

1. **Android:** no screen navigation uses a crossfade. Predictive back previews the previous screen on every stack and on the sheets.
2. **Android:** opening a place from a search result shows a container transform. On iOS, the same action shows a zoom transition.
3. **Reduce Motion:** with it on, both apps use fades only.
4. **Wallpaper colours:** with Wallpaper on and two different wallpapers, every Android surface changes tint. No grey or Parchment-brown literal remains.
5. **Recordings:** a short screen recording per platform of: dashboard → search → result → place → photo → back × 3, and Settings → page → subpage → back.

## Platform differences (Android)

- **Container transform:** the place sheet's header has no category icon, so only the title and the row's bounds are shared. It runs from rows inside the content sheet: search results, related places and collection rows. Recents and suggestions in the dashboard sheet open the place in the other sheet, with its own rise.
- **Place tabs:** the tabs' content lives in the place's lazy list, so the new tab's rows slide in from their side and fade up (shared axis X on enter only).
- **Photo viewer:** an overlay in the main window rather than a dialog, so the photo can fly between thumbnail and viewer. Back shrinks it as the gesture tracks.
- **Sign-in to app:** stays a crossfade, as it swaps the whole root rather than moving between screens.
- **Reduce Motion:** read from the animator duration scale. At 0, Compose already skips animation, so shared axis drops its slide and shared elements are skipped.
- **Literal colours that stay:** map content (the off-screen pin, marker images), brand logo plates (white so logos read), the photo viewer's counter on the black scrim, and status colours (open, closed, connected, stars, the amber warning) from the palette.

## Platform differences (iOS)

- **Sheet Close:** the content sheet has one Close floating over its top trailing corner rather than one in each page's bar, so a push or pop, including the zoom back into a row, never fades it out and re-lays it from the bar's leading edge. Pages with their own trailing bar items end them with an invisible spacer for it, and the place card's title row keeps only Back beside it. The page's own bar items still move with the transition.
