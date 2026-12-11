# Android design pass

A whole-app pass over the Android app (December 2026) against Google Maps and the Pixel system apps, following [parity.md](parity.md) step 4, [00c](features/00c-motion-and-color.md) and [02](features/02-layout.md). Shots are on the `Medium_Phone_API_35` emulator (1080 × 2400, 420 dpi), plus 360 dp (density 480), font scale 2.0, a 1280 × 800 dp tablet, and a 2208 × 1840 foldable in book posture.

## Findings

| Area | Screen | Issue | Fix |
|---|---|---|---|
| Sheets | Library, Lookout, Timeline, Ask, Offline maps, notes, quick edit, archive | Close floated in its own row above the title, about 34 dp higher than the title. Trailing actions (Add friend, the Timeline menu) stopped 104 dp short of the edge, mid-row | `SheetHeader` draws back and close at the end of the title row, after the view's actions, when the route sets `SheetMeta.headerControls`. These routes now do, as Place, Search and Directions already did. The drag handle overlaps the row, as on Place |
| Sheets | Timeline | `TimelineTitleRow` duplicated `SheetHeader` | Deleted; Timeline uses `SheetHeader` |
| Colour | Notes, onboarding, quick edit, place header and card, departures | Five hand-written greens and ambers (`0xFF16A34A`, `0xFF2E7D32`, `0xFFF59E0B`…), plus a `forest600` defined in the place header and imported elsewhere | One set in `components/ui/StatusColors.kt` (`PositiveColor`, `NegativeColor`, `WarningColor`, `WarningContainer`), all from the palette |
| Colour | Quick edit header | A literal emerald disc with a white pencil | `primaryContainer` / `onPrimaryContainer`, so it follows Wallpaper colours |
| Colour | Feedback screenshot thumbnail | Remove button in literal black and white | `inverseSurface` / `inverseOnSurface` |
| Colour | Offline storage meter | `Color.Gray` for parts with no hue | The palette's ink 400 |
| Motion | Place bike share | Counts crossfaded on change | They tick over like departure times. `TickingText` moved to `components/ui` for both |
| Directions | Stop fields | 56 dp outlined boxes, heavier than Google Maps' fields | 48 dp filled fields (`surfaceContainerHigh`, 12 dp corners, no indicator). A leg row below joins the field's bottom corners |
| Directions | Toolbar | View, Preferences and Refresh were 32 dp outlined circles, which looked like web buttons | Standard icon buttons with 20 dp glyphs, ending level with Close |
| Account, onboarding | Empty profile photo | A thin black-outlined circle with a 24 dp camera icon | A tonal circle with a camera icon at 40 % of its size, like Contacts |
| Lookout | Friend's location sharing row | "1 hr left" as a trailing text button pushed the title onto two lines at 360 dp | The time sits under the title in the accent colour and still opens the duration menu |

## Checked and left alone

- **Settings** already follow Pixel Settings: grouped rounded sections, 48 dp rows, plain 20 dp glyphs, and values capped at 112 dp so titles keep their width.
- **Map controls:** the compass (40 dp `surfaceContainer` disc, vector needle), attribution disc, Layers and Locate match 02's spec in light and dark.
- **Offline indicator:** a 40 dp tonal icon button beside the account button, with a count badge. It's quiet enough next to the avatar.
- **Crossfades:** the only `Crossfade` left is sign-in to app, which 00c allows. Every other `AnimatedContent` uses shared axis X or a numeric roll.
- **Large text (2.0):** rows grow and truncate rather than clip. Icons keep their dp size, as on Pixel.
- **Tablet and foldable:** floating sheets, Settings as two panes, and the book posture split all lay out without overlap.
- **Notification:** the live guidance notification (`notification-fixture riding`) uses the system template with the progress bar. Nothing to change.
- **Literal colours that remain** are 00c's documented exceptions: map content (off-screen pin, region frame), the speed-limit sign, vehicle illustrations, brand plates, QR code background, approach-race zones, the onboarding welcome tile, and accent swatches.

## Not changed, and why

- **Onboarding passkey and recovery-words steps** put their buttons inline. Fixed in the second pass, below.
- **Tablet search position:** Google Maps puts search at the top start on tablets. Ours keeps the dashboard at the bottom start, as the web does. Changing it is a layout decision for 24, not a polish fix.
- **Place, search results, guidance, route preview, transit lines and widgets** weren't shot with data in this pass. The second pass shot them, below.
- **Route builder, layer editor, route pages and charts, and the Library Routes tab** had their own pass, below.

