# 24 · Adaptive layouts, input and accessibility

This spec covers iPad, Android tablets, foldables, hardware keyboards, mice and trackpads, and every assistive technology. The web already has a desktop layout (a left panel beside the map, plus the map controls) and keyboard shortcuts. The apps clone that behaviour and present it the way Apple Maps on iPad and Google Maps on tablets do.

This is not a native-only feature. The web has the wide layout, the hotkeys and accessible names. The fold postures and the platform assistive APIs are native-only *capabilities*, so they're recorded under *Platform differences* rather than in parity.md's native-only table.

## Phases

| Phase | What it adds | Depends on |
|---|---|---|
| **24a** · Accessibility | Labels, traits and actions for every control. The map's features as accessible elements. Dynamic Type and font scale up to the largest sizes. Reduce Motion, Reduce Transparency, Increase Contrast, Bold Text and contrast checks. Touch targets. Screen-reader announcements during guidance. Switch Control, Voice Control and Voice Access names | nothing. Build it first: it has the most user impact |
| **24b** · Tablet layouts | iPad (regular width) and Android (medium and expanded widths): the phone sheets become one floating card at the bottom-leading corner, as Apple Maps on iPad, with the same peek, half and full heights. Android adds a NavigationRail on expanded. Map controls in the web's desktop positions. Settings as list and detail. Stage Manager, Split View, Slide Over and desktop windowing | 24a's label work, so the new containers ship labelled |
| **24c** · Keyboard and pointer | The web's hotkeys as native shortcuts, listed in iPad's ⌘ overlay and menu bar and in Android's keyboard shortcuts helper. Tab and arrow-key focus with visible focus rings. Hover effects. Right-click menus on rows. Scroll-wheel and trackpad zoom, pan and rotate on the map | 24b (the card and rail are what focus moves through) |
| **24d** · Foldables, small and unusual screens | Hinge-aware layouts, tabletop and book postures, state kept across fold and unfold. Plus every screen that isn't a typical phone or tablet: small phones, Display Zoom and largest display size, narrow split-screen and Slide Over windows, flip-phone cover screens, landscape phones, dual-screen devices. See *24d · Screen matrix* | 24b |
| **24e** · Guidance dash | The web's `GuidanceDashLayout` on iPad and Android tablets, which 14e lists as not built on either platform | 24b's size classes, and 14e/14g |
| **24f** · Command palette | The web's ⌘K palette (`CommandPalette.vue`, `command.service.ts`, `useContextualCommands.ts`): commands, contextual commands, arguments, places, recents, settings search and Ask, on iPad and Android tablets, Chromebooks and desktop windows whenever a hardware keyboard is attached or the window is wide. Hidden on phones | 24c's shortcut table and key handling |
| **24g** · Mac and laptops | Parchment as a real Mac app (Mac Catalyst) and on Android laptops (Googlebook, Chromebook, desktop windowing): windows, menu bar, toolbar, trackpad, keyboard-first, laptop-sized layouts. See *24g · Mac and laptops* | 24b, 24c, 24f |

Each phase is built one platform item at a time and committed separately, iOS and Android in step, as the parity process requires.

## Clones

- **Layout:**
  - `web/src/views/Map.vue` (desktop branch: `LeftSheet`, `mapLeftObstruction`, the four control corners)
  - `components/sheet/LeftSheet.vue` (416 px wide, `md:w-104`)
  - `components/shell/nav/DesktopNavigation.vue` (the nav items, the `s` / `mod+k` / `mod+,` hotkeys, the 240 px rail)
  - `composables/useResponsive.ts` (`isMobileScreen` is width < 768)
- **Map controls:**
  - `components/map/controls/ZoomControl.vue`, `CompassControl.vue`, `LayerControl.vue` and `LocateControl.vue`
  - `stores/map.store.ts` → `getDefaultControlSettings` (zoom and compass `always` above 768 px)
- **Hotkeys:**
  - `composables/useHotkeys.ts` and `stores/command/hotkey.store.ts`
  - `services/command/commands/*-commands.ts` (`/`, `mod+g`, `h`, `t`, `c`, `e`, `p`)
  - `components/place/PlacePanel.vue` (`d`)
  - `App.vue` (`mod+z`, `mod+shift+z`, `mod+y`)
  - `components/command/HotkeysMenu.vue` and `CommandPalette.vue`
- **Guidance dash:** `components/guidance/layouts/GuidanceDashLayout.vue`, and `views/guidance/Guidance.vue` (`isMobileScreen ? Phone : Dash`)
- **Accessible names:** every `aria-label` and `:label` on the web's icon-only buttons
- **Contrast:**
  - `lib/color/contrast.ts` (`contrastRatio`, `relativeLuminance`)
  - `styles/themes.test.ts` (filled-button text at WCAG AA, commit `b5943b1fa`)

## What the apps have today

Measured on `feature/native-apps` at `40a6cee16`.

| | iOS | Android |
|---|---|---|
| Accessibility labels | 69 `accessibilityLabel`, against 131 `Image(systemName:)` | 271 `contentDescription`, of which 133 are `null` (many decorative and correct, some on icon-only buttons) |
| Custom actions | 3 `accessibilityAction` | 2 `customActions` |
| Announcements | none | 4 `liveRegion` |
| Fixed text sizes | 46 `.font(.system(size:))` in 30 files; 24 `.frame(height:)` | 18 literal `fontSize = n.sp` in 9 files; 40 literal `.height(n.dp)` |
| Dynamic Type limits | no `dynamicTypeSize` anywhere; 1 `@ScaledMetric` | none |
| Reduce Motion | 9 views read `accessibilityReduceMotion`, plus the zoom fallbacks (00c) | animator scale (00c) |
| Reduce Transparency, Increase Contrast | not read | system contrast not read |
| Size classes | `horizontalSizeClass` is never read; on iPad every sheet becomes a centred form sheet | no window size class; no `material3-adaptive` dependency |
| Keyboard and pointer | no `keyboardShortcut`, no `hoverEffect`; 16 `.contextMenu` (so long-press, and right-click on iPad, already work there) | no `onKeyEvent`, no hover modifiers; 4 `combinedClickable` |
| Orientation and resizing | portrait and both landscapes, with no upside-down on iPad (Stage Manager wants all four) | `configChanges="locale\|layoutDirection"`, so folding, resizing or plugging in a keyboard recreates the activity and the map |
| Map controls | compass, layers and locate; no zoom buttons | same |
| Command palette | none | none |
| Contrast | accent button text ported from the web fix (`AccentThemes.swift` / `.kt`) without its test | same |

## Rules for every phase

- **No dialogs.** No explainer, priming or "new on tablet" notices. Layouts change silently with the window.
- **System components first.**
  - iPad: `NavigationSplitView`, `.inspector`, `.contextMenu`, `.hoverEffect`, `.keyboardShortcut` and `.commands`.
  - Android: `material3-adaptive`, `NavigationRail`, `ListDetailPaneScaffold`, `DropdownMenu` and the M3 focus and hover states.
  - Custom only where no system component does the job, as with the floating map card (24b).
- **Strings** only from `web/src/lib/i18n/en-US.json` and `es-ES.json`, then regenerate (00b). Labels reuse the web's keys wherever the web already names the control. The new keys are listed in each phase's *Copy*.
- **Same behaviour on both apps.** A shortcut, label or breakpoint that exists on one exists on the other, unless *Platform differences* says why not.
- **Hot shared files:** the root layout (`AppView.swift`, `AppRouterView.kt`), `MobileNavigation`, `App` / `AppContainer`, `MapCanvas`, the Router and the manifests (`Info.plist`, `project.yml`, `AndroidManifest.xml`). Before restructuring any of them, tell the iOS and Android main agents and wait for a go-ahead. 24b and 24d touch most of them.
- **Device load.**
  - Do layout work in previews and snapshot tests:
    - SwiftUI `#Preview` with `.environment(\.horizontalSizeClass, .regular)` and `.environment(\.dynamicTypeSize, .accessibility5)`
    - Compose `@PreviewScreenSizes`, `@PreviewFontScale`, `@Preview(device = Devices.PIXEL_TABLET)` and the fold devices
  - Boot one device only for the design pass:
    - iOS: the "Parchment iPad" simulator (iPad Pro 13-inch, iOS 26)
    - Android: the "Parchment_Tablet" AVD on the Pixel 9 Pro Fold profile. It covers compact (folded), expanded (unfolded), tabletop and book. Drive the hinge with `adb emu sensor set hinge-angle0 <deg>`, `adb emu fold` and `adb emu unfold`.
  - Always set `ANDROID_SERIAL`. Shut the device down afterwards.

---

# Phase 24a · Accessibility

## Scope

Every screen built so far (features 00 to 14g, 15 to 15c), on phone and, once 24b lands, tablet layouts. Later features follow these rules in their own specs.

## Labels, traits and values

1. **Every interactive element has an accessible name.**
   - Icon-only buttons use the web's key for the same control: the web's `aria-label`, or its `:label` on `MapControlButton` and friends. When the web has no name, see *Copy*.
   - A button with visible text takes that text and nothing else. The accessible name starts with the visible words, so Voice Control's "Tap Save" works (WCAG 2.5.3, Label in Name).
2. **Decorative images are hidden:**
   - iOS: `.accessibilityHidden(true)`, or `Image(decorative:)`
   - Android: `contentDescription = null` on an element whose parent is merged
   - Every `null` that sits on its own clickable is a defect.
3. **Rows are one element.**
   - A list row (place, recent, collection, route, trip, step, departure, setting) reads as one stop. The name comes first, then the secondary line, then the trailing value: for example "Blue Bottle Coffee, Café, 0.4 mi, Open until 6 PM".
   - iOS: `.accessibilityElement(children: .combine)`. Android: `Modifier.semantics(mergeDescendants = true)`, or `clickable` on the whole row, which merges.
   - Trailing buttons inside a row (save, more) become the row's custom actions, so swiping through a list doesn't stop on each button.
4. **Traits and roles:**
   - Buttons are buttons, links are links, and headers are headers: sheet titles and section headings get `.isHeader` / `heading()`.
   - Selected chips, tabs and segments are selected: `.isSelected` / `selected = true` or `Role.Tab`.
   - Toggles are toggles.
   - Images that carry content are images, with a description.
5. **Values for state.**
   - **Live counts and times** read as values: departure countdowns, the guidance ETA, sync state (`settings.sync.*`).
   - **Sliders and steppers** are adjustable: the Layers time slider (09), the star rating input (10c) and the sheet height (below).
   - **Star ratings** read "4.5 stars" with the existing rating strings, not five separate images.
6. **Transit bullets** read the line's name ("Line 6"), not its glyph. The route colour is never the only signal.
7. **Sheets and panels:**
   - **Pane title:**
     - iOS: each sheet's `NavigationStack` title is announced on presentation by the system.
     - Android: each `BottomSheet`, the floating card (24b) and the Settings dialog set `paneTitle` to the view's title, so TalkBack announces it as it opens.
   - **Height:** the sheet's height is adjustable.
     - Android's custom `BottomSheet` exposes `expand` / `collapse` semantics actions (`general.expand` / `general.collapse`), and a `stateDescription` of the current height.
     - iOS system sheets already do this. The iPad card (24b) adds `.accessibilityAdjustableAction` on its grabber.
   - **Close and back** are always reachable: they're never hidden behind a gesture only.
     - iOS: `.accessibilityAction(.escape)` (two-finger Z) closes the top sheet or card page.
     - Android: back does the same.
8. **Reordering** (directions stops, collection order, canvas layers) has Move up and Move down custom actions (`general.moveUp` / `general.moveDown`), so no task needs a drag.
9. **Focus order** follows reading order: the search field, then the sheet's content top to bottom, then the map controls.
   - When a sheet or page opens, focus lands on its title.
   - When it closes, focus returns to the control that opened it.
   - iOS: `@AccessibilityFocusState`. Android: `FocusRequester` with `semantics { traversalIndex }` where order differs from layout.

## The map as accessible content

The map is drawn by the GL engine, so neither screen reader sees anything in it. The apps add an accessibility layer over the canvas, built from the app's own data rather than from the rendered tiles. Engine-generated feature elements from MapLibre aren't used: they read basemap labels, not the user's results, and Android has no equivalent.

**The map element** (label `map.title`):

- **Zoom:** one level per step, as `map.controls.zoomIn` / `zoomOut`. iOS makes the map adjustable (swipe up or down). Android adds the two as custom actions.
- **Custom actions:**
  - `map.controls.panNorth` / `panSouth` / `panEast` / `panWest`: a third of the viewport each
  - `map.controls.resetNorth`, shown when the map is rotated
  - `map.controls.locate`
- **Android:** `semantics { scrollBy { … } }` on the map node, so TalkBack's scroll gestures pan it.

**Feature elements:** invisible, focusable views positioned at each feature's projected point, 44 pt / 48 dp square, in this order:

1. the selected place
2. the trip's stops, in order
3. search results, in list order
4. saved places (from open collections)
5. recents on the map
6. transit vehicles, nearest the centre first