## Shots

Before and after shots are in `/tmp/parchment-native/design-android/{before,after}/`, under the same names. Pairs:

- `light-library`, `light-lookout`, `light-timeline`, `light-ask`: close in the title row
- `light-directions`, `dark-directions`: filled stop fields and plain toolbar icons
- `light-onb-profile`: tonal photo button
- `small-lookout`: sharing time under the title at 360 dp

# Second pass: screens with data

The screens the first pass could only read in code, shot with real data on the same emulator and compared with Google Maps.

**Method.** A throwaway local proxy stood in for the API. It faked the session (an onboarded user), refused every write with a 405, and forwarded read-only GETs to production without credentials, recording each answer so later launches replayed it. It also allowed the two POSTs that only read: the trip plan (`/directions`) and category search (`/search/category`). Guidance used the simulator (`--es simulate`, `--es simulate-script end:…`). Widgets used the debug `WidgetGalleryActivity` on its two test wallpapers. The guidance notification came from a simulated drive and the `nyc-riding` fixture. The proxy was deleted afterwards.

## Findings

| Area | Screen | Issue | Fix |
|---|---|---|---|
| Directions | Trip page (route preview), every mode | Back and Close were filled discs in a row of their own above the duration, which the first pass had removed from every other sheet | The trip route sets `headerControls`. Back and Close are standard icon buttons at the end of the duration row, after Share and Save, and stay pinned with it. Loading and gone states get the same controls in a row of their own |
| Place | Parks, stations, anything with a Wikipedia summary | The summary clamped at about 6 lines with a fade, which pushed Directions below the half-height sheet | Clamped to 3 lines with an ellipsis, then Show more (10 *Platform differences*) |
| Place | Website row | The full URL (`https://bryantpark.org/`) | The bare domain, as Google Maps lists it: `websiteLabel` drops the scheme, `www.` and the trailing slash. The tap and copy keep the full URL |
| Transit | Station departures board | Every line had a heading row (bullet and name) and then a row for its one direction, so a Metro-North board spent 2 rows on each train | A line that runs one way and has no alert is one row: bullet, headsign with the line name under it, times. Lines with several directions or an alert keep their heading. About twice as many departures fit on a screen |
| Guidance | Arrival | The sheet opened onto the trip's options (Search along route, Routes, Steps, map view, sound) under the arrival card | Once arrived, the panel closes and the sheet holds only the arrival card with Done |
| Widgets | Your week, dark | The empty-day marks stayed light at night while the ring's track darkened | Both use one track colour that follows night mode |
| Transit | Station departures board | Metro-North names each train (1404, 1504…) as its own route, so bullet order listed the board by train number | Where one route id carries several short names, groups follow their next departure (`groupDepartures`, both apps) |
| Place | Address link | A Pelias id holds slashes (`openaddresses:address:us/ny/…`), so a link that left them unencoded opened Not found | The provider route takes the rest of the path as the id (`RoutePath`, `RouteParser`) |
| Onboarding | Recovery words and passkey steps | Their buttons sat inline mid-screen while every other step pins its action in a bottom bar | The steps describe their buttons (`StepActions`: primary, secondary, dismiss) and hand body and buttons to a `StepFrame`. Settings' identity dialogs use `StackedStepFrame`, which lays them out as before. Onboarding pins Skip and the primary action in its bottom bar and keeps an alternative ("Add new instead") at the end of the body |

## Checked and left alone

- **Search:** suggestions (brands, category chips, places) and results (category, open status, address and phone lines) read like Google Maps' lists. The category chips are data-coloured, which 00c allows.
- **Place header and details** on a café, a park with photos and hours (Bryant Park), a station and an address: name, category, status, actions, tabs, photo strip and 48 dp detail rows match 10's metrics.
- **Directions list** for drive, walk, bike and transit: set in the first pass and in 14's own design pass.
- **Guidance:** the next-turn card, the speed limit and speed, the road pill, the map buttons, the live trip timeline sheet and transit guidance's catch card and race bar. The timeline keeps the current step in view while moving, so dragging the list doesn't scroll it.
- **Transit line page:** a segmented direction toggle and the stop rail with transfer bullets. Close to Google Maps' line view.
- **Notifications:** the drive and transit guidance notifications use the system template with the progress bar, End and Mute, tinted by the scheme.
- **Material You:** with Wallpaper colours on the green and the purple test wallpapers, in light and dark, the place sheet, buttons, tabs, map controls and widgets all change tint. Only the open-status colour and data colours stay fixed, as 00c allows.
- **Widgets:** Leave by, Nearby departures, Line status, Around you, Want to go, Friends and Your week on both wallpapers. Your week's bars are travel-mode data colours.

## Not changed, and why

- **Map buildings in guidance** look washed out at street level in 3D. That's the engine's rendering, not app UI.
- **Still not shot:** the bike and walk trip pages (only drive and transit were opened), a real address page from search (an address from coordinates was shot instead), and widgets on a real launcher (the gallery hosts them at launcher cell sizes).

## Shots

In `/tmp/parchment-native/design-android-2/{before,after}/`, under the same names. Pairs:

- `light-trip-driving`: Back and Close in the duration row
- `light-place-park`, `light-park-full`: 3-line summary, bare-domain website
- `light-stop-board-2`: one-row departures
- `light-guide-arrival`: arrival card only
- `light-onb-recovery`, `light-onb-passkey`: bottom bar. `light-identity-setup`: the Settings dialog, unchanged
- Before only: search, search results, every directions mode, guidance (drive, transit, timeline sheet), line page, widgets on both wallpapers in light and dark (`*-widgets-wp1`, `*-widgets-wp2`), Material You (`*-you-wp1-park`, `*-you-wp2-park`), and both notifications

## Routes and layers

A second pass over the route builder, route pages and charts, the Library Routes tab, the layer editor and custom layers in the Layers sheet, against Google Maps and Komoot. Shots are on a 1080 × 2400 phone AVD (light, dark, font scale 2.0) and a real tablet AVD (Pixel Tablet profile, 2560 × 1600 at 320 dpi), against the same stand-in as iOS. Before and after shots are in `/tmp/parchment-native/design-routes/{before,after,pairs}/`, prefixed `android-`.

| Screen | Issue | Fix |
|---|---|---|
| Route builder, route page, layer editor | Close floated in its own row above the title, as Library did before the first pass. The route page repeated the name small beside a mode glyph | The routes set `SheetMeta.headerControls` and use `SheetHeader`, so back and close end the title row. The route page's title is the name, its More menu sits in the row, and the mode, *Private* and description form the line under it |
| Builder shaping row | Six unlabelled icon buttons, with Out & back and Close loop indistinguishable | Undo and Redo sit beside the mode buttons. Reverse, Out & back and Close loop are labelled assist chips in a scrolling row, followed by More, as Google Maps lays out place actions |
| Builder options | *Paved only* used Lucide `Square`, which read as an unticked checkbox next to the filter chips | `BrickWall` (paving) |
| Stats card (builder, route page, public route) | `OutlinedCard`, the web's look | A filled card on `surfaceContainerHigh` (00c) |
| Elevation chart | Elevation and distance chips over the plot, and a tinted plot background inside the card | The highest and lowest elevations are dashed gridlines labelled in a trailing gutter, and `0` and the length sit under the plot. No plot background |
| Chart scrub | The callout was pinned top centre over the profile | It follows the finger above the plot, over the profile summary, which hides while scrubbing. It leads with the elevation, on `surfaceContainerHighest`. A dot in the mode colour marks the point |
| Route page actions | Directions, GPX and Share were outlined buttons wrapping under the stats | A scrolling row above the stats: Directions filled, Share and GPX tonal, as Google Maps' place actions |
| Layer editor | Focusing the name or a URL at half height left the field under the keyboard | Any focus inside the editor raises the sheet (`LocalSheetRaise`, as notes and quick edit do), and the form pads for the keyboard |

### Not changed, and why

- **Tablet tiles drew in patches, and the builder's line didn't draw**, on the headless tablet AVD with software rendering (`swiftshader_indirect`). Points, stats and the card laid out correctly. The 27b shots on hardware rendering drew both, so this is the emulator.
- **Material Symbols has a road glyph and Lucide doesn't.** The builder's chips use Lucide like the rest of the sheet, so *Paved only* takes the closest Lucide glyph rather than mixing icon sets.
- **The callout can cover the stats line** while scrubbing a route with several profiles, as on iOS.
- **The Routes tab's list, import dialog and Layers sheet's custom rows** already follow the first pass (48 dp rows, M3 dialog).
- **Before shots on the tablet:** only the after build was installed on the tablet AVD. The 27b tablet shots were a resized phone.

### Tests

`testDebugUnitTest`: 2,631 passed. No string changes.