| Feature | Label | Activate | Custom actions |
|---|---|---|---|
| Place pin (result, saved, recent, selected) | Name, then category, then distance when known (the row's own text) | Opens the place, as a tap does | Directions (`directions.directionsHere`), and Save / Manage (`general.save` / `library.entities.collections.manage`) |
| Trip stop | `directions.waypointName.stop` or the place's name, then From / To (`directions.from` / `to`) | Focuses that stop's row | none |
| Route line | `map.features.route`, then the trip's duration and distance, with the existing formatters | Opens the trip detail (14b) | none |
| Transit vehicle | Line name and `directions.toward` with the headsign, then `guidance.transit.vehicleAway` or `vehicleAtStop` when known | Opens the line (15) | none |
| Friend or tracker (20) | As 20 specifies (name, `general.updated` / `lastSeen`) | Opens the detail | none |

**Limits:**

- At most 30 elements, the visible ones only, nearest the centre after the selected place and the stops.
- Rebuilt on camera idle, never every frame, so panning stays smooth.
- Clusters read as their count ("12 places") and activate as a tap does.

**Rotors and groups:**

- **iOS:** `.accessibilityRotor` entries on the map element: Results (`search.results.title`), Saved places (`map.features.saved`), Stops (`map.features.stops`) and Vehicles (`map.features.vehicles`). Each entry moves VoiceOver to its element.
- **Android:** each kind is a `semantics { isTraversalGroup = true; paneTitle = … }` container, so TalkBack's navigation by containers walks the same groups.

**Where it lives:**

- iOS: `components/map/accessibility/MapAccessibilityLayer.swift`, an overlay in `MapView`, fed by `MapStore`'s projection (`mapView.convert(_:toPointTo:)`) on `regionDidChange`.
- Android: `components/map/accessibility/MapAccessibilityLayer.kt`, a `Box` over the `AndroidView`, fed by `MapCanvasState`'s projection on `OnCameraIdleListener`.
- The pure ordering and capping go in `lib/map/accessibility` on both platforms, with a test.

## Dynamic Type and font scale

- **Every text style is semantic.**
  - iOS: `.font(.body)`, `.headline`, `.caption` and the rest. Each of the 46 `.font(.system(size:))` calls becomes a text style, or `.system(size:relativeTo:)` / `@ScaledMetric` when the design needs an exact base size: the guidance banner's 42 pt distance, map control glyphs, `ItemIcon` glyphs.
  - Android: `MaterialTheme.typography` roles. The 18 literal `n.sp` stay `sp`, so they scale. Android 14's nonlinear scaling applies.
- **No clipping.**
  - **Heights grow with the text.** Fixed heights around text become minimums: `.frame(minHeight: 44)` / `Modifier.heightIn(min = 48.dp)`. This applies to the 24 iOS `.frame(height:)` and 40 Android `.height(n.dp)` sites wherever they hold text.
  - **Lines wrap instead of truncating** at accessibility sizes, except a single-line title with a full-text value for the screen reader.
  - **Wide rows re-flow.** Horizontal rows that can't fit switch to vertical stacks at accessibility sizes. iOS: `ViewThatFits`, or `dynamicTypeSize.isAccessibilitySize`. Android: `fontScale >= 1.5f`, or `FlowRow`. This covers:
    - the place "at a glance" strip
    - trip result rows
    - departure rows
    - the dashboard's Library and Navigation grids, which drop from four columns to two
- **Sizes tested.**
  - iOS: up to `accessibility5` (AX5).
  - Android: up to font scale 2.0 with display size at its largest.
- **Where capping is allowed.** Glanceable chrome that is already large stops growing and shows its full size another way:
  - **Map control glyphs** cap at `.xxxLarge`. The button still grows to keep its target, and the iOS large content viewer (`.accessibilityShowsLargeContentViewer()`) shows its label on long press.
  - **The guidance banner's distance and road** cap at `.accessibility2`, with the large content viewer on iOS. At arm's length in a car mount it's already 42 pt.
  - **Route bullets and `ItemIcon`** scale only to `.accessibility1`; their label carries the meaning.
  - On Android, the same elements cap via `LocalDensity` with a clamped `fontScale` (max 1.5). Android has no large content viewer, so these elements must keep their `contentDescription`.
- **Sheets at large sizes.**
  - The dashboard's peek height grows with the search field's height: `MobileNavigation.peekHeight` is computed from the scaled field, not the constant 48.
  - The half detent stays measured from content (02).

## Display settings

| Setting | iOS | Android | What changes |
|---|---|---|---|
| Reduce Motion | `accessibilityReduceMotion` | animator duration scale 0, `Settings.Global.TRANSITION_ANIMATION_SCALE` | 00c's fallbacks. **Verify** every 00c transition (zoom, container transform, shared axis, photo flight) and the camera: map flights to a place or route become jumps (`setCamera` instead of `fly`/`ease`), and guidance's camera follow keeps moving but without its easing overshoot |
| Reduce Transparency | `accessibilityReduceTransparency` | none (no system setting) | System Liquid Glass already frosts. Custom materials (`.ultraThinMaterial`, `glassEffect` on custom shapes, the iPad card) switch to the opaque `systemBackground` / `secondarySystemBackground` |
| Increase Contrast | `colorSchemeContrast == .increased` | `UiModeManager.getContrast()` (API 34+): standard, medium or high | iOS: hairlines and separators go to `.separator` at full opacity, and secondary text uses `.primary`. Glass adds its own border. Android: non-Wallpaper accent schemes are generated at the matching contrast level (material-color-utilities `contrastLevel` 0 / 0.5 / 1). Wallpaper schemes follow the system already (**verify** on API 34+) |
| Bold Text | `legibilityWeight == .bold` | `Configuration.fontWeightAdjustment` | System fonts follow automatically. **Verify** the two custom faces: the Lucide icon font isn't affected (icons are labelled), and any remaining display face uses its bold cut |
| Button Shapes (iOS) | `accessibilityShowButtonShapes` | none | Text-only buttons in sheets show the system's underline or shape; custom plain buttons use `.buttonStyle(.borderless)` so the system can draw it |
| Colour filters, Smart Invert | `accessibilityInvertColors` | colour inversion | The map canvas, photos and `ItemIcon` plates set `.accessibilityIgnoresInvertColors()` so they aren't inverted twice (Android has no per-view opt-out; nothing to do) |

### Colour contrast

- Port `contrastRatio` and `relativeLuminance` from `web/src/lib/color/contrast.ts` into `lib/color` on both apps, with the web's test cases.
- Add the web's `themes.test.ts` check as a unit test over `AccentThemes`: every accent's filled-button text reaches 4.5:1 in light and dark.
- Add two more checks:
  - secondary text on every sheet surface reaches 4.5:1
  - map control glyphs on their surface reach 3:1 (non-text contrast)
- On Android, the second check runs over the scheme roles (`onSurfaceVariant` on `surfaceContainerLow`), for the accent schemes and one Wallpaper sample.
- Data colours (categories, transit lines) are exempt as fills but not as text: text drawn on a data colour picks black or white by `contrastRatio`, as the web's route bullets do. **Verify** `RouteBullet` and `ItemIcon` use it.

## Touch targets

- **Minimum target:** 44 × 44 pt on iOS and 48 × 48 dp on Android, for every interactive element, including:
  - the inline icon buttons in rows
  - chips, the sheet close button and map controls
  - the drag handle
  - transit bullets that open a line
- **A smaller visual** keeps its size and grows its hit area:
  - iOS: `.contentShape(Rectangle())` with `.frame(minWidth: 44, minHeight: 44)`
  - Android: `Modifier.minimumInteractiveComponentSize()`, already on M3 components; add it to custom `clickable`s.
- **Adjacent targets** don't overlap.
- **Density rule (parity.md step 4):** compact rows stay at exactly the minimum target, not above it.

## Announcements

- **Guidance prompts:** a screen reader user hears every prompt once.
  - **When the guidance voice is on**, it speaks the prompt and nothing extra is announced; the two would talk over each other.
  - **When the voice is muted or off and a screen reader is running**, the text the voice would have spoken is announced at the same trigger. It comes from the same prompt pipeline (`SpeechStore` on iOS, the guidance speech queue on Android), so the timing and wording match. This includes 14g's transit prompts.
    - iOS: `AccessibilityNotification.Announcement` with an `AttributedString` whose `accessibilitySpeechAnnouncementPriority` is `.high` for maneuvers and `.default` for status.
    - Android: a hidden node with `liveRegion = LiveRegionMode.Assertive` whose text is set to the prompt. `View.announceForAccessibility` is deprecated from API 36 and isn't used.
  - **The banner** is marked `.updatesFrequently` (iOS) / `liveRegion = Polite` (Android) on its distance only, so focusing it reads the live value without interrupting on every metre.
- **Other announcements** (polite, never during guidance):
  - search finished: `search.results.count` with the count, or `directions.noResults` / the existing empty text
  - trip results loaded: `directions.tripCount`
  - saved or removed: the existing toast text. Toasts already render visually; they must also be announced.
  - offline or online changes: the existing connectivity banner text
- **Detecting a screen reader:**
  - iOS: `UIAccessibility.isVoiceOverRunning`, observing `voiceOverStatusDidChangeNotification`
  - Android: `AccessibilityManager.isTouchExplorationEnabled` with a listener
  - Only the guidance fallback depends on it. Labels and actions are always present.

## Switch Control, Voice Control and Voice Access

- Every action reachable by gesture alone also has a button or a custom action:
  - swipe to dismiss → Close
  - drag to reorder → Move up / Move down
  - long-press menus → the row's actions
  - pinch to zoom → the map's adjustable action and the zoom buttons
- Voice Control and Voice Access use the accessible name. Where the name is long and users would say something shorter, iOS adds `accessibilityInputLabels`, the visible text first:
  - the locate button: "Show my location", then "Locate"
  - the compass: "Reset to north", then "North"
  - Android's Voice Access uses the visible text and `contentDescription` only, so no extra work is needed there.
- Switch Control's item scanning follows the focus order above; groups (`.accessibilityElement(children: .contain)` / `isTraversalGroup`) keep it from stepping through every map feature.

## Platform APIs

| Need | iOS (SwiftUI, iOS 26) | Android (Compose, M3 1.5) |
|---|---|---|
| Name, value, hint | `accessibilityLabel`, `accessibilityValue`, `accessibilityHint` (sparingly) | `contentDescription`, `stateDescription`, `onClick(label = …)` |
| Traits and roles | `accessibilityAddTraits(.isButton / .isHeader / .isSelected / .updatesFrequently)` | `role`, `heading()`, `selected`, `liveRegion` |
| Grouping | `accessibilityElement(children: .combine / .contain)` | `semantics(mergeDescendants = true)`, `isTraversalGroup` |
| Actions | `accessibilityAction(named:)`, `accessibilityAdjustableAction`, `.escape` | `customActions`, `expand`, `collapse`, `scrollBy`, `dismiss` |
| Rotors | `accessibilityRotor` | `paneTitle` containers |
| Focus | `@AccessibilityFocusState` | `FocusRequester`, `traversalIndex` |
| Announcements | `AccessibilityNotification.Announcement` | `liveRegion` |
| Text scaling | text styles, `@ScaledMetric`, `.dynamicTypeSize(...)`, `ViewThatFits` | typography roles, `fontScale`, `FlowRow` |
| Large content | `accessibilityShowsLargeContentViewer` | n/a |
| Voice names | `accessibilityInputLabels` | visible text |
| Settings | `accessibilityReduceMotion`, `…ReduceTransparency`, `colorSchemeContrast`, `legibilityWeight` | animator scale, `UiModeManager.getContrast()`, `fontWeightAdjustment` |
| Audits | `XCUIApplication.performAccessibilityAudit()` (UI tests) | `ComposeUiTest.enableAccessibilityChecks()` (Accessibility Test Framework) |

## Copy

**Reused (already in the web JSON):**

- Map: `map.title`, `map.controls.zoomIn` / `zoomOut` / `resetNorth` / `locate`, `map.returnToPlace`
- Shell:
  - `layers.title`, `search.results.title`, `library.entities.collections.manage`
  - `palette.commands.*` and `palette.categories.*` (24c)
- General: `general.close` / `back` / `more` / `save` / `expand` / `collapse` / `clearSearch` / `share` / `edit` / `delete`
- Directions: `directions.directionsHere` / `from` / `to` / `toward` / `waypointName.stop` / `swap` / `addStop`
- Guidance: `guidance.transit.vehicleAway` / `vehicleAtStop`, `guidance.banner.*` and every voice prompt key

**New** (add to `en-US.json` and `es-ES.json`, then regenerate):

| Key | en-US | es-ES |
|---|---|---|
| `map.controls.panNorth` | Move north | Mover al norte |
| `map.controls.panSouth` | Move south | Mover al sur |
| `map.controls.panEast` | Move east | Mover al este |
| `map.controls.panWest` | Move west | Mover al oeste |
| `map.features.route` | Route | Ruta |
| `map.features.saved` | Saved places | Lugares guardados |
| `map.features.stops` | Stops | Paradas |
| `map.features.vehicles` | Vehicles | Vehículos |
| `map.features.cluster` | {n} place \| {n} places | {n} lugar \| {n} lugares |
| `search.results.count` | {n} result \| {n} results | {n} resultado \| {n} resultados |
| `directions.tripCount` | {n} trip \| {n} trips | {n} viaje \| {n} viajes |
| `general.moveUp` | Move up | Subir |
| `general.moveDown` | Move down | Bajar |

**Before adding a key, grep both JSON files for an existing one.** The web should use the new keys too where it has the same gap: its map has no pan actions, and its sortable lists have no move actions. File that as a web follow-up rather than a native-only key.

## Acceptance checks

1. **Audit passes:** `performAccessibilityAudit()` (iOS UI test) and `enableAccessibilityChecks()` (Android UI test) report no issues on these screens:
   - dashboard at peek and at full
   - search results
   - place
   - directions with results
   - trip detail
   - collection
   - Settings root
   - layers sheet

   Run them at the default size and at AX5 / font scale 2.0. Known false positives are listed in the test with a reason.
2. **No unnamed controls:** a test walks the semantics tree (Android: `onAllNodes(hasClickAction())`; iOS: `XCUIElementQuery` over buttons) and fails on any clickable without a name.
3. **VoiceOver and TalkBack walk:** from the dashboard, search "coffee" → open a result → Directions → choose a trip → back to the map, using only swipe navigation and double-tap. Every stop is read meaningfully, and no stop reads an icon name or "button" alone.
4. **The map:** with results on the map, the Results rotor (iOS) or container navigation (Android) reaches each visible pin. Activating one opens the place, and its Directions action opens directions to it. The map's adjustable action zooms; the pan actions pan.
5. **Text size:** at AX5 / 2.0, every screen in check 1 shows all its text with nothing clipped or overlapping. The dashboard grids drop to two columns. The guidance banner's distance stops growing at its cap, and long-press shows the large content viewer on iOS.
6. **Display settings:**
   - Reduce Motion: no zoom or slide, and camera flights jump.
   - Reduce Transparency: no translucent custom card.
   - Increase Contrast / high contrast: separators and secondary text darken, and the Android accent scheme regenerates.
   - Bold Text: system text is bold.
7. **Contrast tests:** the contrast unit tests pass for every accent in light and dark.
8. **Targets:** a test asserts every clickable node is at least 48 × 48 dp (Android, ATF's touch target check). A UI test does the same at 44 × 44 pt (iOS).
9. **Guidance with voice muted** and a screen reader on: each prompt is announced once, at the moment the voice would have spoken it. With the voice on, nothing is announced twice.
10. **Close everywhere:** two-finger Z (iOS) and back (Android) close the top sheet; no gesture-only action remains.
11. **Voice Control:** "Tap Show my location", "Tap Locate", "Tap Close" and "Tap Directions" work on iOS. "Tap Directions" works in Voice Access.

## Screenshots

Shot at phone width on our own devices: the iPad in a compact (Slide Over) window and the Fold folded. The main agents' phones are theirs.

`light-a11y-dashboard-ax5`, `dark-a11y-place-ax5`, `light-a11y-trip-results-ax5`, `light-a11y-guidance-banner-cap`, `light-a11y-increase-contrast-place`, `light-a11y-reduce-transparency-dashboard`, plus an Accessibility Inspector / TalkBack overlay capture of the map's feature elements (`light-a11y-map-elements`).

## Dependencies

- Android UI tests: `androidx.compose.ui:ui-test-junit4` with Accessibility Test Framework checks (part of Compose UI test 1.8+; no new artifact if the BOM is current).
- Android contrast-level schemes: `com.google.android.material:material-color-utilities` (or the same code already used to build `AccentThemes`, if it's generated offline: then generate the medium and high variants offline as well).

---

# Phase 24b · Tablet layouts

## When the wide layout applies

| | Phone layout (today) | Wide layout |
|---|---|---|
| iOS | `horizontalSizeClass == .compact` | `horizontalSizeClass == .regular` (iPad full screen, two-thirds Split View, wide Stage Manager windows) |
| Android | `WindowWidthSizeClass` compact (< 600 dp) | medium (600–839 dp) and expanded (≥ 840 dp), from `currentWindowAdaptiveInfo().windowSizeClass` |

The web switches at 768 px. The apps use the platform's class instead, so they match the system's own apps in Split View and Stage Manager. The class is read once at the root and passed down as `LayoutMode.phone` / `.wide`: iOS through an environment value, Android through a composition local. Views never measure the window themselves.

## iPad: the floating card

Apple Maps on iPad (iPadOS 26) keeps its sheet as a floating card at the bottom-leading corner over a full-bleed map: at peek it's only the search row, and it grows upward. Parchment does the same, in place of the dashboard sheet and the content sheet. *(Changed 2026-12-10 from a full-height leading panel, at the user's request.)*

- **Container:**
  - **Shape:** a glass card (`glassEffect(.regular, in: .rect(cornerRadius: 26))`, opaque `systemBackground` under Reduce Transparency), 12 pt from the leading and bottom safe-area edges, anchored there and growing upward.
  - **Width:** fixed, Apple Maps' sizes: 320 pt, or 375 pt when the window is at least 1100 pt wide (a 13-inch iPad in landscape, wide Stage Manager windows). The web's `LeftSheet` is 416 px.
  - **Lives in:** `components/shell/nav/FloatingSheet.swift`, an overlay in `AppView`, not a `.sheet` (UIKit has no leading-anchored sheet). Metrics are pure in `lib/layout/LayoutMode.swift` (`FloatingSheetMetrics`).
- **Contents:** one `NavigationStack`.
  - The root is `DashboardHome`, with the same search row, Library, Navigation and Recents as the phone sheet.
  - **Content views push onto the same stack**, with the system push or 00c's zoom from the row. They don't stack a second card.
  - The back button pops; the close button (`SheetCloseButton`) clears the stack to the dashboard, as 02.
- **Heights:** the phone sheet's three, from the same sources.
  - **Peek:** the search row (`MobileNavigation.peekHeight`, measured from the scaled field); a content view's first snap point (its measured peek where it has one).
  - **Half:** the dashboard's half rests below the Library section, as 02; a content view's second snap point. Opening a content view raises the card to half; closing it returns the dashboard to where it rested.
  - **Full:** the window less the safe area and the 12 pt margins. The card still floats.
  - **Moving between them:** drag from the top 56 pt of the card, anywhere on content that doesn't scroll, or anywhere at peek, settling on the height nearest the drag's projected end. Scrolling a list grows the card to full before the list scrolls, and pulling down at the list's top shrinks it, as 02's sheets; tap the grabber to step up (full steps back to half); focusing search goes to full; Escape (two-finger Z) closes the page, or lowers the dashboard to peek.
  - **Grabber:** the system-style capsule at the card's top edge, with a 44 pt target straddling that edge. VoiceOver reads it as Expand or Collapse (`general.expand` / `general.collapse`), adjustable up and down through the three heights.
- **No hiding.** Apple Maps' card has no hide button: lowering it to peek clears the map. `navigation.showPanel` / `hidePanel` aren't used on iPad.
- **Map padding** follows the card:
  - **At peek** the card is a strip in the corner: the map's bottom padding is the card's height plus the margin and the safe area; no leading padding.
  - **At half and full** it's a column down the leading side: the leading padding is the card's trailing edge plus 12 pt (the web's `mapLeftObstruction`); no bottom padding.
  - Fitting a place or route, and the map's accessible elements (24a), use that padding, so nothing lands under the card.
- **Map controls,** in the web's desktop corners (`views/Map.vue`): zoom and the compass at the top trailing corner; street view, layers and locate at the bottom trailing corner. The attribution and street imagery's peek sit at the bottom leading corner just past the card. Controls never fade as they do above the phone sheet: the card doesn't cover them.
- **Zoom control (new on both apps):**
  - Two stacked glass buttons, `plus` / `minus`, in one capsule split by a hairline, labelled `map.controls.zoomIn` / `zoomOut`.
  - Shown on wide layouts by default, as the web's `getDefaultControlSettings` does above 768 px. Hidden on phones.
  - A Zoom row joins Appearance → Controls, as `settings.mapSettings.controls.zoom` (existing key), with Always and Never (`settings.mapSettings.controls.visibility.*`). Only a chosen value syncs, as `app.map.zoom`, like the compass; its default depends on the layout, as the web's does.
- **Layers:** a `.popover` from the Layers button in place of the bottom sheet, with the same content (Maps on iPad presents its map modes the same way).
- **Settings:** stays modal, presented with `.presentationSizing(.page)`, and becomes a `NavigationSplitView`: the Settings root list as the sidebar, the selected page as the detail, as iPadOS Settings does. Account is selected on open. On compact width it's today's stack.
- **Immersive and hidden-UI routes** (guidance, route preview, street view) hide the card as they hide the sheets today. Guidance on iPad is 24e's dash.
- **Place card on iPad:** the place opens in the card. A second inspector for details isn't added: Maps uses one card, and two would squeeze the map.

### Resizing, multitasking and windows

- **Orientations:** add `UIInterfaceOrientationPortraitUpsideDown` to `UISupportedInterfaceOrientations~ipad` in `project.yml`, so iPadOS allows every window shape. `UIRequiresFullScreen` stays unset (deprecated in iPadOS 26).
- **Resizing:** every window size from the smallest Stage Manager window up works.
  - **Across the size class boundary,** the layout switches live without losing state: the route, the content stack, scroll positions where SwiftUI keeps them, and the search query all live in `Router` and the stores, not in the containers.
  - **Detents map across the switch:**
    - phone peek, half and full ↔ the card's peek, half and full
    - The dashboard's resting detent is restored when a content view closes, on either side.
- **Slide Over and narrow Split View** are compact width: the phone layout with sheets, unchanged.
- **Multiple windows (scenes):** built in 24h (*Multiple windows*): each iPad window is its own instance of the app.

## Android: the floating card and rail

Android matches the iPad: the phone sheets become the same floating card at the bottom-start corner, with the same three heights, padding rule and control corners. Google Maps on tablets adds a navigation rail at the start edge on expanded widths, so Android keeps that, with the card beside it.

- **Medium width (600–839 dp)**, for example a portrait tablet, an unfolded Fold in portrait, or a narrow desktop window:
  - **Container:** the iPad's card, in Material: a `Surface` in `surfaceContainerLow` with `shapes.extraLarge` corners and `tonalElevation` 1, 12 dp from the start and bottom of `WindowInsets.safeDrawing`, anchored at the bottom-start corner and growing upward.
    - **Width:** 320 dp, or 375 dp when the window is at least 1100 dp wide, as on iPad.
    - **Lives in:** `components/shell/nav/FloatingSheet.kt`, metrics in `lib/layout/` with the iPad's tests ported.
  - **Contents:** the dashboard is the card's root. Content views are the same Navigation 3 `NavDisplay` with shared axis X and predictive back (00c), inside the card.
  - **Heights:** peek, half and full from the same snap points as the phone `BottomSheet`, moved by dragging the top 56 dp (anywhere at peek), a tap on the handle, or the `expand` / `collapse` semantics actions. Opening a content view raises it to half.
  - **No rail:** the dashboard keeps its Navigation section.
- **Expanded width (≥ 840 dp)**, for example a landscape tablet, an unfolded Fold in landscape, or a desktop window:
  - **Rail:** a `NavigationRail` at the start edge with the web's `DesktopNavigation` items, in its order:
    - Search, which focuses the card's search field (`palette.commands.search.name`)
    - Directions (`directions.title`)
    - Ask (`ask.title`, only when offered)
    - Library (`library.title`)
    - Lookout (`palette.commands.goto.pages.lookout`)
    - Timeline (`timeline.title`)
    - Offline maps (`offlineMaps.title`)
    - Settings at the bottom (`settings.title`), as the web's footer
  - The account avatar sits at the rail's top, as the web's footer `AccountDropdown`, using the same dropdown.
  - The rail's selected item follows the route's module.
  - The dashboard's Navigation section is hidden, as on the web's desktop, because the rail carries it.
  - **The card** sits beside the rail, 12 dp from it.
- **Map padding:** as on iPad: bottom padding of the card's height plus margins at peek; start padding of the card's end edge plus 12 dp at half and full (plus the rail's width on expanded).
- **Map controls,** in the web's desktop corners, in `surfaceContainer` with `onSurface` glyphs (00c): zoom and the compass at the top end; street view, layers and locate at the bottom end. Attribution and street imagery's peek sit at the bottom start just past the card. The phone layout's fade-with-sheet doesn't apply.
- **Layers:** today's `LayersSheet` stays a modal bottom sheet; M3 caps its width at 640 dp on large screens. A side sheet was considered and rejected: Google Maps uses a bottom sheet for layers on tablets too.
- **Settings:** on medium and expanded, the full-screen dialog becomes a large dialog (`Dialog(properties = DialogProperties(usePlatformDefaultWidth = false))`, 90% of the window up to 1040 × 800 dp, `shapes.extraLarge`).
  - Inside it is a `ListDetailPaneScaffold` (material3-adaptive): the Settings root list and the selected page side by side on expanded, one at a time on medium. Back and predictive back go through `rememberListDetailPaneScaffoldNavigator`.
  - Compact keeps the full-screen dialog (M3: full-screen dialogs are for compact windows only).
- **Why not `SupportingPaneScaffold` for the map:** a pane scaffold lays panes side by side and resizes the map whenever the card opens or closes, which reloads tiles and moves the camera. Google Maps floats its panel over the map instead. The scaffold's directive is still used to place the panel: `calculatePaneScaffoldDirective(currentWindowAdaptiveInfo())` gives the hinge to avoid (24d) and the gutters.

### Resizing and desktop windowing

- **Resizability:** at `targetSdk 36`, Android 16 ignores orientation and resizability restrictions on large screens, so the app must work at every size and aspect. Set `android:resizeableActivity="true"` explicitly, and give `<layout android:minWidth="360dp" android:minHeight="480dp"/>` for freeform windows on ChromeOS and desktop windowing.
- **No activity recreation:** add `orientation|screenSize|smallestScreenSize|screenLayout|density|keyboard|keyboardHidden|navigation` to `MainActivity`'s `configChanges`, so resizing, folding, rotating and attaching a keyboard keep the activity and the map. Compose recomposes from the new configuration. Recreating MapLibre's `MapView` reloads the style and all sources, which is the stutter users see today on rotation.
- **State:** the navigator is already `rememberSaveable`. The card's height and the dashboard's resting detent map across the phone/wide switch as on iPad.
- **Caption bar insets:** desktop windowing draws a caption bar. Use `WindowInsets.safeDrawing`, which includes `captionBar`, for the card's and controls' insets instead of `statusBars` alone.
- **Multi-window and multi-instance:** split screen works through resizing. `android:documentLaunchMode` / multi-instance isn't enabled, for the same singleton reason as iOS (`AppContainer`).

## Platform APIs

| Need | iOS | Android |
|---|---|---|
| Breakpoint | `@Environment(\.horizontalSizeClass)` | `currentWindowAdaptiveInfo().windowSizeClass` (`androidx.compose.material3.adaptive:adaptive`) |
| Card | custom overlay + `NavigationStack` + `glassEffect` | custom `Surface` + `NavDisplay`; `calculatePaneScaffoldDirective` for gutters and the hinge |
| Rail | none (Maps on iPad has none) | `NavigationRail` / `WideNavigationRail` (M3 1.5 Expressive) |
| Settings | `NavigationSplitView`, `.presentationSizing(.page)` | `ListDetailPaneScaffold` |
| Layers | `.popover` | `ModalBottomSheet` |
| Window | `UISupportedInterfaceOrientations~ipad` | `resizeableActivity`, `<layout>`, `configChanges`, `WindowInsets.captionBar` |

## Copy

No new keys. Reused: `general.expand` / `collapse` (the grabber), `map.controls.zoomIn` / `zoomOut`, `settings.mapSettings.controls.zoom` and `.visibility.*`, the rail labels listed above, `settings.title`, and `palette.commands.goto.pages.lookout`. The web's own desktop rail hard-codes "Lookout"; it should use the same key (web follow-up).

## Acceptance checks

1. **iPad:** in full screen, the card sits at the bottom-leading corner at peek with the search row, and no system sheet appears. It drags to half and full. Opening a place raises it to half and pushes the place into it; close returns to the dashboard at its resting height; back pops. Fitted places stay clear of the card at every height.
2. **iPad:** dragging a Stage Manager window from wide to narrow switches to the phone layout mid-drag and back, keeping the open place, the content stack and the search query.
3. **iPad:** Slide Over and one-third Split View show the phone layout. Upside-down portrait works.
4. **iPad:** at peek the map's padding is at the bottom; at half and full it moves to the card's trailing edge.
5. **Android medium:** the floating card without a rail; the dashboard shows its Navigation section.
6. **Android expanded:** a rail with the web's items in order, and the dashboard's Navigation section is hidden. The rail's selection follows the open module.
7. **Android:** rotating, resizing a desktop window and folding (24d) don't recreate the activity (no style reload in the log), and keep the content stack.
8. **Both:** the zoom control shows on wide layouts and not on phones. Appearance → Controls → Zoom hides it. The setting syncs.
9. **Both:** Settings on wide layouts shows its list and page side by side (iPad, Android expanded). Android medium shows them one at a time with predictive back.
10. **Both:** the immersive and hidden-UI routes hide the card, the rail and the controls.
11. **Both:** every 24a check still passes in the wide layout. The card has a pane title and expand/collapse actions; the rail items have names.

## Screenshots

On "Parchment iPad" and "Parchment_Tablet" (unfolded for expanded; rotated to portrait for medium), light and dark, before and after:

`light-wide-peek`, `light-wide-half`, `light-wide-full`, `dark-wide-peek`, `dark-wide-half`, each also `-landscape`, `light-wide-place`, `dark-wide-place`, `light-wide-directions`, `light-wide-settings`, `dark-wide-settings`, `light-wide-layers`, `light-medium-dashboard` (Android only), `light-wide-stage-manager-narrow` (iPad only).

## Dependencies

- `androidx.compose.material3.adaptive:adaptive`, `adaptive-layout` and `adaptive-navigation`: latest stable at build time, pinned in `libs.versions.toml`. They bring `androidx.window`.
- Hot files: `AppView.swift`, `MobileNavigation.swift`, `MapView.swift`, `ContentSheet.swift`, `project.yml`; `AppRouterView.kt`, `MapScreen.kt`, `MobileNavigation.kt`, `ContentSheet.kt`, `AndroidManifest.xml`. Coordinate with the main agents before the restructure (see *Rules*).

---

## iOS as built (24a and 24b, 2026-12-10)

For the Android build to match. Branch `feature/native-ios-adaptive`.

**24a**

- **Strings:** the 13 keys in 24a *Copy*, in both web files.
- **Contrast** (`lib/color/Contrast.swift`, `ContrastTests`): `relativeLuminance`, `ratio` with the web's cases, and `raised(_:against:minimum:)`, which steps a colour's HSL lightness away from the background until it reaches the minimum. Every accent's filled-button text passes AA in light and dark. Under Increase Contrast the accent tint is raised to 4.5:1 on white (light) or black (dark): at the default, Teal, Sky, Moss, Coral, Olive and Citrine tints are 1.8–2.9:1 on white, the same on the web (web follow-up). The system's secondary label is 3.4:1 on white at the default contrast, as in Apple's apps, and passes AA under Increase Contrast (tested on all four sheet surfaces). Label-coloured control glyphs reach 3:1 on the palest glass. The web's `muted-foreground` token is 4.2:1 on its background (web follow-up; the apps use system colours).
- **The map** (`components/map/accessibility/MapAccessibilityLayer.swift`, pure ordering in `lib/map/accessibility/MapFeatureElements.swift` with tests):
  - The map element: `map.title`, adjustable (one whole zoom level per swipe), with actions Move north/south/east/west (a third of the visible map), Reset to north while rotated or tilted, and Show my location.
  - Feature elements, 44 pt at each projected point, rebuilt when the camera rests (`MapStore.restCount`), never per frame: selected place, trip stops, results, saved places, recents; at most 30, the selected place and stops always, the rest nearest the centre, each kind in its list's order, a place drawn twice read once. Labels are the row's text ("Name, type or address"). Activating does what a tap does (the same `onSearchResultTap` / `onSavedPlaceTap` / `onRecentPlaceTap` hooks); each place has a Directions here action.
  - Rotors: Results, Saved places, Stops, Vehicles. Vehicles are the existing VoiceOver targets (`TransitVehicleTargets`), joined to the rotor.
  - MapLibre's own elements (basemap labels) are hidden; its attribution button stays the one engine element.
  - **Not built:** the route-line element, cluster elements (results aren't clustered on iOS), Save / Manage on pins, and stops focusing their row (stops are read, not activated).
- **Dynamic Type:** `components/ui/ScaledFont.swift` (`scaledFont(_:weight:relativeTo:cap:)`, `TypeScale`, tested) replaces 40 fixed sizes. Caps: map control, close and toolbar glyphs at xxxLarge; the guidance banner and transit stage card at AX2; `ItemIcon` and `RouteBullet` scale as a whole (tile and glyph) up to AX1. Left fixed, as decoration inside fixed shapes whose label carries the meaning: avatar initials, count badges, star glyphs, the compass's N, the maneuver exit number, the speed sign, booking logo letters. The dashboard's grids drop from two columns to one at accessibility sizes (iOS has two, not four); its peek is a custom detent measured from the search field; the search row caps at AX2, as the system search bar does. Layer rows and Settings subtitles wrap at accessibility sizes; the basemap tiles stack. The large content viewer is on the map controls, zoom, compass, and the banner's distance and road.
- **Display settings:** Reduce Motion jumps every camera move (fits, flights, locate, zoom, pan, reset north) and the card's height changes. Reduce Transparency makes the card opaque; system materials handle themselves. Smart Invert skips the map, remote images and `ItemIcon` plates.
- **Announcements** (`services/accessibility/AccessibilityAnnouncer.swift`): a guidance prompt the sound mode keeps quiet is announced with VoiceOver on (`SpeechDelivery.isAnnounced`, tested), high priority for maneuvers, the same text and moment the voice would use; with the voice on nothing is announced. The banner's distance is `updatesFrequently`. Polite and never while guiding: banners and toasts, search counts (`search.results.count`, or `place.list.empty`), trip counts (`directions.tripCount`, or `directions.noResults`) and connectivity changes (the sync chip's label).
- **Actions:** Escape (two-finger Z) on the content sheet (back, else close), Settings and the iPad card. Move up / Move down on Directions stops; the drag handle is hidden from VoiceOver. Voice Control answers "Show my location" and "Locate", "Reset to north" and "Compass".
- **Targets:** the dashboard's whole search capsule focuses the field; layer rows and the card's grabber are 44 pt; the sync chip's target is its capsule.
- **Audit** (`ParchmentUITests/AccessibilityAuditTests`): dashboard at peek and full, Settings, Layers and Directions, each at the default size and AX5 (the debug launch option `-dynamic-type ax5` overrides the window's trait, which reaches the sheets), plus every button named and map control targets. Passes on the iPhone 17 Pro and iPad Pro 13-inch (M5) simulators, iOS 26.2. Exclusions are listed in the test with their reasons. Search results, place, trip detail and collection weren't audited: they need a server.

**24b**

- **Layout mode:** `LayoutMode` from the horizontal size class, read once in `AppView` and passed as `\.layoutMode`.
- **The card** (`components/shell/nav/FloatingSheet.swift`, metrics in `lib/layout/LayoutMode.swift`, tested): as *iPad: the floating card* above. The map padding goes through `MapStore.floatingBottomCover` (peek) and `leadingCover` (half and full); `isWide` frames places against the card rather than half the screen.
- **Controls:** the web's desktop corners (zoom and compass top trailing, street view, layers and locate bottom trailing); the zoom capsule (`ZoomControl.swift`); Appearance → Controls → Zoom, synced as `app.map.zoom` only once chosen.
- **Settings:** `NavigationSplitView` on regular width (Account selected), presented `.page`-sized from the card. It can't be presented from the root, where the phone sheet's `.sheet` would block it.
- **Orientations:** `UISupportedInterfaceOrientations~ipad` adds upside-down portrait; checked on the simulator.
- **Scroll to expand (2026-12-11):** `CardScrollGesture` (`components/shell/nav/`), a `UIGestureRecognizerRepresentable` pan on the card. On touch down it finds the vertical `UIScrollView` under the finger. It begins only for an upward drag below full, or a downward drag with that list at its top, and only below the drag handle and above peek; the list's pan and any scroll view inside it are required to fail first, so the list never moves while the card does. Direction comes from the velocity when the pan asks before it has moved. Release settles through `FloatingSheetMetrics.Heights.settleScroll` (tested): lifting goes to full, pulling down settles by speed and never rises. A drag that starts outside any list moves the card from anywhere, and Reduce Motion jumps the settle as for other card moves. `CardScrollTests` covers it on the iPad Pro 11-inch and 13-inch (M5), portrait and landscape, for Search results, Library, a place, Directions results and the layer editor. Settings is a page sheet on iPad, not the card. A landscape phone uses the card, so it gets this too; phone sheets are unchanged. Android's card already takes nested scroll (02).
- **Not checked:** Split View, Slide Over and Stage Manager window sizes, and switching size class mid-resize (the simulator can't be driven into them from the command line; the layout reads only the size class, so they follow it); a VoiceOver walk on a device.

## iOS as built (24c and 24f, 2026-12-10)

For the Android build to match. Branch `feature/native-ios-keyboard`.

**24c**

- **The table** is `lib/hotkeys/Hotkeys.swift` (`Hotkey`, not `AppShortcut`, which AppIntents already names), tested: every combo unique, ⌘1–⌘6 in order, every entry in a menu, only Esc in immersive routes. ⌘+ and ⌘− zoom; the rest are as the table above. `services/command/HotkeyService.swift` runs them and says when each is enabled (Back only when there's somewhere to go, Reset to north only while turned, the palette only with a keyboard or on the wide layout).
- **Menus** (`components/shell/AppCommands.swift`): Navigation (palette, search, Settings, Directions, ⌘1–⌘6, Back, Close) and Map (zoom, locate, reset north, layers) as `CommandMenu`s, and the card's Expand or Collapse after the system's sidebar group. `/` is a hidden shortcut beside them, so ⌘F alone is listed.
- **Esc** closes, in order: the palette (query, then argument step, then the palette), the Layers popover, the dashboard's search (query, then search), street view, then Settings or the open page (back, else home). Guidance keeps it.
- **⌘D** runs the open place's *Directions here*, else opens Directions. **⌥⌘S** moves the phone sheet or the card between peek and half.
- **Pointer:** `.hoverEffect` on the dashboard tiles, recents, bookmarks, frequent tiles, search frequents, the zoom capsule and the compass (lift); `.help` tooltips on every map control and the clear button. Every row with a ⋯ menu already had a `.contextMenu`, so right-click needed no new menus; right-click on the map is 10d's menu.
- **Map** (`components/map/MapPointerGestures.swift`): MapLibre's pan recognizer ignored scroll events, so it now takes continuous scrolls (trackpad two-finger pan); a second recognizer takes discrete wheel scrolls and zooms ⅓ level per notch about the pointer; ⌥-drag rotates and ⇧-drag tilts with the pointer, cancelling the engine's pan. Trackpad pinch and rotate are MapLibre's own recognizers. No fork change.
- **Mouse and trackpad** (Settings, synced as `app.map.pointerGestures`): *Like Apple Maps* (`natural`, *Like Google Maps* on Android) or *Like the web* (`classic`). The scheme is `PointerGestures` (`lib/map/PointerGestures.swift`, `lib/map/PointerGestures.kt`, both tested):

  | | Natural | Classic (GL JS's defaults) |
  |---|---|---|
  | Two-finger scroll | pans | zooms about the pointer |
  | Mouse wheel | zooms about the pointer | zooms about the pointer |
  | Click-drag | pans | pans |
  | Pinch, trackpad twist | zoom, rotate | zoom, rotate |
  | Secondary (right or two-finger click) drag | nothing; the click opens the map menu | across turns 0.8°/pt, up tilts 0.5°/pt |
  | ⌃-drag (Mac), Ctrl-drag (Android) | pans on Mac; turns 0.5°/dp on Android | turns and tilts, as a secondary drag |
  | ⌥-drag (Mac) / ⇧-drag | turns / tilts 0.5°/pt | the same |

  Dragging right raises the bearing and dragging up tilts further, as GL JS. iOS reads a secondary drag from a `UIPanGestureRecognizer` with `buttonMask = .secondary`; the menu's secondary tap still fires when the pointer doesn't move. Android takes a mouse press with `BUTTON_SECONDARY` in Classic, turns once it passes touch slop, and opens the menu on release if it didn't. Every turn snaps through `snapRotation` when it ends.
- **Not built:** `.focusSection()` and `.contentShape(.focusEffect, …)` are macOS and tvOS only, so the card and control column rely on iPadOS's automatic focus groups; arrow keys don't pan the map (the map isn't focusable); arrow-key selection inside the Search command's place list.

**24f**

- **Pure logic** (`lib/command/`, tested): `FuzzyFilter` (the web's `fuzzysort` use: in-order characters, prefix and word starts first, accents folded), `CommandUsage` (the web's Frequent weights), `CommandGroups` (context groups, Frequent, categories; by best match while typing).
- **Commands** (`services/command/CommandCatalog.swift`) in `COMMAND_ORDER`: Search, Ask (while offered), Go to page, Toggle theme, Update theme color, Map projection, 3D buildings, terrain and objects, Map shadows, HD roads, Map labels, Map controls (zoom and compass), Place icon style, Snap to north, Grid snapping, Units, Sign out (with its confirmation). Left out, for features the app doesn't have: theme radius, UI theme, map engine, map style, camera position, indoor maps (Mapbox only), keyboard shortcuts (the system overlay replaces it), language (set in iOS Settings), battery saver.
- **Contextual:** `.contextualCommands(_:_:id:)` registers a view's commands while it's on screen. The place offers Directions here (⌘D), Directions from here, Call, Open website, Share and Suggest an edit, under its name.
- **The palette** (`components/command/CommandPalette.swift`) is a 640 pt glass panel in the top of the window over a dimmed map, in its own window (`CommandPaletteWindow`) so it opens above the phone sheet, the card and Settings. Top level: contextual groups, then (while typing) matching pages from Go to page, so "dir" puts Directions first; then Frequent and the categories; then up to 8 Settings matches, which open the page at the section. ↑/↓ move, Return runs, Tab opens a command's arguments, Delete in an empty field and Esc step back. Arguments show the current value checked and colour swatches for the accent. The Search command shows the app's own `SearchSuggestionList` (categories, frequents, recents, places, Ask); Return searches, Tab asks.
- **When it's offered:** on the wide layout, or whenever `GCKeyboard` reports a keyboard. The search field shows a ⌘ button then; phones without a keyboard get no button, and ⌘K does nothing.
- **Debug:** `-palette open|<command id>` and `-palette-query <text>` open it for screenshots.

**Checked:** the unit tests (21) pass; the palette, its typing, argument, places and settings states render on the iPad Pro 13-inch (M5) simulator, iOS 26.2, light and dark (`/tmp/parchment-native/24cf-ios/`).

**Not checked:** real key delivery. Simulator kept the window in pointer capture and dropped synthetic keystrokes, and XCUITest's `typeKey` typed through the software keyboard without ⌘, so the menus, the ⌘ overlay, the iPadOS menu bar, hover and focus rings weren't seen working; the wheel and trackpad gestures weren't run. Needs a pass on an iPad with a keyboard and trackpad.

# Phase 24c · Keyboard and pointer

## Shortcuts

The web's single-letter hotkeys are a browser convention. The apps keep `/` and Escape, and move the rest to ⌘ (iPad) / Ctrl (Android) combinations, as the HIG and Android's keyboard guidance expect. Every shortcut is a real menu command, so it's discoverable.

| Action | Web | iPad | Android | Label (existing key) |
|---|---|---|---|---|
| Focus search | `/` | ⌘F, `/` | Ctrl+F, `/` | `palette.commands.search.name` |
| Command palette (24f) | `mod+k` | ⌘K | Ctrl+K | `palette.placeholder.default` |
| Open Settings | `mod+,` | ⌘, | Ctrl+, | `settings.title` |
| Raise or lower the card | `s` (rail) | ⌘⌥S (peek ↔ half) | Ctrl+Alt+S | `general.expand` / `collapse` |
| Directions (to the open place, else Directions) | `d` on a place | ⌘D | Ctrl+D | `directions.title` |
| Layers | none | ⇧⌘L | Ctrl+Shift+L | `layers.title` |
| Zoom in / out | `+` / `-` (MapLibre) | ⌘+ / ⌘− | Ctrl+= / Ctrl+− | `map.controls.zoomIn` / `zoomOut` |
| Show my location | none | ⌘L (as Maps on Mac) | Ctrl+L | `map.controls.locate` |
| Reset to north | none | ⇧⌘N | Ctrl+Shift+N | `map.controls.resetNorth` |
| Go to a page (`mod+g`; also the palette's goto argument) | `mod+g` | ⌘1 Dashboard, ⌘2 Directions, ⌘3 Library, ⌘4 Lookout, ⌘5 Timeline, ⌘6 Offline maps | Ctrl+1 … Ctrl+6, same order | `palette.commands.goto.pages.*` |
| Back | browser back | ⌘[ | Alt+← (and Esc on a pushed page) | `general.back` |
| Close the card page or sheet | Esc | Esc | Esc | `general.close` |
| Keyboard shortcuts | `h` | hold ⌘ (system overlay) | Meta+/ (system helper) | `palette.commands.openHotkeysMenu.name` |
| Pan the map | arrows (MapLibre) | arrows, when the map has focus | arrows, when the map has focus | not listed |
| Rotate / tilt | Shift+arrows (MapLibre) | ⇧ + arrows, when the map has focus | Shift + arrows, when the map has focus | not listed |

**Not carried over:**

| Web shortcut | Why |
|---|---|
| `t` (toggle theme) | The apps follow the system appearance, or Appearance → App theme |
| `e` (map engine) and `p` (projection) | The apps have one engine. Projection lives in the layers sheet, which ⇧⌘L opens |
| `c` (camera control) | That control isn't built in the apps |
| `mod+z` / `mod+shift+z` / `mod+y` | Undo arrives with 18c, which binds ⌘Z / ⇧⌘Z and Ctrl+Z / Ctrl+Shift+Z / Ctrl+Y then |

**Rules:**

- Shortcuts that type a character (`/`) don't fire while a text field has focus. ⌘/Ctrl combinations do, as the web's `allowInInput` allows for view-level keys. Esc in the search field clears and then unfocuses it, as the system search field does.
- Shortcuts are disabled in immersive routes except Esc. Guidance has no shortcuts in this phase.
- Each platform defines the table once (`lib/shortcuts/AppShortcuts.swift` / `.kt`): action, key, modifiers and label key. The menu, the overlay, the helper and the handlers all read it.

**iPad discoverability:**

- `.commands { }` on the `WindowGroup`:
  - a `CommandMenu` titled `map.title` (zoom, locate, reset north, layers)
  - a `CommandMenu` titled `navigation.title` (go to page, back, Directions, Settings)
  - `CommandGroup(after: .sidebar)` for raising or lowering the card
- These appear in the ⌘-hold overlay and in iPadOS 26's menu bar.

**Android discoverability:**

- `MainActivity.onProvideKeyboardShortcuts` returns two `KeyboardShortcutGroup`s with the same titles and items, so Meta+/ lists them.
- The keys are handled in a root `Modifier.onPreviewKeyEvent` in `AppRouterView` (hot file).

## Focus navigation

- **Tab order:** Tab and Shift+Tab move between the regions: the card (or sheet), the map controls, and the rail on Android expanded. Within a region, they move through its controls.
- **Arrow keys:** arrows move within lists and grids, and Return or Space activates.
- **iPad:**
  - **Regions:**
    - The card's `NavigationStack` root and each map control column are `.focusSection()`s.
    - Lists use `List` with `selection` so arrows move a selection highlight and Return opens it, as Maps' search results do.
    - Buttons outside lists are reachable with Tab only when Full Keyboard Access is on. That's the system's behaviour, kept on purpose.
  - **Fields:** `@FocusState` drives the search field for ⌘F. Esc unfocuses it.
  - **Focus rings:** the system halo (`focusEffect`), never disabled. Custom glass buttons give it their shape with `.contentShape(.focusEffect, Circle())`.
- **Android:**
  - **Regions:**
    - Compose's default focus traversal handles Tab. Arrow keys move focus in `LazyColumn` and grids.
    - Each region is a `Modifier.focusGroup()`. The map element is focusable, and arrow keys pan it only while it has focus.
    - Enter and Space activate `clickable`s, which they already do.
  - **Focus rings:**
    - M3 components draw their focus state layer, which is too faint on map controls and tiles over the map. Custom surfaces add `Modifier.focusOutline()` (`components/ui`): a 3 dp `colorScheme.secondary` outline offset by 2 dp, drawn only when `LocalInputModeManager.current.inputMode == InputMode.Keyboard`.
    - It applies to the map controls, dashboard tiles, `ItemIcon` rows, route bullets and the card's handle.
  - **Fields:** a `FocusRequester` on the search field handles Ctrl+F.
- **After navigation:** opening a content view moves focus to its first control after the title, and closing returns focus to the row that opened it (24a's rule 9).

## Pointer

- **Hover:**
  - **iPad:**
    - System buttons, glass buttons and `List` rows get the system highlight automatically.
    - Custom tappables (`onTapGesture` rows, `ItemIcon` tiles, transit bullets, map controls) become `Button`s with `.hoverEffect(.highlight)`, or `.lift` for floating controls, and `.contentShape(.hoverEffect, …)` matching their shape.
    - No custom cursors: the system pointer morphs into each shape.
  - **Android:**
    - M3 components and `clickable` with the default ripple indication show the hover state layer.
    - Custom `pointerInput` tappables move to `clickable`, or add `Modifier.hoverable(interactionSource)` with the indication.
    - `Modifier.pointerHoverIcon(PointerIcon.Hand)` goes on links. Rows keep the default arrow, as Google Maps does.
- **Tooltips:**
  - Icon-only buttons show their accessible name on hover.
    - iPad: `.help(Text(…))`.
    - Android: M3 `TooltipBox` with `PlainTooltip` on hover and long-press.
  - This replaces the web's `title` and hover tooltips on icon buttons.
- **Right-click and context menus:**
  - **Rows with menus:** every row that already has a menu offers it on secondary click.
    - The rows:
      - place rows (search results, recents, bookmarks, related)
      - collection, route, trip, canvas and layer rows
      - recents on the dashboard
    - The menu items come from that row's existing actions: open, directions, save or manage, share, rename, delete, as each feature's spec lists them. Rows without a menu today get none.
    - iPad: `.contextMenu` already handles right-click and long-press; add it where only a ⋯ button exists today, reusing the same `Menu` content.
    - Android: a shared `Modifier.contextClick(onContextClick)` in `components/ui` opens the row's `DropdownMenu` at the pointer. It fires on `PointerEvent.buttons.isSecondaryPressed` and on long-press.
  - **On the map:**
    - Right-click on the map opens the same menu as a long-press there. That menu (`ContextMenu.vue`) is its own feature, deferred by 10, 14, 17 and 19.
    - Until it lands, right-click on the map does nothing. When it lands, both triggers ship together.
    - Right-click on a pin opens the pin's row menu.
- **Map gestures:**
  - **iPad:**
    - Trackpad pinch and rotate already arrive as `UIPinchGestureRecognizer` / `UIRotationGestureRecognizer` in MapLibre Native. **Verify** both.
    - Two-finger trackpad scroll pans the map, as Maps does. Set the map's pan recognizer `allowedScrollTypesMask = .continuous` in `MapCanvas`'s coordinator, through the public `gestureRecognizers`: no fork change.
    - A mouse scroll wheel (`.discrete`) zooms about the pointer. Add a `UIPanGestureRecognizer` limited to `.discrete` scrolls, one zoom level per 3 wheel notches, eased.
    - ⌥ + drag rotates, and ⇧ + drag tilts.
  - **Android:**
    - MapLibre's `MapView.onGenericMotionEvent` zooms on `ACTION_SCROLL`. **Verify** it zooms about the pointer, at one level per notch.
    - Trackpad pinch (`CLASSIFICATION_PINCH`) and two-finger swipe (`CLASSIFICATION_TWO_FINGER_SWIPE`) reach the gesture detector as touches on Android 14+. **Verify** they pan and zoom; fix in the fork only if they don't (an engine change, so it goes in `FORK.md`).
    - Ctrl + drag rotates, and Shift + drag tilts.
- **Sheets and the card with a pointer:**
  - The handle shows a resize hover effect.
  - Scrolling with a wheel over a phone-layout sheet scrolls its list. It never resizes the sheet, because nested scroll's grow-first rule applies to touch only. iOS `.presentationContentInteraction(.resizes)` already ignores wheel scrolls (**verify**); Android's `BottomSheet` nested scroll must skip `PointerType.Mouse`.

## ChromeOS and desktop windowing (Android)

- Freeform resizing, the caption bar and minimum size come from 24b.
- Keyboard focus on launch lands on the search field when a hardware keyboard is attached (`Configuration.keyboard != KEYBOARD_NOKEYS`), as ChromeOS apps do. Touch launches don't focus it.
- Mouse-only use works throughout:
  - every swipe-only action has a click equivalent (24a)
  - the sheets' and card's handles respond to click: a click steps up a height

## Platform APIs

| Need | iOS | Android |
|---|---|---|
| Shortcuts | `.keyboardShortcut`, `.commands`, `CommandMenu`, `CommandGroup` | `onPreviewKeyEvent`, `onProvideKeyboardShortcuts`, `KeyboardShortcutGroup` |
| Focus | `.focusable`, `@FocusState`, `.focusSection`, `List(selection:)`, `focusEffect` | `focusable`, `focusGroup`, `FocusRequester`, `InputModeManager` |
| Hover | `.hoverEffect`, `.contentShape(.hoverEffect, …)`, `.help` | `hoverable`, indication, `pointerHoverIcon`, `TooltipBox` |
| Context menu | `.contextMenu` | `DropdownMenu` + secondary-button detection |
| Map | `UIPanGestureRecognizer.allowedScrollTypesMask` | `onGenericMotionEvent`, `MotionEvent.classification` |

## Copy

No new keys. The menu titles reuse `map.title` and `navigation.title`; every item reuses its action's existing label (table above).

## Acceptance checks

1. **Discoverability:** holding ⌘ on iPad shows every shortcut in the table under Map and Navigation. iPadOS 26's menu bar shows the same menus. Meta+/ on Android lists the same groups and items.
2. **Every shortcut** in the table works on both apps with a hardware keyboard, including in a text field for the ⌘/Ctrl ones. `/` doesn't fire while typing.
3. **Keyboard-only walk:** with Full Keyboard Access on iPad, and with only a keyboard on Android, get from launch to a place's directions:
   - Ctrl/⌘F, type, arrow to a result, Return, ⌘D, choose a trip with the arrows, Esc back to the map.
   - The focus ring is visible on every step.
4. **Focus on close:** closing a content view returns focus to the row that opened it.
5. **Hover:** every tappable shows a hover state with a mouse or trackpad on both apps, and icon-only buttons show their name.
6. **Right-click:** right-clicking each listed row opens its menu at the pointer, with the same items as long-press.
7. **Map with a pointer:**
   - The wheel zooms about the pointer, and trackpad two-finger scroll pans (iPad).
   - Pinch zooms, and rotate rotates.
   - Modifier-drag rotates and tilts.
8. **Wheel over a sheet:** scrolling a phone-layout sheet with the wheel scrolls its list without resizing it.

## Screenshots

`light-keyboard-shortcuts-overlay` (iPad ⌘ hold), `light-keyboard-shortcuts-helper` (Android Meta+/), `light-focus-ring-results`, `dark-focus-ring-map-controls`, `light-hover-row`, `light-context-menu-row`, `light-ipad-menu-bar`.

## Dependencies

24b. The map context menu feature, for right-click on the map. 18c, for undo shortcuts.

---


## 24d · Screen matrix

Every screen below must show the full app with nothing clipped, overlapping or scrolling sideways, and every control reachable. The layout is chosen from the window, never the device model, so an unknown device (a foldable iPhone, a new flip phone) falls into one of these rows by its size alone.

| Screen | Typical size | Layout | What changes |
|---|---|---|---|
| Small phone | iPhone SE and 16e: 375 × 667 pt; small Androids: 360 × 640 dp | Phone | Dashboard tiles stay two columns down to 340 wide, one column below. Search row keeps its field at least 160 wide; the sync button and avatar never squeeze it. |
| Zoomed or largest display size | iPhone Display Zoom: 320 pt wide; Android largest display size: about 300 dp | Phone | Minimum supported width is **280**. Below 340 the peek shows only the search row; map controls drop to one column of three (zoom hidden, compass shows only when rotated). |
| Landscape phone | compact height, under 480 tall | Floating card | A phone on its side uses the tablet's floating card at the leading edge (as Apple Maps and Google Maps do in landscape), capped at the window height less the margins, so the map isn't buried under a bottom sheet. Guidance puts the banner in the card and the map beside it. |
| Narrow window | iPad Slide Over and one-third Split View: 320 pt; Android split screen: 300 dp and up; ChromeOS and desktop windows down to the system minimum | Phone | Same rules as the zoomed row. Resizing across a breakpoint keeps the route, the sheet's detent and the scroll position. |
| Flip cover screen | Galaxy Z Flip: about 260 × 300 dp; Razr: about 370 × 400 dp | Cover | A cover layout: the map, the search field as one button that opens the app on the main screen, and during guidance the maneuver banner and ETA over the map. No sheets. |
| Book-style foldable, folded | Galaxy Z Fold cover: about 340–370 dp wide, very tall | Phone | Phone layout; the tall aspect gives the half detent more height, not more width. |
| Book-style foldable, open | Pixel Fold, Galaxy Z Fold, a foldable iPhone: near-square, 600–900 wide | Wide | Floating card. With a vertical hinge (`FoldingFeature`, book posture), the card stays in the start half and map controls in the end half; nothing sits on the hinge. |
| Tabletop | half-folded, horizontal hinge | Tabletop | Map and guidance banner above the hinge, the sheet's content below it; the sheet can't be dragged across the hinge. |
| Dual screen | Surface Duo spanned: two screens with an occluding hinge | Wide | Map on one screen, the card's content filling the other; the hinge is a gap, never content. |

**Platform notes.** iOS 27.1 reports the hinge's pose (`onHingeChange`) and where it divides the window (`reservedRegions(kind: .division)`), so iPhone Duo gets the book and tabletop rows; see *iPhone Duo* below. Android reads postures from Jetpack WindowManager (`WindowInfoTracker`), through the same root `LayoutMode` (adding `.cover` and `.tabletop`).

**Testing.** Every row is shot in light and dark from these devices: iOS simulators iPhone SE (3rd generation) with Display Zoom on, iPhone 16e in landscape, iPad in Slide Over and one-third Split View; Android emulators Small Phone at the largest display size, a phone in landscape, Galaxy Z Flip (or a resizable emulator at the cover size), 7.6" Fold-in with outer display (folded, open, tabletop), and a 300 dp split-screen window. Layout logic (row selection, minimum widths, hinge avoidance) is pure and unit-tested on both apps.

# Phase 24d · Foldables

Both apps. Android reads Jetpack WindowManager; iOS 27.1 reads the hinge APIs that came with iPhone Duo (*iPhone Duo* below).

## Postures

Read with Jetpack WindowManager's `FoldingFeature`, through `currentWindowAdaptiveInfo().windowPosture`: `isTabletop`, `hingeList`, and each hinge's `isSeparating`, `isOccluding` and `bounds`.

| Posture | Detected as | Layout |
|---|---|---|
| Folded (outer screen) | compact width | phone layout |
| Flat, unfolded | medium or expanded width, no separating hinge | 24b's wide layout |
| **Tabletop** | `isTabletop`: half-opened with a horizontal hinge | The map fills the top half, above the hinge. The card or sheet fills the bottom half, below it, at full width, with the map controls in a row along its top edge. Nothing straddles the hinge |
| **Book** | half-opened with a vertical, separating hinge | The card, at full height, is exactly the start half: its width is the hinge's start edge minus the gutter. The map is the end half. The rail is hidden in book posture; the dashboard shows its Navigation section |
| Flat with a separating vertical hinge (dual-screen devices) | `isSeparating` with a vertical hinge | as book |

**Rules:**

- **Hinge avoidance:** no control, row or text is laid out across a hinge's `bounds`. The card and the map padding use `calculatePaneScaffoldDirective(...).excludedBounds`.
- **Tabletop in detail:**
  - The bottom half shows whatever the sheet showed, at full height for that half: the dashboard, a content view, or Settings, which stays modal.
  - The phone sheet's drag-to-resize is disabled; the hinge is the boundary.
  - Map padding is zero, because the map has its own half.
- **Guidance in tabletop:** the banner and map are on top, and the guidance sheet (summary and menu) is on the bottom half. This is the natural "dashboard on a table" use and needs no extra work beyond the rule above.
- **Video and photo viewers** (the place gallery) go full screen across both halves only when flat. In tabletop, the photo is on top and the counter and controls below.

## Continuity

- Folding and unfolding never lose state: the route, the content stack, the search query, an in-progress guidance session, and the map camera are all kept. 24b's `configChanges` means the activity isn't recreated. The posture is just another recomposition.
- **The camera across a change:**
  - **Kept:** the centre, zoom, bearing and pitch.
  - **Padding:** the change animates to the new padding, keeping the selected place or route in view.
  - **Folding to the outer screen:** a route or place fitted on the inner screen is re-fitted to the outer screen's padding.
- A text field focused on the inner screen stays focused on the outer screen, with the keyboard shown if it was shown.
- **Continue on the outer screen** (the system's "continue apps on fold" setting) works because the activity survives; nothing to opt in to.

## Platform APIs

`androidx.compose.material3.adaptive` (`currentWindowAdaptiveInfo`, `WindowAdaptiveInfo.windowPosture`, `calculatePaneScaffoldDirective`), which brings `androidx.window` (`FoldingFeature`, `WindowInfoTracker`). Compose previews: `@Preview(device = "spec:width=673dp,height=841dp")` for a vertical hinge, and the `Devices.FOLDABLE` presets. The posture itself is tested with `WindowLayoutInfoPublisherRule` in instrumented tests rather than on a device.

## Copy

None.

## Acceptance checks

1. **Tabletop:** half-folding the unfolded emulator with the hinge horizontal (hinge angle 90°, `adb emu sensor set hinge-angle0 90`, landscape) puts the map on top and the dashboard or open content below. No control sits on the hinge.
2. **Book:** half-folding with the hinge vertical puts the card in the start half and the map in the end half, split at the hinge.
3. **Continuity:** with a place open and the map rotated, unfolding then folding keeps the place, the content stack and the camera. The place is re-fitted to the outer screen. The log shows no activity recreation or style reload.
4. **Guidance:** a guidance session survives fold and unfold, and in tabletop shows the banner on top and the sheet below.
5. **Tests:** an instrumented test with `WindowLayoutInfoPublisherRule` asserts the tabletop and book layouts from a fake `FoldingFeature`.

## Screenshots

On "Parchment_Tablet" (Pixel 9 Pro Fold profile): `light-fold-tabletop-dashboard`, `dark-fold-tabletop-guidance`, `light-fold-book-place`, `light-fold-folded-place` (the same place after folding).

## Dependencies

24b (the adaptive dependency, `configChanges` and the wide layout).

## iOS as built (24d, 2026-12-10)

Branch `feature/native-screens`. Shots in `/tmp/parchment-native/24d/` (`ios-<row>-<screen>-<light|dark>-<before|after>.png`), on a placeholder session with no server, so places show *offline* and the map draws only bundled tiles.

- **Rows** (`lib/layout/LayoutMode.swift`, `ScreenMatrixTests`): `LayoutMode` gains `.landscape`, chosen when the vertical size class is compact or the window is under 480 tall and wider than tall (`isCompactHeight`). `usesCard` is true for `.landscape` and `.wide`; only `.wide` gets the desktop zoom default, the Settings split view and the palette without a keyboard. `CompactWidth` holds the minimum (280), the narrow bound (340), the field minimum (160), `tileColumns` and the narrow compass rule. The root passes `\.isNarrowWindow` beside `\.layoutMode`; `MapStore.layout` replaces the stored `isWide`.
- **Landscape phone:** the iPad card at the leading edge, never wider than half the window (`FloatingSheetMetrics.width(window:layout:)`), with peek, half and full, content pushed into it, Settings presented from it, the layers popover and the card corners for controls. The card stands on the keyboard: it ignores keyboard avoidance and lifts itself by the part of its container the keyboard covers, so search keeps its field and suggestions above the keys. Guidance keeps its banner and cards to a leading column of the card's width; the guidance sheet itself is untouched (14e's agent owns it).
- **Narrow (< 340):** one column of tiles, zoom hidden whatever the setting, the compass only while turned. The search row tightens its gaps to 4 and its sync and account buttons to 44 pt so the field keeps 160 at 280 wide with both showing.
- **Fixed from the before shots:**
  - iPhone in landscape: the phone sheet filled the screen at half and with any content open, and at peek the search row dropped out of view (`ios-landscape-*-before`).
  - iPhone SE: the map attribution sat on the sheet's top corner at peek; it now clears the floating sheet from the first layout.
  - Narrow iPad window: the search field squeezed below 160 beside the sync and account buttons.
- **Not emulated:** Display Zoom (the simulator has no Display Zoom setting, so the zoomed row is covered by the narrow window and the unit tests); a foldable iPhone (no such simulator; it falls into the rows by size). The narrow row was shot once: a windowed iPad mini dragged to about 260 pt with Simulator's resize grip, which is narrower than the supported minimum. In windowed mode `simctl launch` and `simctl ui` hang, so only its dashboard peek was shot. Guidance wasn't shot on either app: starting it needs a server-planned route.

## iPhone Duo (iOS, 2026-12-13)

Apple's foldable (iPhone19,4) has a cover screen and a nearly square inner screen with a fold across it. Branch `feature/iphone-duo`.

**What the SDK gives (iOS 27.1):**

| API | What it reports |
|---|---|
| `View.onHingeChange` (`DeviceHinge`), `UIHingeInteraction` (`UIHinge`) | The pose, `closed`, `partiallyOpen` or `fullyOpen`, and the angle. No rect |
| `GeometryProxy.reservedRegions(kind: .division)`, `UIView.reservedRegions(kind:)` | The fold in the view's coordinates, while it divides the window: a 40 pt band, reported only half open |
| `reservedRegions(kind: .occlusion)` | What the system draws over the app: the cover's camera and status region, also on the inner screen |
| Safe area | Both screens keep an 84 pt trailing column down their full height for the status region |
| Bar items | On the cover, a page's bar buttons move into that column below the status region (`UIVerticalBarEdge`, `verticalBarCompressionBehavior`) |

**What each pose reports:**

| Pose | Screen | Size class | Fold |
|---|---|---|---|
| Closed | cover, 466 × 678 pt, content 382 wide | compact | none |
| Open | inner, 951 × 669 pt in landscape (669 × 951 portrait) | regular | none while flat |
| Partially open, landscape | inner | regular | vertical, x 455.5–495.5: book |
| Partially open, portrait | inner | regular | horizontal across the middle: tabletop |

**Layout** (`lib/layout/Hinge.swift`, `ControlColumn.swift`; read once at the root by `ReservedRegionsReader`):

- **Closed:** the phone layout. The status column belongs to the system's bar, as in Settings and Safari: content stays out of it, and the map's controls stand in it, centred, below the status region (`ControlColumn`). Close is a toolbar item (`SheetCloseItem`), so the system puts it at the top of the same column, above the page's other buttons (*HIG pass* below). Horizontal strips end at the column's leading edge, like the search field and rows, so no item rests under it (`horizontalStrip`). Held on its side one way, the cover puts the status region at the column's foot (window 594 × 432, region from y 384): the controls then stop above it (`ControlColumn.bottom`).
- **Open:** 24b's wide layout. The inner screen is short (635 pt of room), so a wide card shorter than 650 pt rises to two thirds at half instead of a strip. Controls stand in the status column too. Flat, the system reports regular width, pose `fullyOpen` and no division, so `Hinge.division(orCreaseIn:)` stands in a 40 pt crease across the middle of the long side; street view's step buttons and credit start past it, as in book.
- **Book** (half open, vertical fold): the card is the whole leading half up to the fold, less the margins, as on the Pixel Fold. The map's padding, the attribution and the street-imagery peek start past the fold.
- **Tabletop** (half open, horizontal fold): `LayoutMode.tabletop`. The map takes the top half and the card the bottom, full width and pinned at its full height with no drag; the controls stay above the fold. Guidance keeps its own sheet.
- **Folding to the cover:** the size class changes about 250 ms before the window, so the layout reads `phone` for a moment between tabletop (or open) and a sideways cover's `landscape`. A sheet presented then is queued until the scene is back in a window and stays up after its binding is false, so the phone sheet follows a layout that has held for 400 ms when it comes from a card layout (`holdsPhoneSheet(after:)`, `phoneSheetSettle`).
- **Sign-in:** half open, the form keeps to the leading half of a book fold and above a tabletop fold, where the keyboard rises below it (`Hinge.pageRoom`). Flat open it stays centred.
- **Continuity:** the route, the content stack and the camera live in the router and stores, so folding is a re-layout. A place opened flat stays open through book, tabletop and closed.
- **Fallback:** older toolchains (`#if compiler(>=6.4)`) and Mac Catalyst read no hinge and no regions, so every other device keeps 24b and 24d unchanged.

**Shared fixes from the Duo pass, on every iPhone and iPad:**

- **Close:** a real `Button(role: .close)` toolbar item after the page's own buttons, in place of the floating overlay and its `SheetCloseRoom` placeholders. Pages with their own toolbar put it last themselves (`declaresSheetClose`). The place card and the dropped pin keep Close in their own header (`CardCloseButton`), as Maps' place card. The Mac card keeps `PaneBar`'s.
- **Sheets grow before their list scrolls:** on iOS 27 `.presentationContentInteraction(.resizes)` no longer does it, so `sheetDetents` hands the drag to `CardScrollGesture`: lifting a list steps the sheet up one detent (peek, mid, full, as the web's three snap points), a flick goes to the tallest, and pulling down at the top steps one down (`SheetStep`). Covered by `SheetScrollTests` (UI) on seven sheets.
- **Side card margins:** the wide and landscape card stands an even 12 pt from the bottom edge, as from its side; the home indicator's overlap is room inside it (`bottomRoom`), so its content scrolls under the indicator. The card takes only the map's leading edge (`mapPadding`), so raising or lowering it never moves the map or the camera. The street-imagery peek and the attribution use the same margin. The phone sheet still pads the map from below.
- **Place Close on the cover:** the loaded place card's Close stands in the status column beside its title (`ColumnCloseButton`), in line with the bar items the system moves there, rather than in a bar of its own.
- **Settings split view:** both columns stay pinned (`columnVisibility: .constant(.all)`, sidebar toggle removed), and Close is the detail column's last trailing item. It's the only split view in a sheet.
- **Bar button colour:** plain toolbar buttons (Close, Edit, More, Sort, Share, Cancel) draw in the label colour, as the HIG has it for Liquid Glass bars; the root `.tint(Theme.primary)` no longer reaches them. Every plain item goes through `BarItem` (`components/ui/BarItem.swift`), which tints its content `.primary`. A sheet's single confirming action stays a `.confirmationAction` item, which the system fills with the accent.
- **Peeks:** a card's measured peek is its whole header (`SheetPeek`); the phone sheet's keeps its cap under half. A page with a fixed peek (125 pt) and a tall bar, such as a collection's actions, large title, subtitle and search field, grows its peek to the bar's height as measured at half (`SheetStore.noteBar`, `SheetPeek.clearingBar`); a phone detent stops above the home indicator, so it needs no allowance for it.
- **Glass:** the card, the guidance dash and the place, directions and trip sheets use stock `.regular` glass and the system sheet surface (glass at partial heights, opaque at full), not a 70 % background tint or an opaque fill.
- **Dashboard tiles** share one title size: if any title would be cut, all step down to footnote together.

**Not done:**

- Widgets and Live Activities weren't shot. Guidance and sign-in were, closed, open, book and tabletop (`duo-audit/guidance`, `duo-audit/sign-in`): guidance needed no change; in tabletop its banner and dash stay where they are on any wide window (proposal 2).
- In tabletop, sign-in's terms line sits just below the fold until the form is scrolled.

**Proposals** (not built):

1. *Open, list beside map.* On the inner screen, search results, a collection and the library could take a full-height leading column, list and map side by side, the way the Pixel Fold's list-detail pane does, instead of the card.
2. *Tabletop guidance.* Guidance in tabletop: the map and banner above the fold, the summary, lanes and speed panel below it. It needs guidance's sheet to read the fold.
3. *Lookout's bar.* Move Add friend into the "…" menu, or show the title on its own row, so "Lookout" fits a 320 pt card.
4. *Settings in tabletop.* Settings is a system page sheet across both halves; in tabletop it could sit below the fold like the card.
5. *Cover peek.* On the 382 pt cover the dashboard's Home and Work row could drop its add tile into the row's menu, so both places show in full.

**Screenshots:** `~/Documents/parchment-shots/duo-audit/`: `closed`, `open`, `partially-open-book`, `partially-open-tabletop` (every screen); `closed-after`, `after-inner`; `before-*` and `after-*` on iPhone 18 Pro and iPad; `continuity`; `apple-reference` (Settings and Safari on the cover).

**How poses were changed:** there is no command for it (`simctl` has no pose or posture option and `screenConfig power` breaks DeviceHub). DeviceHub's Closed, Partially Open, Open and Rotate buttons appear only while the pointer is over the device, so a script selected the agent's own simulator by name, hovered the device, pressed the button through accessibility, then put the pointer, the selection and focus back.

## iPhone Duo HIG pass (iOS, 2026-12-14)

Branch `design/duo-hig`. It reworks the first Duo pass against Apple's [Designing for iPhone Duo](https://developer.apple.com/design/human-interface-guidelines/designing-for-iphone-duo), [Preparing your app for iPhone Duo](https://developer.apple.com/documentation/technologyoverviews/preparing-your-app-for-iphone-duo) and Tech Talks 111466 (Design for iPhone Duo), 111462 (Raise the bar), 111463 (Adaptive layouts) and 111461 (Prepare your app).

**HIG rules followed:**

| Rule (source) | What the app does |
|---|---|
| "Reserve the top of the vertical axis for primary navigation controls, like Back or Close, followed by prominent actions, like Done" (HIG › Vertical controls). Custom Close takes `cancellationAction`, Done `topBarPinnedTrailing` (111462, developer article) | `CloseItem`, `ConfirmItem` and `CancelItem` (`components/ui/BarItem.swift`) read `toolbarVerticalEdge`. Vertical: Close, then the confirm, then the page's groups. Horizontal: Close at the trailing end (`topBarPinnedTrailing`), the confirm just before it. `BarSlot` holds the mapping and `ButtonRulesTests` guards it. Before, Close was the last `topBarTrailing` item, so the system put it at the bottom of the column under the page's actions |
| "Provide both a title and a symbol for each toolbar item"; "Keep text-based buttons to a minimum" (HIG) | Every bar item has a symbol: Cancel ✕, Save/Done/Add/Send ✓, Edit a pencil (`EditItem` in place of `EditButton`), Now a clock. Titles stay for the overflow menu and VoiceOver |
| "Use the system overflow menu… Reserve the ellipsis symbol for overflow" (HIG) | Page "More" menus are `ToolbarOverflowMenu` (`OverflowItems`, `pageBar(overflow:)`): collection, route, timeline, Lookout, the canvas editor. Before iOS 27 they fall back to a "More" menu |
| "Prioritize frequently used toolbar items… keep… items with badges… visible longer" (HIG) | Page actions take `.high` visibility priority (`BarItem(priority:)`); so do Lookout's Add friend and the dashboard's account button with its badge |
| "Follow the system's vertical layout… don't override the default bar placement" (HIG) | The dashboard's account button is a toolbar item (`dashboardAccountBar`, `axisBehavior(.verticalPreferred)`): on a vertical bar it stands at the top of the side column at every sheet height, and the search field runs to the column. Horizontal bars keep it beside search |
| "Displaying partial content at the edge of a view indicates that there's more" and "only use a scroll edge effect when a scroll view is behind floating interface elements" (HIG › Scroll views) | `horizontalStrip()` for every strip: no fades or masks (departures' gradient mask removed), bleed to the card's edge but stop at the vertical bar; the open Library tab scrolls into view. See `docs/native/design/strips.md` |
| "Prefer the automatic scroll edge effect style" (HIG) | `pinnedHeader()` replaces the permanent hard edge (and its hairline) under the place, directions, trip, line, Library and layer selector titles: soft at rest, hard only once rows scroll beneath |
| "Avoid extreme layout changes as people fold the device" (HIG) | Bars keep one order in every pose; only the axis changes |

**Poses checked** (`~/Documents/parchment-shots/duo-hig/`): closed (cover), open (inner landscape) and book on the Duo; iPhone 18 Pro. In open landscape the card floats at the leading edge, and the system makes bars vertical only along the trailing edge, so its bar stays horizontal with Close last; the dashboard's account button stays beside search there.

**ArrangementView** (`ArrangementView` with `.overlay`, SwiftUI 27.1): evaluated for the map and its card, not adopted.

- It matches the shape of the layout (a primary card over a secondary map, side by side when partly folded). However, it puts the primary on the **trailing** side in book posture and the bottom in tabletop. Our card, Android's and the Pixel Fold's stay on the leading side, so adopting it would move the card across the fold.
- It lays out both views, so the map would resize as the card changes. 24b keeps the map full-screen under a floating card on purpose, so the camera and tiles never move (`mapPadding`).
- The card is a sheet on phones and a custom overlay on wide windows, with detents, drag and the Mac pane. `ArrangementView` is a layout container and gives none of those, so `Hinge`, `LayoutMode` and `ControlColumn` would all remain.
- It should be revisited if the card moves to the trailing side to match Apple's convention. That move is a product decision for the root layout (`AppView`), which this spec lists as a hot shared file.

**Apple Maps reference:** the iOS 27.1 simulator runtime ships no Maps.app. The 27.0 runtime's Maps installs on a 27.1 Duo but exits at launch: `MapsDesign.framework` lacks a symbol it needs. No Maps imagery of the Duo was published in the HIG, the developer article or the Tech Talks. The bar rules come from the HIG's diagrams and Mail, Notes, Clock, Fitness and Podcasts examples (`duo-hig/reference/`).

**Leftovers** (branch `fix/duo-leftovers`, `~/Documents/parchment-shots/duo-leftovers/`):

- **Strips stop at the vertical bar.** On the closed cover, Library's tabs and the dashboard's Home and Work ran under the card's toolbar column at rest. `horizontalStrip()` now keeps the strip inside the side safe area and clips only its sides, so it ends at the column's leading edge, in line with the search field. Its last item still scrolls fully into view.
- **Lookout's title fits.** Visibility priority alone didn't help: the system truncates the inline title rather than fold an item into the overflow menu, even with a high-priority `.largeTitle` item. Below 360 pt, while sharing gives Lookout an overflow menu, Add friend moves into that menu, leaving Back, "Lookout", the menu and Close. Wider cards, the iPhone and the cover's vertical bar keep Add friend.
- **Poses shot:** closed (portrait and sideways), open landscape, inner portrait (Open, then Rotate Right) and tabletop (Partially Open in portrait), plus the iPhone 18 Pro with the place card at half, full and scrolled halfway.
- **How poses were changed:** DeviceHub's pose and rotate buttons take an accessibility press (`AXPress` on the button whose description is Open, Partially Open, Closed or Rotate Right, in the window titled with the simulator's name). That needs no focus, pointer or click, and works where a click on Rotate didn't.
- **Still open:** the dashboard's "Collections" tile title truncates even at footnote size in the 320 pt card (inner portrait), which is tile density. Guidance and sign-in weren't re-shot.

## Android as built (24d, 2026-12-10)

Branch `feature/native-screens`. Every row was shot on one 7.6" fold-in emulator (`P24d_Fold`, API 36.1, hinge sensor and device states from `config.ini`), with `wm size` / `wm density` for the phone rows, user rotation for landscape and tabletop, and `adb emu sensor set hinge-angle0` for the postures (`android-<row>-<screen>-<light|dark>-<before|after>.png`).

- **Rows** (`lib/layout/ScreenLayout.kt`, `ScreenLayoutTest`, 10 tests): `screenLayout(width, height, hinges, tabletop)` picks the row from the window and WindowManager's posture alone. `LayoutMode` gains `Landscape`, `Cover` and `Tabletop`; `wide` stays medium and expanded (desktop corners, zoom default, large Settings), and the new `floating` adds `Landscape`. A cover screen is under 480 dp on its long side and under 1.4:1. A horizontal hinge that's half-opened or separating is tabletop; a vertical separating hinge is book posture (dual screens too), at least medium width. A flat fold with no separating hinge is the 24b wide layout.
- **Root:** `rememberScreenLayout` (`components/shell/WindowLayout.kt`) reads `currentWindowSize()` and `currentWindowAdaptiveInfo().windowPosture` (`hingeList`, `isTabletop`), converts the hinge to dp, and provides `LocalScreenLayout` beside `LocalLayoutMode`. The posture is a recomposition: `configChanges` already keeps the activity, so the navigator, content stack, search and camera survive fold, unfold, rotation and resize. The debug extra `--es posture book|tabletop` fakes a hinge across the middle for emulators that can't fold.
- **Hinge avoidance:** `rememberFloatingCard()` (`BottomSheet.kt`) gives the card's start (clear of the cutout in landscape), width and the map's clear start. In book posture the card is exactly the start half less the margins and the map's start padding is the hinge's end edge; controls stay in the end corners, so nothing crosses the hinge. The attribution sits past the card.
- **Tabletop:** every `BottomSheet` pins its three detents to the hinge's bottom edge at full width and stops dragging (no anchored drag, nested scroll, expand/collapse actions or back-to-peek). The map's bottom padding is the window below the hinge's top edge, and street view, layers and locate sit in a row on the map's side of the hinge. Guidance's sheet is a `BottomSheet`, so it lands below the hinge with no guidance changes.
- **Cover:** `CoverLayout` shows the map, the compass and the search field as one button beside Locate. The button brings up the phone layout on the cover screen with the dashboard at full (an app can't move itself to the inner screen); folding back to a non-cover window resets it.
- **Landscape phone:** the floating card at the start, at most half the window, with the card corners for the controls.
- **Narrow:** tiles in one column below 340 dp, zoom hidden and the compass only while turned. The search row measures itself: below 316 dp (a 340 dp window less its insets, or book posture's card) it drops the Ctrl K keycap and tightens its gaps to 4 dp, keeping the field at 160 dp. Tile labels stay on one line and shrink to ¾ size before they'd break mid-word, as on iOS. Freeform windows may go down to 280 × 320 dp.
- **Fixed from the before shots:** the 300 dp search field cut to "Sear" by the keycap; the phone sheet filling a landscape phone; a 260 × 300 dp cover screen showing the whole app with its sheets; book posture's 360 dp card running up to the hinge; tabletop's sheet ignoring the hinge; "Collections" breaking mid-word in a 308 dp card.
- **Not checked:** the folded state on the emulator (its hinge closes but the display stays the inner one, so the folded row was shot at the outer screen's size by `wm size`); a real flip phone or Surface Duo (the cover and dual-screen rows rest on the unit tests and the faked hinge); the instrumented `WindowLayoutInfoPublisherRule` test in acceptance check 5 (not written; the pure tests cover the row choice); guidance in any row (needs a server route); a launch straight to half on a landscape phone opens at peek, though dragging reaches half and full.

---

# Phase 24e · Guidance dash (iPad and Android tablets)

14e specs the dash for both apps and lists it as not built on either; this phase builds it. It clones `components/guidance/layouts/GuidanceDashLayout.vue` and its pick in `views/guidance/Guidance.vue`.

## When it applies

- **The web's rule:** it picks the dash whenever it isn't on a phone (`isMobileScreen` false, width ≥ 768).
- **The apps follow the web,** not 14e's "in landscape" note: regular width on iPad, and medium or expanded width on Android, in either orientation. A portrait 13-inch iPad is 1032 pt wide, and the web would give it the dash.
- **14e's *Platform differences* line** is updated to this rule when 24e is built.
- **"Roomy"** (`height >= 600`) selects the larger sizes: the banner's `dash` sizes, `SpeedPanel`'s `dash` sizes, and large map buttons. A short window (an iPad in a short Stage Manager window, an Android desktop window under 600 dp tall) gets the column without the large sizes.

## Layout

Over the full-screen map:

- **The column:** at the leading edge, `min(416, 44% of width)` pt/dp wide (26 rem), inset by the leading and top safe areas plus 16. From the top:
  1. **The banner** (`InstructionCard` → `ManeuverBanner`): 14e's banner with the `dash` sizes when roomy. 14e's issue 8 notes the web never passes `dash` to `GuidanceEta` and `FreeRoamSummary`; the apps match the web, so they don't pass it either.
  2. **The hazard chip and signal-lost chip**, centred in the column.
- **The sheet:** the guidance sheet (`GuidanceSheet`) sits in the same column, aligned to its leading edge and as wide as the column. Its ceiling is the banner's bottom (`:ceiling="bannerBottom"`): expanding it never covers the banner.
  - **Speed panel:** the `SpeedPanel` sits above the sheet in its `above` slot, with `dash` sizes when roomy.
  - **Presentation:**
    - iOS: the sheet is the floating card from 24b, holding 14e's sheet content (summary at peek, menu expanded), not a system sheet.
    - Android: 24b's floating card holds the same `GuidanceSheet` content.
  - **Heights:** the same as 14e: peek is the summary, and expanded opens the menu panel up to the ceiling.
- **The road-name pill** (`RoadNameLabel`) sits under the puck, centred in the map area right of the column.
- **Map buttons** (`GuidanceMapButtons`) at the bottom trailing corner, inset by the safe areas plus 16, large when roomy.
- **Map padding:**
  - Leading: the column's trailing edge, which the web measures as the `guidance-column` obstruction.
  - Bottom: zero.
  - The puck sits in the centre of the area right of the column, at 14e's vertical position.
- **The rail and the dashboard card** are hidden: guidance is immersive (02).
- **Transit guidance (14g):** its stage cards, live timeline and station steps live in the same sheet; nothing moves to a second column.
- **Foldables (24d):**
  - Tabletop: the phone layout's banner and map go on top, and the sheet below.
  - Book: the column fills the start half.

## Behaviour

- Identical to 14e and 14g; only the arrangement changes.
- **Switching live:** a window that crosses the breakpoint mid-guidance changes layout without restarting guidance, re-routing or losing the open menu panel.
- **24a applies:** the banner's announcements, its large content viewer, and the map buttons' names.
- **24c applies:** Esc closes an open menu panel. No other guidance shortcuts.

## Platform APIs

- **iOS:** `views/guidance/GuidanceView.swift` picks `GuidancePhoneLayout` or `GuidanceDashLayout` (new, `components/guidance/layouts/`) by `horizontalSizeClass`, with `verticalSizeClass` / the window height for roomy.
- **Android:** `views/guidance/Guidance.kt` picks by `currentWindowAdaptiveInfo().windowSizeClass`, with the height for roomy.
- **Both:** the column width and roomy test are pure functions in `lib/guidance` with a test, mirroring the web's `w-[min(26rem,44vw)]` and `height >= 600`.

## Copy

None. Every string comes from 14e and 14g.

## Acceptance checks

1. **iPad (landscape and portrait full screen) and Android expanded / medium:** guidance shows the leading column with the banner on top and the sheet below it. The sheet never rises over the banner, and the road-name pill is centred in the map area right of the column.
2. **Roomy:** at ≥ 600 pt/dp tall, the banner, speed panel and map buttons use their large sizes. In a short Stage Manager window they don't.
3. **Switching:** narrowing the window mid-guidance switches to the phone layout. The session, the current maneuver and any open menu panel are kept, and widening switches back.
4. **Transit guidance:** a transit trip in the dash shows its stage cards and live timeline in the column's sheet.
5. **Foldables:** tabletop shows the banner and map above the hinge and the sheet below. Book puts the column in the start half.
6. **Tests:** the column width and roomy functions pass the web's values (for example 1366 × 1024 → 416 and roomy; 900 × 500 → 396 and not roomy).

## Screenshots

`light-guidance-dash`, `dark-guidance-dash`, `light-guidance-dash-portrait`, `light-guidance-dash-menu`, `light-guidance-dash-transit`, `dark-guidance-dash-tabletop` (Android). Shoot with `--simulate` / `--es simulate`, as 14e's screenshots are.

## Dependencies

24b, 14e and 14g.

## 24e as built (2026-12-10)

Branch `feature/native-guidance-dash`. Both apps clone `GuidanceDashLayout.vue` in a new `components/guidance/layouts/GuidanceDashLayout` (Swift and Kotlin), fed the existing guidance pieces; nothing was forked.

- **When:** the wide layout (`LayoutMode.wide` on iOS, `LocalLayoutMode.current.wide` on Android), in either orientation. The phone layout is unchanged.
- **Pure metrics** (`lib/guidance/GuidanceDash`, tested on both: `GuidanceDashTests`, 6; `GuidanceDashTest`, 6): `columnWidth` = min(416, 44 % of the window), the content width inside the leading safe area plus 16, `isRoomy` at 600 tall, and the open card's height (`expandedHeight`): from 16 above the bottom safe area up to 20 under the banner and its chips, at least 160, and at most 60 % of the window for Search, Parking and Docks, as `GuidanceSheet.vue`'s `MAP_PANEL_SHARE`.
- **Column:** the phone's whole banner stack (banner or transit stage card, station steps, run picker, approach panel, hazard and signal chips, offers, dock card) at the top; the card at the foot with the speed panel above it, hidden while open. The open card's ceiling is the bottom of that whole stack, so it never covers the chips.
- **Card:** the phone's guidance sheet content (`GuidanceSheet` on iOS, the shared sheet body on Android), so the summary, menu, live timeline and panels are the same. iOS: 24b's glass card (26 pt corners, opaque under Reduce Transparency) with a grabber that opens and closes the menu, a drag from its top 56 pt, Expand/Collapse for VoiceOver and Escape. Android: `surfaceContainerLow`, `shapes.extraLarge`, tonal elevation 1, opened by tapping the summary, a vertical fling or the expand/collapse semantics actions; predictive back closes it.
- **Sizes when roomy:** new default-off parameters, the web's values: the banner (`dash`: 64 icon, 52 distance, 26 road, larger Then row and lanes), `SpeedPanel` (`dash`) and `GuidanceMapButtons` (`large`: 64 pt on iOS, 56 dp on Android).
- **Framing:** `MapStore.guidanceLeadingInset` (iOS) and `MapCanvasState.guidanceStartPadding` (Android) carry the column's end edge; the guidance camera, Overview, arrival and the panels' result fits frame beside it, top at the safe area and bottom clear of the road-name pill. The road-name pill is centred in the map beside the column; the attribution sits just past it.
- **Esc (iOS):** `CommandStore.immersiveEscape` lets guidance close its menu from the Esc hotkey on either layout. Android's Esc already arrives as back.
- **Switching:** iOS keeps the session, camera and open menu across a rotation and size-class change (the menu state lives in `GuidancePanels`). Android checked by narrowing the window to 550 dp mid-guidance and back: phone layout with the menu still open, then the dash again, same activity.
- **Checked** on an iPad Pro 13-inch (M5) simulator, iOS 26.2 (1032 × 1376 pt) and a Pixel Tablet-size emulator, API 36.1 (1280 × 800 dp), with real plans through a no-auth proxy and the debug simulators (`-simulate` / `--es simulate`): drive, walk and park-and-ride transit, portrait and landscape, light and dark, menu open. The puck and pill land at the centre of the map beside the column (iPad landscape 894 pt against 896 expected; Android 845 dp against 848; Android portrait, medium, 575 against 576). Screenshots in `/tmp/parchment-native/24e/`.
- **Fixed in the design pass:** the open card covered the hazard chip until the ceiling took the whole banner stack.
- **Not checked:** transit waiting and riding stage cards in the dash on iOS (the replay didn't reach them; Android's waiting stage was shot), a short Stage Manager or desktop window (not roomy), foldable postures (24d's), and a side-by-side against the web's dash (no web dev server was run). On the iPad simulator about half the launches died within 5 s in `MapCanvas.Coordinator.mapView(_:regionIsChangingWith:)` called off the main thread from MapLibre's wake queue; it predates this phase (another session's report at 19:58) and needs its own fix.

---

## Native design

- **iPad card:**
  - **Look:** Apple Maps on iPadOS 26. One Liquid Glass card at the bottom-leading corner, rounded 26 pt, with the system grabber at its top edge and a soft shadow.
  - **Toolbar:** content pages keep the phone sheet's bar: back (leading) and Close (trailing).
  - **Motion:** height changes use the system's `.smooth` spring (none under Reduce Motion). Content pages push inside it (00c).
- **Android card and rail:**
  - **Look:** Google Maps on tablets. The `NavigationRail` sits on `surface`; the floating card is `surfaceContainerLow` with `shapes.extraLarge`.
  - **Motion:** height changes follow the M3 standard spatial spring; content inside uses 00c's transitions and predictive back.
  - **Colour:** every colour comes from the scheme (00c).
- **Controls on wide layouts:** the same buttons as on phones, in the desktop corners. The zoom pair is one vertical capsule split by a hairline, as Maps' and Google Maps' zoom controls are.
- **Focus rings and hover:** system only on iPad. On Android, M3 states, plus the one custom outline for surfaces over the map.

## Platform differences

- **Foldable postures:** Android only; UIKit has no posture API.
- **Navigation rail:** touch tablets have none on either app: the floating bottom-start card (24b *as built*) is the navigation surface, as on iPad. Android's desktop layout (24g *Android desktop layout*) adds a navigation drawer and rail where a pointer drives the window.
- **Large content viewer:** iOS only. Android keeps `contentDescription` on capped elements instead.
- **Reduce Transparency and Button Shapes:** iOS only; Android has no such settings.
- **Increase Contrast:**
  - **iOS:** system colours and glass adapt.
  - **Android:** the app regenerates its non-Wallpaper accent schemes at the system contrast level (API 34+).
- **Discoverability:**
  - **iPad:** the ⌘-hold overlay and the iPadOS 26 menu bar.
  - **Android:** the Meta+/ helper.
  - **Web:** an in-app hotkeys menu (`h`), which the apps replace with the system surfaces.
- **Command palette:** built in 24f, not skipped. It appears where a keyboard makes it useful (iPad with a keyboard, Android tablets, Chromebooks and desktop windows) and is hidden on phones.
- **Single-letter hotkeys** become ⌘/Ctrl combinations, except `/` and Esc.
- **Breakpoint:** the web switches at 768 px; the apps use the platform's size classes.
- **Settings on wide layouts:** list and detail on iPad and Android expanded. The web keeps its single-column dialog.
- **Layers on iPad:** a popover; on Android the same floating card as the other map sheets on wide layouts.
- **Increase Contrast on Android:** the accent schemes aren't generated by material-color-utilities (they're the web's tokens), so the contrast level moves secondary text toward primary text and darkens outlines instead of regenerating the scheme.
- **Multiple windows:** any number on iPad and Mac, each independent (24h); Android keeps one; the web supports any number of tabs.
- **Accent tint under Increase Contrast (iOS):** the tint is raised to 4.5:1 on the system background; Android regenerates its schemes at the system contrast level instead.
- **Voice Control's second name for the compass** is "Compass" (`settings.mapSettings.controls.compass`): there's no key for "North".
- **Dashboard grids at accessibility sizes:** iOS drops from two columns to one (it never had four).

## Android as built (24a, 24b)

- **24a · Labels and semantics.**
  - Sheets and the Settings dialog set `paneTitle` (the content sheet's from its view's `SheetHeader`, the dashboard as *Dashboard*) and expose the system `expand` / `collapse` actions instead of custom ones. Drag handles are cleared from the tree; the sheet carries their actions.
  - Directions stops have *Move up* and *Move down* (`general.moveUp` / `moveDown`), and an empty stop field is named From or To.
  - Polite announcements (`components/ui/ScreenReader.kt`): `search.results.count` (or `directions.noResults`) when a search finishes and `directions.tripCount` when trips load. The guidance banner's distance is a polite live region.
  - Not done: a full row-by-row merge audit of every list (rows that were already `clickable` merge on their own), `traversalIndex` focus return after closing a view, and a `stateDescription` for the sheet's height. TalkBack infers expanded or collapsed from the actions.
- **24a · The map.** `components/map/accessibility/MapAccessibilityLayer.kt` sits over the canvas in `AppRouterView`, with `traversalIndex` 1 so it reads after the sheets.
  - **Elements:** 48 dp targets for the selected place (its name, which `MapSelection.label` now carries), trip stops (From / To), search results (with a *Directions* custom action), saved places and transit vehicles. It replaces `TransitVehicleTargets`.
  - **Grouping and order:** each kind is a traversal group with a `paneTitle`. They're ordered and capped at 30 by `lib/map/accessibility/MapFeatureOrder.kt` (tested), rebuilt on camera idle, and only inside the area no sheet or panel covers.
  - **The map node** is named `map.title` and has zoom in and out, the four pan actions (a third of the view), reset north when turned, locate, and `scrollBy` for TalkBack's scroll gestures.
  - Not built: recents and friends as elements, and cluster counts.
- **24a · Text size.**
  - The search row and the dashboard peek grow with the font scale (`rememberSearchHeight`).
  - From 1.5× (`LARGE_TEXT_SCALE`), the dashboard's tiles drop to one column, the sync chip shows only its icon, and the directions toolbar wraps (`FlowRow`).
  - Route bullets and the guidance banner cap at 1.5× through `CappedFontScale`; bullets grow their box with the glyph.
  - Stop fields use a minimum height instead of a fixed one.
- **24a · Display settings and contrast.**
  - `lib/color/Contrast.kt` ports the web's helpers with its test cases. `AccentContrastTest` checks every accent, light and dark, plus the M3 baseline as the Wallpaper stand-in: filled-button text at 4.5:1, secondary text on `surfaceContainerLow` and `surfaceContainer` at 4.5:1, control glyphs at 3:1, and high contrast raising secondary text to 7:1.
  - **Secondary text failed 4.5:1** in every light accent (4.05–4.15). `onSurfaceVariant` and `secondary` are now darkened just enough (Parchment `#7A7671` → `#6F6C67`). The web's `--muted-foreground` has the same gap (web follow-up).
  - `rememberSystemContrast()` reads `UiModeManager.getContrast()` on API 34+ and applies `ColorScheme.atContrast`. Reduce Motion and bold text were already followed (00c, system fonts). High-contrast text was shot.
- **24a · Targets.** The compass gets a 48 dp hit area around its 40 dp disc. The directions toolbar's 32 dp icon buttons get 4 dp of side room, so neighbouring 48 dp targets don't clip each other to 40.
- **24a · Guidance.** `GuidanceStore.silentPrompts` emits each prompt the muted voice would have spoken (tested both ways). `GuidanceAnnouncer` reads them through a hidden assertive live region while TalkBack is on, so nothing is heard twice.
- **24a · Automated checks.**
  - `androidTest/.../AccessibilityChecksTest.kt` runs the Accessibility Test Framework (`AccessibilityValidator` through the Compose rule's validator, errors fail) and a "no unnamed clickable" walk over: dashboard at peek and full, search results, a place, directions with results, Settings root and the layers sheet. Each is opened by launch extras with a placeholder session.
  - `AccessibilityHarnessTest` proves the checks fail an unnamed 20 dp button, so the suite can't pass vacuously. Under Robolectric ATF reports Compose content as *not evaluated*, so these are instrumented.
  - **Known false positive, suppressed with its reason:** a list row scrolled to a pixel at the screen edge.
  - **Results:** all pass on a Pixel 8-size API 35 phone at default size and at font scale 2.0 with display size 546 dpi, and on a Pixel Tablet-size window. The touch-target, drag-handle and stop-field fixes above came out of these runs.
- **24b · Floating sheet, not a side panel** (design change during the build, matching iOS).
  - **The card:** on medium and expanded windows every map sheet (dashboard, content, dropped pin, map tools) is the phone's `BottomSheet` drawn as a floating card. It's 360 dp wide (less in a window too narrow for it: `floatingSheetWidth`), anchored bottom-start with 12 dp margins, `shapes.extraLarge` and `surfaceContainerLow`. It keeps the phone's detents, gestures, nested scroll, predictive back and `NavDisplay` stack.
  - **Heights:** at its peek it's the search row with the sync and account controls. It grows upward to half and full, its foot fixed above the margin, re-measured each frame with a `layout` modifier.
  - **Camera padding:** at its peek the card covers the foot (bottom padding, as on phones). Raised past it, the card covers the start column, so `MapCanvasState.startPadding` becomes its end edge plus the margin and the camera centres beside it. Fitting, the visible centre, the visible bounds and the accessibility layer all read it.
  - **Controls:** zoom and compass at the top end; street view, layers and locate at the bottom end, as the web's desktop. Attribution and street imagery's peek sit just past the card at the bottom start.
  - **Rail dropped:** a rail beside a bottom-start card would sit on the same edge, eat 80 dp of map on every tablet, and repeat the dashboard's Navigation tiles. iOS has none, so the dashboard card stays the navigation surface on both. Desktops get one: see 24g *Android desktop layout*.
- **24b · Zoom.** `ZoomControl` is one 48 dp-wide capsule split by a hairline. Appearance → Map controls → Zoom (Always / Never) is synced as `app.map.zoom`; unset, it follows the layout (`ZoomVisibility`, tested). It shows on phones only when chosen.
- **24b · Settings.** On wide layouts it's a large dialog (90 % of the window, up to 1040 × 800 dp, `settingsDialogSize`, tested).
  - **Two panes:** where they fit (`calculatePaneScaffoldDirective`), it's a `ListDetailPaneScaffold`: the list beside the open page, Account until one is picked, and the page's back hidden at the root.
  - **One pane:** where they don't, the pages stack as on phones. The scaffold navigator opened on the page pane in a one-pane directive, so it isn't used there.
  - The Zoom row is in Appearance.
- **24b · Windows.**
  - The manifest adds `density|keyboard|keyboardHidden|navigation` to `configChanges` (orientation and size were already there), `resizeableActivity` and `<layout minWidth=360dp minHeight=480dp>`. Insets use `safeDrawing`, which includes the caption bar.
  - **Checked:** resizing a freeform window live across the breakpoint kept the same activity record and process. That run caught chrome visibility being remembered from the first layout, now fixed.
  - Multi-instance isn't enabled.
- **Design pass** (`/tmp/parchment-native/24-android/`). There was no local server, so the shell ran on a placeholder session against an unreachable server: no tiles beyond the bundled ones, and offline states in place of results.
  - **Phone:** 200 % text and largest display (dashboard, place, trip results), high-contrast text, dark.
  - **Tablet:** peek, half and full in landscape (expanded), portrait (medium), a split-screen-sized window and a desktop-sized freeform window, plus place, Settings (both widths, light and dark) and layers.
  - Split screen was shot as a freeform window resized to half the display, not the launcher's split.
  - **Fixed after shooting:** the search field squeezed by the sync chip (phone 200 % and the 360 dp card), tiles breaking mid-word, medium Settings opening on a page, and controls missing after a live resize.
- **Not checked:** a live TalkBack, Voice Access or Switch Access walk (checks 3, 4, 9 and 11 by hand). Predictive back gestures on the card by hand. Guidance announcements on a device. A real fold. Google Maps on tablet, which isn't installed on the emulator, so the comparison was from memory of its layout.


## Android as built (24c, 24f)

Branch `feature/native-android-keyboard`. Design pass in `/tmp/parchment-native/24cf-android/`, on a Pixel Tablet-size emulator (2560 × 1600, 320 dpi) with its built-in keyboard, light and dark, on a placeholder session with no server.

- **24c · The table.** `lib/shortcuts/AppShortcuts.kt` holds 24c's table as data (`APP_SHORTCUTS`, `matchShortcut`, `listedShortcuts`, `keycaps`, tested). Meta+/ lists it in two groups, Map and Navigation, beside 18c's undo group; Ctrl+K is left out where the palette isn't offered. Ctrl+= also answers to Ctrl++ and the keypad's +.
  - **Handling:** through the activity's `dispatchKeyEvent` and `KeyShortcuts` (18c's dispatcher), not a root `onPreviewKeyEvent`: it sees keys before any focused view, and the dispatcher now tells handlers whether a field takes input, so Ctrl and Alt chords fire while typing and `/` doesn't. `components/shell/AppShortcutHandler.kt` runs the shell's actions; the map screen runs Layers and Ctrl+Alt+S (peek ↔ half, or full where a view has no half). Ctrl+D runs the open place's *Directions here* command, else opens Directions. Immersive routes take none.
  - **Esc** isn't matched: Android's key map turns an unhandled Esc into back, so every sheet, page, dialog and the palette already close on it through predictive back's handlers. Alt+← calls back the same way.
- **24c · Focus.** `Modifier.focusOutline()` (`components/ui/PointerAndFocus.kt`) draws the 3 dp `secondary` ring 2 dp out, only in keyboard input mode, on the map controls, zoom buttons, compass, dashboard tiles and the palette keycap. The map element is focusable with the ring drawn inside the screen edge; arrows pan a tenth of the view, Shift+←/→ turn 15°, Shift+↑/↓ tilt 10° (`lib/map/MapKeys.kt`, tested).
  - Tab follows Compose's default order: through the card, then the map controls (Shift+Tab reaches them first). With no rail (24b), regions aren't separate focus groups.
  - In the search field, Esc clears the query and then leaves search; ↓ moves into the suggestions.
  - **Keyboard launch:** with a hardware keyboard and no routed launch, the cursor rests in the search field without opening search (`SearchSession.focusQuietly`); the first key typed opens it.
- **24c · Pointer.** `HoverTooltip` (M3 `TooltipBox` + `PlainTooltip`) names layers, locate, zoom, compass and the keycap on hover, long-press and keyboard focus. Rows keep `clickable`'s hover layer.
  - **Row menus:** `RowMenuState` (`components/ui/RowMenu.kt`) opens a row's existing ⋯ `DropdownMenu` from the button, a long-press on the row, or a secondary click at the pointer, offset from the button. On collection, route, saved trip, canvas, bookmark, layer and layer group rows. Recents have no menu, so get none.
  - **Map:** MapLibre Android already zooms one level per wheel notch about the pointer (`MapGestureDetector.onGenericMotionEvent`, read in the fork's source); nothing added.
  - **Trackpad scrolling**, now *Mouse and trackpad* covering the whole scheme (see the iOS 24c table; Classic's secondary and Ctrl drags turn and tilt) (Settings → Appearance → Map controls, branch `feature/android-pointer-gestures`): *Moves the map* (`pan`, the default, as macOS and ChromeOS) or *Zooms the map* (`zoom`, as the web's scroll zoom). Stored on the device as `trackpadScroll` in the map settings; the web has no such key, so it doesn't sync. iOS can share the keys `settings.mapSettings.controls.trackpadScroll` and `.trackpadScrollValues.pan` / `.zoom`. Shown when a mouse or trackpad is attached, with a hardware keyboard, on a medium or wider window, or on a laptop. The row is a stock M3 `ListItem` with a two-option `SingleChoiceSegmentedButtonRow`, default colours and metrics, under the Map controls section.
    - **Mapping** (`lib/map/PointerZoom.kt`, tested): a mouse wheel always zooms; a trackpad's two-finger scroll pans or zooms as set; pinch always zooms (MapLibre's scale gesture); click-and-drag always pans.
    - **Wheel rate:** `MapInputView.onGenericMotionEvent` takes `ACTION_SCROLL` from MapLibre, which zoomed a whole level per notch. It uses GL JS's curve, `log2(2 / (1 + e^(−|d|·rate)))` with a notch as 100 px: rate 1/450 for a wheel (about 0.15 levels a notch, proportional for high-resolution wheels, under a level per event however fast the spin) and 1/100 per dp for a trackpad. Each event moves the camera at once, so nothing queues to overshoot. Checked on a 2560 × 1600 emulator: 0.151 levels a notch, 0.85 for a 10-notch event (MapLibre's own handler zoomed 10), 0.04 for a quarter notch.
    - **Holding the point:** zoom about the centre, then `scrollBy` the coordinate that was under the pointer back to it. `CameraUpdateFactory.zoomBy(levels, Point)` re-centres on the point instead, so it isn't used. 3 notches in and 3 out returned the centre to 7 decimals. Off the globe, or past 85°, it zooms about the centre instead. Pointer zooms and pans count as user gestures, so they stop following your location.
    - **Trackpad input:** Android 14+ sends a two-finger scroll as one fake finger with `CLASSIFICATION_TWO_FINGER_SWIPE`; *Moves the map* leaves it to MapLibre's drag (with fling), *Zooms the map* takes the stream and zooms about where it started, fingers down zooming in. A scroll event from a `SOURCE_TOUCHPAD` device (ChromeOS) pans by `scaledVerticalScrollFactor` px per unit, or zooms at the trackpad rate. Ctrl+drag turns and Shift+drag tilts with a mouse (`MapInputView.onModifierDrag`, 0.36° per px). Right-click on the map was already 10d's menu.
  - **Sheets:** a wheel scroll over a sheet scrolls its list and never resizes it: the sheet notes the pointer's `Scroll` events and its nested scroll skips them.
- **24f · Palette.** `lib/command/` ports the web's model, `fuzzyFilter`, `command-usage` and `groupByCategory`/`groupByContext`, with the web's tests; `paletteSections` builds contextual, Frequent and category groups as `CommandPalette.vue` does. `stores/command/CommandStore.kt` holds contextual commands, uses (`parchment-command-uses`, device-only, as on the web) and whether the palette is open.
  - **Matching:** prefix, word start, substring, then letters in order within one word, as Settings search does; fuzzysort lets letters span words, which matched "theme" in "switch between metric…".
  - **Commands:** Search, Ask (when offered), Go to page, Toggle theme, Update theme color (swatches), Map projection, Map style, Keyboard shortcuts (opens Meta+/'s helper), Change language (Android 13+), 3D buildings, terrain and objects, Shadows, HD roads, Map labels, Map controls (zoom, compass, street view), Place icon style, North-up snap, Grid snap, Units, Sign out (asks first). Not offered, as the apps lack them: map engine, UI style, corner radius, camera control, indoor maps, battery saver.
  - **Place commands:** Directions here (Ctrl+D), Directions from here, Call, Open website, Share, Suggest an edit, under the place's name. Make a reservation isn't registered yet.
  - **Surface:** an overlay in the app's own window, not a `Dialog`: a 32 % `scrim` that closes it on tap, then a centred `surfaceContainerHigh` panel (`shapes.extraLarge`, up to 640 dp, 10 % down the window), the field, then the list. Rows are 48 dp minimum with the shortcut's keycaps right-aligned in `outline` caps. ↑/↓ move a highlight (hover moves it too), Enter runs, Tab completes into an argument, Backspace on an empty argument goes back, Esc and predictive back go back a level and then close, Ctrl+K closes. Settings results (up to 8) follow the commands once something's typed and open the page at its section.
  - **Modality without a window:** while it's open the palette holds the keyboard (`KeyShortcuts.hold`), so no app shortcut and no Ctrl+Z undo runs and every key goes to its field, as a dialog's window would get them. TalkBack stays inside it: the overlay is a traversal group, and the router clears the semantics of everything behind it (`clearAndSetSemantics`) until it closes. It's drawn after the notices, so nothing sits over it. Settings opens in its own window and takes the keys while open, so the palette can't open beneath it.
  - **Checked** on an API 36.1 phone emulator signed in with a placeholder session: with the palette open, the accessibility tree held only its 16 nodes and none of the 10 behind it; "set" typed straight after Ctrl+K landed in the field; Ctrl+D didn't open Directions. A live TalkBack walk wasn't conclusive: injected swipes reached the scrim as taps, and with TalkBack on, Ctrl+K opened the system's shortcut list. Shots in `/tmp/parchment-native/polish/after-palette-android-*`.
  - **Search step:** the dashboard's own suggestion list (frequents, categories, recents, places, Ask, the offline notice) over the palette's query; Enter runs a full search, Tab asks when Ask is offered.
  - **When it shows:** a hardware keyboard, a medium or wider window, or `FEATURE_PC`; Ctrl+K and the card's Ctrl K keycap are absent otherwise.
- **Tests:** `AppShortcutsTest` (9), `FuzzyFilterTest` (6), `CommandUsageTest` (6, the web's cases), `PaletteSectionsTest` (5, including the web's grouping cases), `MapKeysTest` (2).
- **Not checked or not built:**
  - Hover states and right-click menus weren't shot: adb can't send hover or secondary-button events. Trackpad pinch, rotate and two-finger pan weren't tried (no trackpad on the emulator); a ChromeOS or desktop-windowing device wasn't run.
  - Ctrl+Enter's secondary action and the palette's offline-only command filter aren't built. There's no exit animation (the overlay goes at once).
  - Focus returning to the row that opened a view (check 4) isn't built.


# Phase 24f · Command palette

The web's palette (`components/command/CommandPalette.vue`, `services/command/command.service.ts` and `commands/*`, `composables/command/useContextualCommands.ts`, `stores/command/command.store.ts`, `lib/command/chip-rows.ts`, `lib/fuzzy-filter.ts`) cloned as a native search-and-command surface. Port the command registry and its tests as data and pure logic (`lib/command/` on both platforms) so the palette, the menus and the shortcut table (24c) share one list.

## When it's available

- **Shown** when a hardware keyboard is attached (iOS: `GCKeyboard.coalesced != nil`, observed via `GCKeyboardDidConnect`; Android: `Configuration.keyboard == KEYBOARD_QWERTY` and `hardKeyboardHidden == NO`), or the window is regular width / medium-expanded, or the app runs on ChromeOS (`PackageManager.FEATURE_PC`) or in a desktop window.
- **Hidden on phones** without a keyboard: no ⌘K/Ctrl+K handler, no menu item, no entry point. A phone with a Bluetooth keyboard gets it (the keyboard rule above).
- **Entry points:** ⌘K / Ctrl+K; iPad's menu bar (`navigation.title` menu); Android's keyboard shortcuts helper; on tablets, a search-field accessory button in the card. Never a floating button.

## Behaviour (clone of the web)

- One text field with fuzzy filtering (`fuzzy-filter` port with its tests) over: commands (global and contextual for the current route/place), places (search results as you type, same debounce and abort rules), recents, settings entries (the generated settings index, `settings-index.json`, deep-linking to the setting and scrolling to it), and the Ask / full-search options.
- **Arguments:** a command with arguments pushes an argument step in the same surface (go to page, colour picker for collections, mode, layer, etc.), with the web's chip rows and back via Esc or ⌘[ / Alt+←.
- Keyboard: ↑/↓ moves, Return runs, ⌘Return / Ctrl+Enter the secondary action where the web has one, Tab completes into an argument, Esc goes back one level then closes. Each row shows its shortcut (from 24c's table) right-aligned.
- Offline: the web's `OfflineDataNotice` row and offline-capable commands only.

## Native presentation

- **iPad:** a centred floating glass panel over the map (not a sheet), ~640 pt wide, top third of the window, `searchable`-style field, list rows 44 pt, `.keyboardShortcut` hints rendered like the system's. Dismisses on Esc, click outside, or running a command. Zoom-in/out spring from the field per HIG; no crossfade.
- **Android:** a centred `Surface` (surfaceContainerHigh, extra-large shape) docked under the top inset on expanded widths, M3 `SearchBar`-style input, 48 dp rows, shortcut hints in `labelMedium` with `outline` keycaps. Shared-axis Y enter/exit; predictive back closes it.
- Pointer: hover highlights rows; click runs. Screen readers: the list is a combobox with live result counts (24a's announcement rules).

## Copy

Reuse the web's `palette.*` keys (placeholder, categories, commands, arguments). New keys only where the native shortcut glyph rows need text, added to the web JSON.

## Acceptance checks

1. iPad with a hardware keyboard: ⌘K opens the palette; typing "dir" lists Directions; Return opens it. Detach the keyboard on an iPhone-sized window: ⌘K does nothing and no palette entry point is visible.
2. Android on a ChromeOS or desktop-window emulator and on a tablet with a keyboard: Ctrl+K opens it; on a phone without a keyboard there's no entry point.
3. Every web command available in the apps is listed, with the same names, contextual commands, and arguments (go to page, collection colour).
4. Settings search jumps to and highlights the setting, as the web does.
5. Fully operable by keyboard alone, and by VoiceOver/TalkBack.
6. The command list is shared with the menus and the shortcut helper (one source per platform); unit tests port the web's command service and fuzzy-filter tests.

## Screenshots

`ipad-light-palette`, `ipad-dark-palette`, `ipad-palette-argument`, `android-tablet-light-palette`, `chromeos-dark-palette`.

## Dependencies

24c (shortcut table, key handling, menus), 24b (the card layout on tablets), 12 (search) and 11 (settings index).

## Decisions for review

1. **Multiple windows are built on iPad and Mac (24h); Android multi-instance isn't.** Android's `AppContainer` is still app-wide.
2. **Command palette: decided, built as 24f.** The user asked for it on keyboard-attached iPads and Android on Chromebooks and desktop windows; it stays hidden on phones.
3. **The wide layout keeps all three heights.** It's Apple Maps' bottom-leading card with the phone sheet's peek, half and full, not a full-height panel (changed 2026-12-10 at the user's request). The map's padding moves from the bottom (peek) to the leading side (half and full).
4. **The zoom control is new on both apps,** shown by default on wide layouts as on web desktop. It adds a Zoom row to Appearance → Controls.
5. **Android handles configuration changes in process** (`configChanges` widened), so the map survives rotation, resizing and folding. This changes behaviour on phones too: rotation no longer reloads the style.
6. **The dash follows the web's width-only rule,** not 14e's "landscape" note, so a portrait iPad gets the dash.
7. **Guidance announcements only replace a muted voice,** so screen-reader users never hear a prompt twice.
8. **13 new strings** (24a *Copy*). The web should adopt the pan and move keys as follow-ups.


# Phase 24g · Mac and laptops

The iPad and Android tablet layouts (24b) with keyboard, pointer and the command palette (24c, 24f) are the base. This phase makes Parchment feel native on a Mac and on Android laptops rather than a tablet app in a window.

## Mac

**Approach:** a Mac Catalyst build of the iOS app, idiom *Optimize Interface for Mac*, so controls render at Mac sizes and the app gets a real menu bar, windows and toolbar. The *iPad app on Mac* route (no work) is the fallback while Catalyst is built; it must at least launch and work on Apple silicon (`Designed for iPad` destination kept enabled).

- **Engine:** the fork's `build-ios.sh` adds a `maccatalyst` slice to `MapLibre.xcframework` (Metal is the same as iOS). The release pipeline publishes it in the same zip.
- **Windows:** multiple windows (the scene setup from 14h already allows them); minimum 800 × 600; full screen; window restores its route and card state. The wide layout (24b) with the floating card is the Mac layout; the card is a sidebar-width panel at the leading edge, resizable by dragging its edge, as Maps on Mac.
- **Menu bar:** File (New Window, Close), Edit (Undo/Redo from 18c, Copy, Find → search), View (map styles, layers, zoom, Show Sidebar, Enter Full Screen), Go (Search, Directions, Library, Lookout, My location), Window, Help; the 24c shortcut table fills it. Settings opens with ⌘, in its own window.
- **Toolbar:** a unified toolbar with the search field, Directions and the layers button, as Maps on Mac.
- **Pointer and trackpad:** hover everywhere (24c), right-click menus, pinch and rotate on the trackpad, two-finger scroll pans, ⌥-drag rotates, ⇧-drag tilts.
- **Platform services:** notifications through `UNUserNotificationCenter`; widgets on the Mac desktop (WidgetKit runs on macOS for Catalyst apps' extensions where supported); Handoff with iPhone and the web (23h); Spotlight (23e); location via Core Location with the Mac's own permission prompt.
- **Not on Mac:** Live Activities, CarPlay, picture-in-picture, Control Center controls, location recording in the background; hide their UI.

## Android laptops (Googlebook, Chromebook, desktop windowing)

- **Window:** resizable desktop windows from 280 dp (24d) to full screen, caption-bar insets, keeping state across resize (24b). Default launch size 1280 × 800 dp.
- **Input:** keyboard first: focus on search at launch when a keyboard is attached, the full shortcut table in the system shortcuts helper, Tab and arrow focus everywhere (24c); mouse and touchpad: hover, right-click menus, wheel zoom, touchpad pinch and rotate, scroll without resizing sheets.
- **Layout:** the wide layout with the floating card, map controls in the web's desktop corners; Settings as list–detail; the command palette always available.
- **Platform services:** notifications, widgets on ChromeOS's desktop if supported, App Links and the share sheet, location via the platform.
- **Not on laptops:** Android Auto, picture-in-picture during guidance (a laptop isn't driven with), the Quick Settings tile where the platform has none.

## Acceptance

1. Mac: the Catalyst app launches, signs in with a passkey, draws the 3D map at 60 fps on an M-series Mac, and every menu command works; ⌘N opens a second window with its own route.
2. Mac: resizing from 800 × 600 to full screen keeps the card and route; trackpad pinch, rotate and scroll behave as Maps on Mac.
3. Android laptop (ChromeOS emulator or an Android desktop-mode emulator): launches at 1280 × 800 with search focused when a keyboard is attached; resizing to 280 dp and back keeps state; Ctrl+K and the shortcuts helper work.
4. Shots: `24g-mac-<screen>-<light|dark>`, `24g-laptop-<screen>-<light|dark>`.

## 24g as built (2026-12-11)

Branch `feature/native-mac-laptops`; engine on the fork's `parchment/maccatalyst`. Shots in `/tmp/parchment-native/24g/`.

### Mac

- **Engine:** `build-ios.sh --maccatalyst` adds an `ios-arm64-maccatalyst` slice to `MapLibre.xcframework` beside the device and simulator slices (FORK.md *Mac Catalyst*). rules_apple has no Catalyst platform, so it's the macOS slice retargeted to `arm64-apple-ios15.5-macabi`, with the bundle and asset catalog fixed after. Metal, shaders and the globe are unchanged and draw on the Mac.
- **Project:** `SUPPORTS_MACCATALYST` with device family `1,2,6` ("Optimize Interface for Mac"), keeping the iOS bundle identifiers. "Designed for iPad" stays enabled. The Mac gets sandbox entitlements (`ios/Mac/*.entitlements`): network, location, camera and user-selected files. `LSSupportsOpeningDocumentsInPlace` is now true everywhere, since the Mac requires it and `MapFileOpener` already reads through a security scope.
- **Left out on the Mac:**
  - **By target or file:** the location push extension (`platformFilter: iOS`), and the Live Activity and Control Center widgets (`EXCLUDED_SOURCE_FILE_NAMES[sdk=macosx*]` plus `#if` in the bundle). The home-screen widgets stay, for the Mac desktop.
  - **In code:** `ActivityAttributes` conformances and `GuidanceLiveActivity` (a no-op stub), so the departure countdown button hides.
  - **Other Catalyst gaps:** QR scanning in identity transfer (a Mac only receives), passkey AutoFill (the button's sheet still works), continued-processing downloads (a Mac app keeps running) and location pushes.
  - **Hidden:** location recording, in Behavior and the Timeline's menu (`AppPlatform.recordsLocationInBackground`).
  - **Nothing to hide:** CarPlay's scenes never connect on a Mac, and iOS has no picture-in-picture guidance.
- **Menu bar** (`AppCommands`, `Hotkey.macMenu`, tested):
  - **App menu:** Settings, ⌘,.
  - **Edit:** Undo and Redo (18c), then Find (⌘F, search).
  - **View:** zoom, Reset to north, Layers, and Expand or Collapse for the card, before the system's sidebar and full-screen items.
  - **Go** (`navigation.goMenu`): the palette, Directions, ⌘1–⌘6, Back, Close and Show my location.
  - **File, Window and Help** are the system's: File → New Window (⌘N) opens an independent window (24h).
- **Settings window:** `SettingsWindow` is a second `WindowGroup` (640 × 480 minimum). The router's `settingsHasOwnWindow` keeps the map window's page under it (`isSettingsInline` is false on the Mac). Closing the window closes Settings; signing out closes the window. The split view's Close button is hidden there.
- **Map window** (`MacMapWindow`, `components/shell/MacWindow.swift`):
  - **Minimum:** 800 × 600, through `sizeRestrictions`.
  - **Toolbar** *(changed in the Mac design pass, see `docs/native/design-pass-ios.md` › Mac)*: only the system sidebar toggle. The map carries the account, map modes, location, zoom and the compass at its top trailing edge, as Maps on Mac.
  - **Sidebar** *(replaces the card)*: `MacSidebarLayout`, a `NavigationSplitView` with the system sidebar (`MacSidebar`, a `.sidebar` list with search at the top) over a full-window map. Pages push in the sidebar column. Its visibility and width (230 pt, Maps') are saved per window. Pages open in a floating glass pane beside it (`MacPagePane`; see `docs/native/design-pass-ios.md` › Mac: Maps parity).
  - **Restore:** the card's page (`WindowRestore`, tested: content pages only) and its height are saved with `@SceneStorage` and reopened when the window comes back.
- **Pointer and trackpad:** `MapPointerGestures`: the wheel zooms 0.125 levels per detent about the pointer (`ScrollZoom`, measured: Catalyst animates one detent as about 100 pt of pans), ⌥-drag turns and ⇧-drag tilts. Two-finger scroll pans or zooms per Settings › Behavior › Trackpad scrolling (`PointerGestures`, synced as `app.map.pointerGestures`). Pinch and rotate come from MapLibre's own recognizers.
- **Services that come for free:** notifications, Handoff (`PageHandoff`), Spotlight and the share extension build for the Mac.
- **Several map windows:** see *24h · Multiple windows* below.
- **Debug:** `-window-snapshot name.png` renders every window into the app's temporary directory after 8 s, for shots when the screen can't be captured.
- **Checked:**
  - The Catalyst app builds and launches sandboxed, signed in on a placeholder session against an unreachable server: the globe draws, the card shows and Settings opens in its own window.
  - 2,179 unit tests pass on the iPad simulator.
  - The iOS simulator build and the "Designed for iPad" build (unsigned) compile.
- **Not checked:**
  - **Nothing run by hand:** the Mac stayed at its lock screen, so the menu bar, the toolbar, hover, trackpad gestures, resizing, ⌘, and window restore weren't operated, and no system screenshot shows the title bar. The shots are the app's own renders of its window content, which draw Liquid Glass as flat grey.
  - **Passkey sign-in, the app group and keychain sharing:** these need development signing with a profile for this Mac, which isn't set up. The local build is ad-hoc signed, so widgets can't read the app's snapshot.
  - **"Designed for iPad" launch:** it needs the same profile.
  - **60 fps:** not measured.

### Android laptops

- **Window:** the manifest's `<layout>` adds `defaultWidth="1280dp"` and `defaultHeight="800dp"`, keeping 24d's 280 × 320 dp minimum. A freeform launch opens at 1280 × 800 dp with the floating card, desktop corners and the Ctrl K keycap.
- **Resizing** from 1280 down to 280 dp and back keeps the process and the open search with its query. The phone layout takes over at 360 and 280 dp.
- **Keyboard first:** at a keyboard launch the cursor rests in search, and typing opens it. Closing the palette with Esc used to hand focus back to the field and open search. It now returns the cursor without opening search (`SearchSession.hasFocus`).
- **Ctrl+K** opens the palette, and **Meta+/** lists Parchment's Map and Navigation groups.
- **Wheel:** over the map it zooms. Over a raised card it scrolls the list without resizing the card; over the card at peek it does nothing.
- **Laptops** (`FEATURE_PC`, `Context.isLaptop()` in `services/platform/Laptop.kt`): guidance doesn't shrink into picture-in-picture when you leave the app (`pipOnLeave`, tested). The palette's availability uses the same check. The app has no Android Auto setup prompts and no Quick Settings tile prompt, so there was nothing to hide.
- **Checked** on a desktop-windowing emulator (API 36.1, 2560 × 1600 at 240 dpi, hardware keyboard), light and dark, at 1280 × 800, 360 and 280 dp.
- **Not checked:**
  - right-click row menus (adb can't send a secondary click)
  - touchpad pinch and rotate (the emulator has none)
  - picture-in-picture staying off on a real `FEATURE_PC` device (the emulator doesn't declare it, so the rule has only its unit test)
  - a ChromeOS device

## 24h · Multiple windows (iOS, 2026-12-11)

Branch `feature/ios-multiwindow`. Each iPad and Mac window is an independent instance of the app, as Maps on macOS: its own page, back stack, map camera, card, search and directions. Account, library, settings and guidance data stay app-wide.

- **Per-window state:** `stores/window/WindowScope` holds one window's `Router`, `MapStore`, `SheetStore`, `SheetZoom`, `CommandStore`, `SearchStore`, `SearchResultsService`, `DirectionsStore`, `PlaceStore`, `PlaceService` (one shared place cache), `IsochroneStore`, `MapToolsStore`, `MapContextMenuStore`, `CentrePinStore`, `StreetViewStore` and `TransitRouteStore`. `components/shell/WindowRoot` makes one per window and puts its stores in the environment; views read them with `@Environment(Router.self)` and so on, never `.shared`. The map canvas, its layers and its pointer gestures get the scope from `MapView`, so a scroll over an inactive Mac window moves that window's map.
- **Frontmost window:** `WindowRegistry` tracks the windows in key order. `X.shared` on those stores now means the frontmost window's, for code outside a window's views: links, notifications, intents, menus, the toolbar, hotkeys and CarPlay. The command palette and banners move to the frontmost window.
- **New windows:** File → New Window (⌘N) opens a fresh window on the map. "Open in new window" (`general.openInNewWindow`) is on place (More menu, saved and recent rows), saved route, saved trip and collection menus, and on directions results, where it opens the trip from a stored copy (`pt`) so the new window shows it as planned. ⌘-click on those rows does the same (`CommandClick`), and on iPad a row dragged to the screen's edge becomes a window (`NSUserActivity` of type `app.parchment.window`, in `NSUserActivityTypes`).
- **Restore:** each window keeps its page (`cardPath`, now on iPad too) and camera (`camera`, `WindowCamera`) in `@SceneStorage`. A new window opens where any map last rested. iPhone is unchanged: one window, no page restore.
- **Links:** universal links, `parchment://`, Spotlight and Handoff open in the window that receives them (the frontmost), never a new one (`handlesExternalEvents(preferring: ["*"])`).
- **Settings on the Mac:** one Settings window with its own router (`Router.settingsWindow`). Map windows hand it their settings pages; it hands every other page to the frontmost map window.
- **Guidance has one window:** the window that starts guidance owns it (`WindowRegistry.guidanceOwner`); only it draws the guidance line and follows the puck. Start in another window asks "Already navigating in another window" with "Navigate here instead" (ends it there, starts here) or "Show that window". The return capsule in another window brings the owner forward. Closing the owner's window leaves guidance running for the background session, Live Activity and CarPlay, and the next window to show it takes over. Location recording is app-wide and unaffected.
- **Tests:** `WindowScopeTests` (windows navigate and keep map, search and directions independently; `.shared` follows the frontmost; closing hands it on; the Mac's settings forwarding), `GuidanceOwnershipTests` and `WindowActivityTests`. Debug launch option `-windows "path|path"` opens extra windows.
- **Shots:** `/tmp/pm-mw/mac-two-windows.png` (two Mac windows with different directions, rendered against a stand-in server forwarding read-only calls to production) and `/tmp/pm-mw/ipad-windows.png`.
- **Not done:**
  - **Mac window tabs:** ⌘T "New Tab" needs AppKit's `NSWindow`, which Catalyst doesn't expose; whether the system's Show Tab Bar and Merge All Windows appear wasn't checked by hand.
  - **iPad split shot:** the simulator stayed in full-screen multitasking, so the second window replaced the first on screen instead of sitting beside it; drag-to-edge wasn't run.
  - **⌘-click and menus by hand:** not operated; the Mac was in use.
  - **Still app-wide:** `CanvasMapStore` (canvas editing), `RoutePreviewStore` (drawn only in the window on the preview), `LayerPreviewStore`, `TripVehiclesStore` and `TimelineStore`'s drawing.
  - **Android:** unchanged.

### Android desktop layout (2026-12-11)

Branch `feature/android-desktop-layout`. The web's desktop layout (`DesktopNavigation`, `LeftSheet`) in stock Material 3 for pointer-driven windows. Shots in `/tmp/parchment-native/24g-android-desktop/`.

- **When:** `LayoutMode.Desktop`, an expanded window (≥ 840 dp, no fold posture) plus any desktop signal (`InputEnvironment`, `lib/layout/DesktopShell.kt`, tested): a connected mouse or touchpad (`InputManager`, followed as devices come and go), `FEATURE_PC`, ChromeOS (`org.chromium.arc`), or a desktop window: a caption-bar inset, or a multi-window window smaller than the display on both sides. Desktop windowing draws its caption outside the app, so the inset alone missed it. Phones, medium windows, fold postures and touch tablets keep 24b and 24d unchanged. `Desktop` is `wide` and `floating`, so the zoom default, large Settings, the guidance dash and the floating pin and tool sheets carry over.
- **Navigation:** a `PermanentNavigationDrawer` whose drawer is a `PermanentDrawerSheet` of `NavigationDrawerItem`s (Search, Dashboard, Directions, Ask when offered, Library, Lookout, Timeline, Offline maps, then up to 30 recents under a Recents headline, then Settings and the account at the foot). Its menu button collapses it to a `NavigationRail` of `NavigationRailItem`s, the destinations scrolling in a short window with Settings and Account pinned. Stock metrics and colours throughout. It starts as the drawer from 1200 dp (Material's large class) and as the rail below. The selection follows the open view's module (`sidebarDestination`, tested). The account row opens the existing account menu (`AccountDropdown`'s new `anchor`). Sync status and the recovery-words hint sit in the drawer and rail headers.
- **Panes:** a `ListDetailPaneScaffold` from `calculatePaneScaffoldDirective`. The list pane (`surfaceContainerLow`, the sheets' colour the content views are drawn against) holds the dashboard or the content stack (`ContentNavDisplay`, back and close in the view's header, predictive back). The detail pane is the map: empty, with the map drawn full-bleed beneath and its controls and banners laid past the pane's start edge. The camera's start padding, the attribution (`MapCanvasState.shellStartPadding`), street imagery's peek, the guidance resume offer and the return bar all follow it, so nothing covers the drawer or the list pane. Resizing is the scaffold's own `paneExpansionState` with Material's `VerticalDragHandle`.
- **Search:** a `DockedSearchBar` with `SearchBarDefaults.InputField` on the dashboard's `SearchSession` at the top of the list pane, its suggestions dropping below. The dashboard under it drops its own search row, the Navigation tiles (the drawer has them) and the account controls (the drawer's foot has them), as the web's desktop dashboard does.
- **Map controls:** the 24b corners, plus a hide/show panel button (`navigation.hidePanel` / `showPanel`) first at the top start. Nothing repeats the drawer.
- **Keyboard:** Ctrl+Alt+S shows or hides the list pane and Ctrl+Shift+S (`navigation.toggle`, the web's `s`) switches drawer and rail. Ctrl+F and the drawer's Search open the pane and focus search. The iOS Mac sidebar should take the same pair.
- **Debug:** `--es shell desktop|touch` forces either layout; `--es sidebar drawer|rail` sets the navigation.
- **Checked** on a 2560 × 1600, 240 dpi API 36.1 emulator: the forced layout at 1707, 1280 and 960 dp wide, drawer and rail, light and dark, Directions open, and the touch layout at each size for comparison. The real detection in a 1280 × 800 dp desktop window, with no override and no mouse, picked the desktop layout from the floating-window signal. 2,643 unit tests pass.
- **Compared** at 1280 × 800 dp in the same desktop window: Files uses the same permanent drawer beside its content. Google Maps keeps its tablet layout in a desktop window: a floating search bar at the top start, a bottom sheet at the start and a bottom navigation bar. Gmail needs an account the emulator doesn't have.
- **Not checked:** a physical mouse or touchpad (the emulator has none), a ChromeOS or `FEATURE_PC` device, hover and right-click by hand, a maximized desktop window with no mouse (it fills the display's width, so it keeps the touch layout until a pointer connects), and screens with data (no local server: recents and results are empty).
